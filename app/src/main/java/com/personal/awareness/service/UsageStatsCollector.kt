package com.personal.awareness.service

import android.app.usage.UsageEvents
import android.app.usage.UsageStatsManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt

enum class TimeBucket(val label: String) {
    PAGI("Pagi"),   // 05:00 - 10:59
    SIANG("Siang"), // 11:00 - 14:59
    SORE("Sore"),   // 15:00 - 18:59
    MALAM("Malam"); // 19:00 - 04:59

    companion object {
        fun fromHour(hour: Int): TimeBucket = when (hour) {
            in 5..10 -> PAGI
            in 11..14 -> SIANG
            in 15..18 -> SORE
            else -> MALAM
        }
    }
}

data class AppUsageItem(
    val packageName: String,
    val appName: String,
    val durationMillis: Long,
    val openCount: Int,
    val dominantTime: TimeBucket,
    val bucketDurationsMillis: Map<TimeBucket, Long>
) {
    val durationMinutes: Int
        get() = (durationMillis / 60_000.0).roundToInt()
}

data class DailyUsageSnapshot(
    val date: LocalDate,
    val totalDurationMillis: Long,
    val totalOpenCount: Int,
    val apps: List<AppUsageItem>
) {
    val totalMinutes: Int
        get() = (totalDurationMillis / 60_000.0).roundToInt()
}

class UsageStatsCollector(private val context: Context) {

    private val usageStatsManager =
        context.getSystemService(Context.USAGE_STATS_SERVICE) as UsageStatsManager

    private val packageManager: PackageManager = context.packageManager

    fun collectToday(): DailyUsageSnapshot {
        val zone = ZoneId.systemDefault()
        val today = LocalDate.now(zone)
        val startMillis = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val endMillis = System.currentTimeMillis()
        return collectRange(today, startMillis, endMillis, zone)
    }

    fun collectRange(
        date: LocalDate,
        startMillis: Long,
        endMillis: Long,
        zone: ZoneId = ZoneId.systemDefault()
    ): DailyUsageSnapshot {
        if (!PermissionHelper.hasUsageAccessPermission(context) || endMillis <= startMillis) {
            return DailyUsageSnapshot(date, 0L, 0, emptyList())
        }

        val ignoredPackages = buildIgnoredPackages()
        val events = usageStatsManager.queryEvents(startMillis, endMillis)
        val event = UsageEvents.Event()

        val accumulators = mutableMapOf<String, MutableAppAccumulator>()
        var currentForegroundPkg: String? = null
        var currentSessionStart: Long = 0L
        var lastClosedPkg: String? = null
        var lastClosedTime: Long = 0L

        while (events.hasNextEvent()) {
            events.getNextEvent(event)
            val pkg = event.packageName ?: continue
            val ts = event.timeStamp

            when (event.eventType) {
                EVENT_ACTIVITY_RESUMED -> {
                    if (currentForegroundPkg != null && currentForegroundPkg != pkg && currentSessionStart > 0L) {
                        recordSession(
                            accumulators = accumulators,
                            packageName = currentForegroundPkg,
                            start = currentSessionStart,
                            end = ts,
                            zone = zone
                        )
                        lastClosedPkg = currentForegroundPkg
                        lastClosedTime = ts
                    }

                    if (pkg !in ignoredPackages) {
                        val isNewOpen = when {
                            currentForegroundPkg == pkg -> false
                            lastClosedPkg == pkg && (ts - lastClosedTime) < SAME_APP_REOPEN_DEBOUNCE_MS -> false
                            else -> true
                        }
                        if (isNewOpen) {
                            accumulators.getOrPut(pkg) { MutableAppAccumulator() }.openCount++
                        }
                        if (currentForegroundPkg != pkg) {
                            currentForegroundPkg = pkg
                            currentSessionStart = ts
                        }
                    } else {
                        currentForegroundPkg = null
                        currentSessionStart = 0L
                    }
                }

                EVENT_ACTIVITY_PAUSED,
                EVENT_ACTIVITY_STOPPED -> {
                    if (currentForegroundPkg == pkg && currentSessionStart > 0L) {
                        recordSession(
                            accumulators = accumulators,
                            packageName = pkg,
                            start = currentSessionStart,
                            end = ts,
                            zone = zone
                        )
                        lastClosedPkg = pkg
                        lastClosedTime = ts
                        currentForegroundPkg = null
                        currentSessionStart = 0L
                    }
                }

                EVENT_SCREEN_NON_INTERACTIVE,
                EVENT_KEYGUARD_SHOWN -> {
                    if (currentForegroundPkg != null && currentSessionStart > 0L) {
                        recordSession(
                            accumulators = accumulators,
                            packageName = currentForegroundPkg,
                            start = currentSessionStart,
                            end = ts,
                            zone = zone
                        )
                        lastClosedPkg = null
                        lastClosedTime = 0L
                        currentForegroundPkg = null
                        currentSessionStart = 0L
                    }
                }
            }
        }

        // Close ongoing foreground session up to endMillis
        if (currentForegroundPkg != null && currentSessionStart > 0L && endMillis > currentSessionStart) {
            recordSession(
                accumulators = accumulators,
                packageName = currentForegroundPkg,
                start = currentSessionStart,
                end = endMillis,
                zone = zone
            )
        }

        val items = accumulators.entries
            .filter { (_, acc) -> acc.totalMillis >= MIN_VISIBLE_DURATION_MS }
            .map { (pkg, acc) ->
                val dominant = acc.bucketMillis.maxByOrNull { it.value }?.key ?: TimeBucket.PAGI
                AppUsageItem(
                    packageName = pkg,
                    appName = resolveAppName(pkg),
                    durationMillis = acc.totalMillis,
                    openCount = acc.openCount.coerceAtLeast(1),
                    dominantTime = dominant,
                    bucketDurationsMillis = acc.bucketMillis.toMap()
                )
            }
            .sortedByDescending { it.durationMillis }

        return DailyUsageSnapshot(
            date = date,
            totalDurationMillis = items.sumOf { it.durationMillis },
            totalOpenCount = items.sumOf { it.openCount },
            apps = items
        )
    }

    private fun recordSession(
        accumulators: MutableMap<String, MutableAppAccumulator>,
        packageName: String,
        start: Long,
        end: Long,
        zone: ZoneId
    ) {
        val duration = end - start
        if (duration <= 0L || duration > MAX_SINGLE_SESSION_MS) return

        val acc = accumulators.getOrPut(packageName) { MutableAppAccumulator() }
        acc.totalMillis += duration

        val midpoint = start + (duration / 2L)
        val hour = Instant.ofEpochMilli(midpoint).atZone(zone).hour
        val bucket = TimeBucket.fromHour(hour)
        acc.bucketMillis[bucket] = (acc.bucketMillis[bucket] ?: 0L) + duration
    }

    private fun resolveAppName(packageName: String): String {
        return runCatching {
            val appInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                packageManager.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                packageManager.getApplicationInfo(packageName, 0)
            }
            packageManager.getApplicationLabel(appInfo).toString()
        }.getOrElse { packageName }
    }

    private fun buildIgnoredPackages(): Set<String> {
        val ignored = mutableSetOf(
            context.packageName,
            "com.android.systemui",
            "android"
        )
        val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        val resolveInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            packageManager.resolveActivity(homeIntent, PackageManager.ResolveInfoFlags.of(PackageManager.MATCH_DEFAULT_ONLY.toLong()))
        } else {
            @Suppress("DEPRECATION")
            packageManager.resolveActivity(homeIntent, PackageManager.MATCH_DEFAULT_ONLY)
        }
        resolveInfo?.activityInfo?.packageName?.let { ignored.add(it) }
        return ignored
    }

    private class MutableAppAccumulator {
        var totalMillis: Long = 0L
        var openCount: Int = 0
        val bucketMillis: MutableMap<TimeBucket, Long> = mutableMapOf(
            TimeBucket.PAGI to 0L,
            TimeBucket.SIANG to 0L,
            TimeBucket.SORE to 0L,
            TimeBucket.MALAM to 0L
        )
    }

    companion object {
        private const val EVENT_ACTIVITY_RESUMED = 1       // MOVE_TO_FOREGROUND / ACTIVITY_RESUMED
        private const val EVENT_ACTIVITY_PAUSED = 2        // MOVE_TO_BACKGROUND / ACTIVITY_PAUSED
        private const val EVENT_SCREEN_NON_INTERACTIVE = 16
        private const val EVENT_KEYGUARD_SHOWN = 17
        private const val EVENT_ACTIVITY_STOPPED = 23

        private const val SAME_APP_REOPEN_DEBOUNCE_MS = 3_000L
        private const val MIN_VISIBLE_DURATION_MS = 5_000L
        private const val MAX_SINGLE_SESSION_MS = 6 * 60 * 60 * 1000L // Guard against orphaned events
    }
}

package com.personal.awareness.data.remote

import com.personal.awareness.data.local.ContextLogEntity
import com.personal.awareness.data.remote.dto.DailyRawPayload
import com.personal.awareness.data.remote.dto.RawAppUsageDto
import com.personal.awareness.data.remote.dto.RawContextGroupDto
import com.personal.awareness.service.DailyUsageSnapshot
import kotlin.math.roundToInt

object DailyPayloadBuilder {

    fun build(
        snapshot: DailyUsageSnapshot,
        contextLogs: List<ContextLogEntity>
    ): DailyRawPayload {
        val apps = snapshot.apps
            .filter { it.durationMinutes >= 1 }
            .take(35)
            .map { app ->
                val breakdown = app.bucketDurationsMillis
                    .mapValues { (_, millis) -> (millis / 60_000.0).roundToInt() }
                    .filterValues { it > 0 }
                    .mapKeys { (bucket, _) -> bucket.label }

                RawAppUsageDto(
                    appName = app.appName,
                    packageName = app.packageName,
                    durationMinutes = app.durationMinutes,
                    openCount = app.openCount,
                    dominantTime = app.dominantTime.label,
                    timeBreakdownMinutes = breakdown
                )
            }

        val braveSites = contextLogs
            .filter { it.sourceApp == "Brave" }
            .groupBy { it.contentTitle }
            .map { (url, logs) ->
                val totalSec = logs.sumOf { it.durationSeconds }
                RawContextGroupDto(
                    title = url,
                    detail = logs.firstNotNullOfOrNull { it.channelOrDomain },
                    durationMinutes = roundOneDecimal(totalSec / 60.0),
                    sessions = logs.size
                )
            }
            .sortedByDescending { it.durationMinutes }
            .take(30)

        val youtubeVideos = contextLogs
            .filter { it.sourceApp == "YouTube" && !it.isShorts }
            .groupBy { it.contentTitle }
            .map { (title, logs) ->
                val totalSec = logs.sumOf { it.durationSeconds }
                RawContextGroupDto(
                    title = title,
                    detail = logs.firstNotNullOfOrNull { it.channelOrDomain },
                    durationMinutes = roundOneDecimal(totalSec / 60.0),
                    sessions = logs.size
                )
            }
            .sortedByDescending { it.durationMinutes }
            .take(30)

        val shortsLogs = contextLogs.filter { it.isShorts }
        val shortsMinutes = (shortsLogs.sumOf { it.durationSeconds } / 60.0).roundToInt()

        return DailyRawPayload(
            date = snapshot.date.toString(),
            totalScreenMinutes = snapshot.totalMinutes,
            totalOpenCount = snapshot.totalOpenCount,
            apps = apps,
            braveSites = braveSites,
            youtubeVideos = youtubeVideos,
            youtubeShortsMinutes = shortsMinutes,
            youtubeShortsSessions = shortsLogs.size
        )
    }

    private fun roundOneDecimal(value: Double): Double {
        return (value * 10.0).roundToInt() / 10.0
    }
}

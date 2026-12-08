package com.personal.awareness.service

import android.accessibilityservice.AccessibilityService
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.view.accessibility.AccessibilityEvent
import com.personal.awareness.data.local.AppDatabase
import com.personal.awareness.data.local.ContextLogEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Privacy-first AccessibilityService restricted strictly to Brave Browser & YouTube.
 * - Throttles screen inspection to at most once every 2.5 seconds.
 * - Tracks continuous content sessions and persists only sessions >= 10 seconds to Room DB.
 * - Monitors foreground departure and screen-off events so sessions flush accurately.
 */
class ContextAccessibilityService : AccessibilityService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private lateinit var database: AppDatabase

    private var lastInspectTimeMs: Long = 0L
    private var activeSession: ActiveSession? = null
    private var foregroundWatchdogJob: Job? = null

    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == Intent.ACTION_SCREEN_OFF) {
                flushActiveSession(System.currentTimeMillis())
            }
        }
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        database = AppDatabase.getInstance(applicationContext)
        registerReceiver(screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF))
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        if (event == null) return
        val pkg = event.packageName?.toString() ?: return

        // Strict double-check whitelist (in addition to XML packageNames)
        if (pkg != ContextParsers.PKG_BRAVE && pkg != ContextParsers.PKG_YOUTUBE) {
            flushActiveSession(System.currentTimeMillis())
            return
        }

        val now = System.currentTimeMillis()
        val isWindowStateChanged = event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED
        if (!isWindowStateChanged && (now - lastInspectTimeMs) < THROTTLE_INTERVAL_MS) {
            return
        }
        lastInspectTimeMs = now

        val rootNode = rootInActiveWindow ?: return
        val rootPkg = rootNode.packageName?.toString()
        if (rootPkg != pkg) return

        val parsed = runCatching { ContextParsers.parse(pkg, rootNode) }.getOrNull()
        handleParsedContext(parsed, now)
    }

    @Synchronized
    private fun handleParsedContext(parsed: ParsedContext?, now: Long) {
        val current = activeSession

        if (parsed == null) {
            // User is on a non-content screen (e.g. YouTube Home feed or Brave new tab)
            if (current != null) {
                flushActiveSessionLocked(now)
            }
            return
        }

        if (current == null) {
            activeSession = ActiveSession(
                context = parsed,
                startedAtMillis = now,
                lastSeenMillis = now
            )
            startForegroundWatchdog()
            return
        }

        if (current.context.sessionKey == parsed.sessionKey) {
            // Same content still active — update lastSeen & optionally fill missing channel name
            val updatedContext = if (current.context.channelOrDomain.isNullOrBlank() &&
                !parsed.channelOrDomain.isNullOrBlank()
            ) {
                current.context.copy(channelOrDomain = parsed.channelOrDomain)
            } else {
                current.context
            }
            activeSession = current.copy(context = updatedContext, lastSeenMillis = now)
        } else {
            // Switched to a different page / video / Shorts
            flushActiveSessionLocked(now)
            activeSession = ActiveSession(
                context = parsed,
                startedAtMillis = now,
                lastSeenMillis = now
            )
            startForegroundWatchdog()
        }
    }

    private fun startForegroundWatchdog() {
        foregroundWatchdogJob?.cancel()
        foregroundWatchdogJob = serviceScope.launch {
            while (isActive) {
                delay(WATCHDOG_INTERVAL_MS)
                val session = synchronized(this@ContextAccessibilityService) { activeSession } ?: break
                val activePkg = runCatching { rootInActiveWindow?.packageName?.toString() }.getOrNull()
                if (activePkg != session.context.packageName) {
                    flushActiveSession(System.currentTimeMillis())
                    break
                }
            }
        }
    }

    @Synchronized
    private fun flushActiveSession(endMillis: Long) {
        flushActiveSessionLocked(endMillis)
    }

    private fun flushActiveSessionLocked(endMillis: Long) {
        val session = activeSession ?: return
        activeSession = null
        foregroundWatchdogJob?.cancel()
        foregroundWatchdogJob = null

        val durationSeconds = ((endMillis - session.startedAtMillis) / 1_000L)
            .coerceAtMost(MAX_SESSION_SECONDS)

        if (durationSeconds < MIN_DURATION_SECONDS) return

        val dateString = Instant.ofEpochMilli(session.startedAtMillis)
            .atZone(ZoneId.systemDefault())
            .toLocalDate()
            .toString()

        val entity = ContextLogEntity(
            date = dateString,
            packageName = session.context.packageName,
            sourceApp = session.context.sourceApp,
            contentTitle = session.context.contentTitle,
            channelOrDomain = session.context.channelOrDomain,
            isShorts = session.context.isShorts,
            startedAtMillis = session.startedAtMillis,
            durationSeconds = durationSeconds
        )

        if (::database.isInitialized) {
            serviceScope.launch {
                runCatching { database.logDao().insertContextLog(entity) }
            }
        }
    }

    override fun onInterrupt() {
        flushActiveSession(System.currentTimeMillis())
    }

    override fun onDestroy() {
        flushActiveSession(System.currentTimeMillis())
        runCatching { unregisterReceiver(screenOffReceiver) }
        serviceScope.cancel()
        super.onDestroy()
    }

    private data class ActiveSession(
        val context: ParsedContext,
        val startedAtMillis: Long,
        val lastSeenMillis: Long
    )

    companion object {
        private const val THROTTLE_INTERVAL_MS = 2_500L
        private const val WATCHDOG_INTERVAL_MS = 8_000L
        private const val MIN_DURATION_SECONDS = 10L
        private const val MAX_SESSION_SECONDS = 4 * 60 * 60L // Guard against orphaned sessions
    }
}

package com.personal.awareness.worker

import android.content.Context
import com.personal.awareness.data.local.AppDatabase
import com.personal.awareness.data.local.SyncRecordEntity
import com.personal.awareness.data.preferences.SettingsRepository
import com.personal.awareness.data.remote.DailyPayloadBuilder
import com.personal.awareness.data.remote.GeminiApiService
import com.personal.awareness.data.remote.NotionApiService
import com.personal.awareness.data.remote.dto.DailyEvaluationResult
import com.personal.awareness.service.UsageStatsCollector
import java.time.LocalDate
import java.time.ZoneId

data class SyncExecutionOutcome(
    val date: String,
    val evaluation: DailyEvaluationResult,
    val notionPageId: String,
    val activityCount: Int
)

class DailySyncOrchestrator(
    private val context: Context,
    private val database: AppDatabase,
    private val settingsRepository: SettingsRepository,
    private val geminiApiService: GeminiApiService,
    private val notionApiService: NotionApiService
) {
    suspend fun executeSync(targetDate: LocalDate = LocalDate.now()): Result<SyncExecutionOutcome> {
        val dateStr = targetDate.toString()
        val nowMillis = System.currentTimeMillis()
        val logDao = database.logDao()

        return try {
            val settings = settingsRepository.getSettings()
            if (settings.geminiApiKey.isBlank()) {
                throw IllegalStateException("Gemini API Key belum diisi di Pengaturan.")
            }
            if (settings.notionToken.isBlank()) {
                throw IllegalStateException("Notion Integration Token belum diisi di Pengaturan.")
            }
            if (settings.dailySummaryDbId.isBlank() || settings.activityLogDbId.isBlank()) {
                throw IllegalStateException("Notion Database ID belum lengkap di Pengaturan.")
            }

            val zone = ZoneId.systemDefault()
            val startMillis = targetDate.atStartOfDay(zone).toInstant().toEpochMilli()
            val endMillis = if (targetDate == LocalDate.now(zone)) {
                nowMillis
            } else {
                targetDate.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1L
            }

            val collector = UsageStatsCollector(context.applicationContext)
            val snapshot = collector.collectRange(targetDate, startMillis, endMillis, zone)
            val contextLogs = logDao.getContextLogsForDate(dateStr)

            val payload = DailyPayloadBuilder.build(snapshot, contextLogs)
            val evaluation = geminiApiService.evaluateDay(settings.geminiApiKey, payload)
                .getOrThrow()

            val notionResult = notionApiService.syncDailyEvaluation(
                notionToken = settings.notionToken,
                dailySummaryDbId = settings.dailySummaryDbId,
                activityLogDbId = settings.activityLogDbId,
                evaluation = evaluation
            ).getOrThrow()

            logDao.upsertSyncRecord(
                SyncRecordEntity(
                    date = dateStr,
                    status = "SUCCESS",
                    syncedAtMillis = System.currentTimeMillis(),
                    totalMinutes = evaluation.summary.totalMinutes,
                    scrollingMinutes = evaluation.summary.scrollingMinutes,
                    awarenessScore = evaluation.summary.awarenessScore,
                    honestEvaluation = evaluation.summary.honestEvaluation,
                    tomorrowAction = evaluation.summary.tomorrowAction,
                    notionDailyPageId = notionResult.dailyPageId,
                    errorMessage = null
                )
            )

            // Prune raw context logs older than 14 days
            val cutoffDate = targetDate.minusDays(14).toString()
            logDao.deleteContextLogsBefore(cutoffDate)

            Result.success(
                SyncExecutionOutcome(
                    date = dateStr,
                    evaluation = evaluation,
                    notionPageId = notionResult.dailyPageId,
                    activityCount = notionResult.syncedActivityCount
                )
            )
        } catch (e: Exception) {
            logDao.upsertSyncRecord(
                SyncRecordEntity(
                    date = dateStr,
                    status = "FAILED",
                    syncedAtMillis = System.currentTimeMillis(),
                    errorMessage = e.message ?: "Terjadi kesalahan saat sync."
                )
            )
            Result.failure(e)
        }
    }
}

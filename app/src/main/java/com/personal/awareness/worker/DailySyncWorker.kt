package com.personal.awareness.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.personal.awareness.AwarenessApp
import java.io.IOException
import java.time.LocalDate

class DailySyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as AwarenessApp
        val targetDateStr = inputData.getString(KEY_TARGET_DATE)
        val targetDate = targetDateStr?.let { runCatching { LocalDate.parse(it) }.getOrNull() }
            ?: LocalDate.now()

        val orchestrator = DailySyncOrchestrator(
            context = applicationContext,
            database = app.database,
            settingsRepository = app.settingsRepository,
            geminiApiService = app.geminiApiService,
            notionApiService = app.notionApiService
        )

        val outcome = orchestrator.executeSync(targetDate)
        return outcome.fold(
            onSuccess = { Result.success() },
            onFailure = { error ->
                if (error is IOException && runAttemptCount < MAX_RETRY_ATTEMPTS) {
                    Result.retry()
                } else {
                    Result.failure()
                }
            }
        )
    }

    companion object {
        const val KEY_TARGET_DATE = "target_date"
        private const val MAX_RETRY_ATTEMPTS = 3
    }
}

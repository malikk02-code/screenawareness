package com.personal.awareness.data.remote

import com.personal.awareness.data.remote.dto.ActivityItemDto
import com.personal.awareness.data.remote.dto.DailyEvaluationResult
import com.personal.awareness.data.remote.dto.DailySummaryDto
import com.personal.awareness.worker.SyncScheduler
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime

class NotionApiServiceTest {

    private val service = NotionApiService()

    @Test
    fun buildDailySummaryPageBody_matchesBlueprintSchema() {
        val eval = DailyEvaluationResult(
            date = "2026-12-08",
            summary = DailySummaryDto(
                totalMinutes = 360,
                positiveMinutes = 90,
                scrollingMinutes = 210,
                scrollingOpenCount = 34,
                awarenessScore = 4,
                honestEvaluation = "Banyak scrolling malam.",
                tomorrowAction = "Jauhkan HP jam 21.00."
            ),
            activities = emptyList()
        )

        val body = service.buildDailySummaryPageBody("db-daily-123", eval)
        val props = body["properties"]!!.jsonObject

        assertEquals("db-daily-123", body["parent"]!!.jsonObject["database_id"]!!.jsonPrimitive.content)
        assertEquals(6.0, props["Total Jam"]!!.jsonObject["number"]!!.jsonPrimitive.content.toDouble(), 0.01)
        assertEquals(1.5, props["Positif (Jam)"]!!.jsonObject["number"]!!.jsonPrimitive.content.toDouble(), 0.01)
        assertEquals(3.5, props["Scrolling (Jam)"]!!.jsonObject["number"]!!.jsonPrimitive.content.toDouble(), 0.01)
        assertEquals(34.0, props["Refleks Buka Scrolling"]!!.jsonObject["number"]!!.jsonPrimitive.content.toDouble(), 0.01)
        assertEquals(4.0, props["Skor Kesadaran"]!!.jsonObject["number"]!!.jsonPrimitive.content.toDouble(), 0.01)
    }

    @Test
    fun buildActivityLogPageBody_includesRelationToDailyPage() {
        val item = ActivityItemDto(
            source = "YouTube",
            category = "Belajar",
            impact = "Positif",
            durationMinutes = 45,
            openCount = 2,
            dominantTime = "Pagi",
            contentDetail = "Tutorial Kotlin Compose"
        )

        val body = service.buildActivityLogPageBody("db-act-456", "daily-page-999", "2026-12-08", item)
        val props = body["properties"]!!.jsonObject

        val title = props["Aktivitas"]!!.jsonObject["title"]!!.jsonArray.first()
            .jsonObject["text"]!!.jsonObject["content"]!!.jsonPrimitive.content
        val relId = props["Daily Summary"]!!.jsonObject["relation"]!!.jsonArray.first()
            .jsonObject["id"]!!.jsonPrimitive.content

        assertEquals("YouTube - Belajar", title)
        assertEquals("daily-page-999", relId)
        assertEquals("Belajar", props["Kategori"]!!.jsonObject["select"]!!.jsonObject["name"]!!.jsonPrimitive.content)
    }

    @Test
    fun computeInitialDelay_rollsToNextDayWhenPassed() {
        val now = LocalDateTime.of(2026, 12, 8, 23, 56, 0)
        val delayMs = SyncScheduler.computeInitialDelayMillis(23, 55, now)
        val hours = delayMs / (1000.0 * 60 * 60)
        assertTrue("Expected ~23.98h delay, got $hours", hours in 23.9..24.0)
    }
}

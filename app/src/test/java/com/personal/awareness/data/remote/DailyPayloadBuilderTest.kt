package com.personal.awareness.data.remote

import com.personal.awareness.data.local.ContextLogEntity
import com.personal.awareness.data.remote.dto.DailyEvaluationResult
import com.personal.awareness.service.AppUsageItem
import com.personal.awareness.service.DailyUsageSnapshot
import com.personal.awareness.service.TimeBucket
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class DailyPayloadBuilderTest {

    @Test
    fun build_aggregatesBraveYouTubeAndShorts() {
        val snapshot = DailyUsageSnapshot(
            date = LocalDate.of(2026, 12, 8),
            totalDurationMillis = 120 * 60_000L,
            totalOpenCount = 15,
            apps = listOf(
                AppUsageItem(
                    packageName = "com.google.android.youtube",
                    appName = "YouTube",
                    durationMillis = 60 * 60_000L,
                    openCount = 5,
                    dominantTime = TimeBucket.MALAM,
                    bucketDurationsMillis = mapOf(TimeBucket.MALAM to 60 * 60_000L)
                )
            )
        )

        val logs = listOf(
            ContextLogEntity(
                date = "2026-12-08",
                packageName = "com.brave.browser",
                sourceApp = "Brave",
                contentTitle = "github.com/owner/repo",
                channelOrDomain = "github.com",
                isShorts = false,
                startedAtMillis = 1000L,
                durationSeconds = 600L
            ),
            ContextLogEntity(
                date = "2026-12-08",
                packageName = "com.brave.browser",
                sourceApp = "Brave",
                contentTitle = "github.com/owner/repo",
                channelOrDomain = "github.com",
                isShorts = false,
                startedAtMillis = 2000L,
                durationSeconds = 300L
            ),
            ContextLogEntity(
                date = "2026-12-08",
                packageName = "com.google.android.youtube",
                sourceApp = "YouTube Shorts",
                contentTitle = "YouTube Shorts",
                channelOrDomain = "YouTube Shorts",
                isShorts = true,
                startedAtMillis = 3000L,
                durationSeconds = 1200L
            )
        )

        val payload = DailyPayloadBuilder.build(snapshot, logs)
        assertEquals("2026-12-08", payload.date)
        assertEquals(1, payload.braveSites.size)
        assertEquals(15.0, payload.braveSites.first().durationMinutes, 0.01)
        assertEquals(2, payload.braveSites.first().sessions)
        assertEquals(20, payload.youtubeShortsMinutes)
        assertEquals(1, payload.youtubeShortsSessions)
    }

    @Test
    fun geminiDto_decodesBlueprintJsonSchema() {
        val sampleJson = """
            {
              "date": "2026-12-08",
              "summary": {
                "total_minutes": 360,
                "positive_minutes": 90,
                "scrolling_minutes": 210,
                "scrolling_open_count": 34,
                "awareness_score": 4,
                "honest_evaluation": "Hari ini 3.5 jam habis untuk scrolling.",
                "tomorrow_action": "Letakkan HP di luar kasur jam 21.00."
              },
              "activities": [
                {
                  "source": "Instagram",
                  "category": "Scrolling (Hal Buruk)",
                  "impact": "Negatif",
                  "duration_minutes": 180,
                  "open_count": 28,
                  "dominant_time": "Malam",
                  "content_detail": "Scrolling feed/reels"
                }
              ]
            }
        """.trimIndent()

        val decoded = Json.decodeFromString<DailyEvaluationResult>(sampleJson)
        assertEquals("2026-12-08", decoded.date)
        assertEquals(4, decoded.summary.awarenessScore)
        assertEquals("Scrolling (Hal Buruk)", decoded.activities.first().category)
    }
}

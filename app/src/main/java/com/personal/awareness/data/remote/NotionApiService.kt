package com.personal.awareness.data.remote

import com.personal.awareness.data.remote.dto.ActivityItemDto
import com.personal.awareness.data.remote.dto.DailyEvaluationResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

data class NotionSyncResult(
    val dailyPageId: String,
    val syncedActivityCount: Int
)

class NotionApiService(
    private val client: OkHttpClient = defaultClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun syncDailyEvaluation(
        notionToken: String,
        dailySummaryDbId: String,
        activityLogDbId: String,
        evaluation: DailyEvaluationResult
    ): Result<NotionSyncResult> = withContext(Dispatchers.IO) {
        if (notionToken.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Notion Integration Token belum diisi di Pengaturan.")
            )
        }
        if (dailySummaryDbId.isBlank() || activityLogDbId.isBlank()) {
            return@withContext Result.failure(
                IllegalStateException("Database ID Daily Summary / Activity Log belum lengkap.")
            )
        }

        runCatching {
            val dailyBody = buildDailySummaryPageBody(dailySummaryDbId.trim(), evaluation)
            val dailyPageId = createNotionPage(notionToken.trim(), dailyBody)

            var createdActivities = 0
            for (activity in evaluation.activities) {
                val activityBody = buildActivityLogPageBody(
                    databaseId = activityLogDbId.trim(),
                    dailyPageId = dailyPageId,
                    date = evaluation.date,
                    item = activity
                )
                createNotionPage(notionToken.trim(), activityBody)
                createdActivities++
            }

            NotionSyncResult(
                dailyPageId = dailyPageId,
                syncedActivityCount = createdActivities
            )
        }
    }

    private fun createNotionPage(token: String, body: JsonObject): String {
        val request = Request.Builder()
            .url(PAGES_ENDPOINT)
            .addHeader("Authorization", "Bearer $token")
            .addHeader("Notion-Version", NOTION_VERSION)
            .addHeader("Content-Type", "application/json")
            .post(body.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        client.newCall(request).execute().use { response ->
            val rawBody = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                throw IllegalStateException("Notion API error (${response.code}): ${rawBody.take(300)}")
            }
            val parsed = json.parseToJsonElement(rawBody).jsonObject
            return parsed["id"]?.jsonPrimitive?.content
                ?: throw IllegalStateException("Notion API tidak mengembalikan page_id.")
        }
    }

    internal fun buildDailySummaryPageBody(
        databaseId: String,
        evaluation: DailyEvaluationResult
    ): JsonObject {
        val s = evaluation.summary
        return buildJsonObject {
            put("parent", buildJsonObject {
                put("database_id", databaseId)
            })
            put("properties", buildJsonObject {
                put("Date Title", titleProp(evaluation.date))
                put("Tanggal", dateProp(evaluation.date))
                put("Total Jam", numberProp(minutesToHours(s.totalMinutes)))
                put("Positif (Jam)", numberProp(minutesToHours(s.positiveMinutes)))
                put("Scrolling (Jam)", numberProp(minutesToHours(s.scrollingMinutes)))
                put("Refleks Buka Scrolling", numberProp(s.scrollingOpenCount.toDouble()))
                put("Skor Kesadaran", numberProp(s.awarenessScore.coerceIn(1, 10).toDouble()))
                put("Evaluasi AI", richTextProp(s.honestEvaluation))
                put("Saran Besok", richTextProp(s.tomorrowAction))
            })
        }
    }

    internal fun buildActivityLogPageBody(
        databaseId: String,
        dailyPageId: String,
        date: String,
        item: ActivityItemDto
    ): JsonObject {
        val activityTitle = if (item.source.equals("YouTube", ignoreCase = true) ||
            item.source.equals("Brave", ignoreCase = true)
        ) {
            "${item.source} - ${item.category}"
        } else {
            item.source
        }

        return buildJsonObject {
            put("parent", buildJsonObject {
                put("database_id", databaseId)
            })
            put("properties", buildJsonObject {
                put("Aktivitas", titleProp(activityTitle))
                put("Daily Summary", buildJsonObject {
                    put("relation", buildJsonArray {
                        add(buildJsonObject { put("id", dailyPageId) })
                    })
                })
                put("Tanggal", dateProp(date))
                put("Kategori", selectProp(item.category))
                put("Dampak", selectProp(item.impact))
                put("Durasi (Menit)", numberProp(item.durationMinutes.toDouble()))
                put("Frekuensi Buka", numberProp(item.openCount.toDouble()))
                put("Waktu Dominan", selectProp(item.dominantTime))
                put("Detail Konten", richTextProp(item.contentDetail))
            })
        }
    }

    private fun titleProp(value: String): JsonObject = buildJsonObject {
        put("title", buildJsonArray {
            add(buildJsonObject {
                put("text", buildJsonObject {
                    put("content", value.take(200))
                })
            })
        })
    }

    private fun richTextProp(value: String): JsonObject = buildJsonObject {
        put("rich_text", buildJsonArray {
            add(buildJsonObject {
                put("text", buildJsonObject {
                    put("content", value.take(MAX_RICH_TEXT_LENGTH))
                })
            })
        })
    }

    private fun dateProp(isoDate: String): JsonObject = buildJsonObject {
        put("date", buildJsonObject {
            put("start", isoDate)
        })
    }

    private fun numberProp(value: Double): JsonObject = buildJsonObject {
        put("number", value)
    }

    private fun selectProp(optionName: String): JsonObject = buildJsonObject {
        put("select", buildJsonObject {
            put("name", optionName)
        })
    }

    private fun minutesToHours(minutes: Int): Double {
        return ((minutes / 60.0) * 10.0).roundToInt() / 10.0
    }

    companion object {
        private const val PAGES_ENDPOINT = "https://api.notion.com/v1/pages"
        private const val NOTION_VERSION = "2022-06-28"
        private const val MAX_RICH_TEXT_LENGTH = 1900
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

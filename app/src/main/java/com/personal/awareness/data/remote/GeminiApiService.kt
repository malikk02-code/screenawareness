package com.personal.awareness.data.remote

import com.personal.awareness.data.remote.dto.DailyEvaluationResult
import com.personal.awareness.data.remote.dto.DailyRawPayload
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class GeminiApiService(
    private val client: OkHttpClient = defaultClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        isLenient = true
    }

    suspend fun evaluateDay(
        apiKey: String,
        payload: DailyRawPayload
    ): Result<DailyEvaluationResult> = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext Result.failure(IllegalStateException("Gemini API Key belum diisi di Pengaturan."))
        }

        runCatching {
            val payloadJson = json.encodeToString(payload)
            val requestBodyJson = buildRequestJson(payloadJson).toString()

            val request = Request.Builder()
                .url(ENDPOINT_URL)
                .addHeader("x-goog-api-key", apiKey.trim())
                .addHeader("Content-Type", "application/json")
                .post(requestBodyJson.toRequestBody(JSON_MEDIA_TYPE))
                .build()

            client.newCall(request).execute().use { response ->
                val rawBody = response.body?.string().orEmpty()
                if (!response.isSuccessful) {
                    val snippet = rawBody.take(300)
                    throw IllegalStateException("Gemini API error (${response.code}): $snippet")
                }

                val root = json.parseToJsonElement(rawBody).jsonObject
                val textContent = root["candidates"]
                    ?.jsonArray
                    ?.firstOrNull()
                    ?.jsonObject
                    ?.get("content")
                    ?.jsonObject
                    ?.get("parts")
                    ?.jsonArray
                    ?.firstOrNull()
                    ?.jsonObject
                    ?.get("text")
                    ?.jsonPrimitive
                    ?.content
                    ?: throw IllegalStateException("Respons Gemini kosong atau tidak memiliki teks JSON.")

                json.decodeFromString<DailyEvaluationResult>(textContent)
            }
        }
    }

    private fun buildRequestJson(payloadJson: String): JsonObject = buildJsonObject {
        put("systemInstruction", buildJsonObject {
            put("parts", buildJsonArray {
                add(buildJsonObject {
                    put("text", SYSTEM_PROMPT)
                })
            })
        })
        put("contents", buildJsonArray {
            add(buildJsonObject {
                put("role", "user")
                put("parts", buildJsonArray {
                    add(buildJsonObject {
                        put(
                            "text",
                            "Analisis data penggunaan HP harian berikut dan kembalikan JSON terstruktur sesuai skema:\n$payloadJson"
                        )
                    })
                })
            })
        })
        put("generationConfig", buildJsonObject {
            put("temperature", 0.3)
            put("responseMimeType", "application/json")
            put("responseSchema", buildResponseSchema())
        })
    }

    private fun buildResponseSchema(): JsonObject = buildJsonObject {
        put("type", "OBJECT")
        put("properties", buildJsonObject {
            put("date", buildJsonObject { put("type", "STRING") })
            put("summary", buildJsonObject {
                put("type", "OBJECT")
                put("properties", buildJsonObject {
                    put("total_minutes", buildJsonObject { put("type", "INTEGER") })
                    put("positive_minutes", buildJsonObject { put("type", "INTEGER") })
                    put("scrolling_minutes", buildJsonObject { put("type", "INTEGER") })
                    put("scrolling_open_count", buildJsonObject { put("type", "INTEGER") })
                    put("awareness_score", buildJsonObject { put("type", "INTEGER") })
                    put("honest_evaluation", buildJsonObject { put("type", "STRING") })
                    put("tomorrow_action", buildJsonObject { put("type", "STRING") })
                })
                put("required", buildJsonArray {
                    listOf(
                        "total_minutes",
                        "positive_minutes",
                        "scrolling_minutes",
                        "scrolling_open_count",
                        "awareness_score",
                        "honest_evaluation",
                        "tomorrow_action"
                    ).forEach { add(JsonPrimitive(it)) }
                })
            })
            put("activities", buildJsonObject {
                put("type", "ARRAY")
                put("items", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("source", buildJsonObject { put("type", "STRING") })
                        put("category", buildJsonObject {
                            put("type", "STRING")
                            put("enum", buildJsonArray {
                                CATEGORIES.forEach { add(JsonPrimitive(it)) }
                            })
                        })
                        put("impact", buildJsonObject {
                            put("type", "STRING")
                            put("enum", buildJsonArray {
                                IMPACTS.forEach { add(JsonPrimitive(it)) }
                            })
                        })
                        put("duration_minutes", buildJsonObject { put("type", "INTEGER") })
                        put("open_count", buildJsonObject { put("type", "INTEGER") })
                        put("dominant_time", buildJsonObject {
                            put("type", "STRING")
                            put("enum", buildJsonArray {
                                DOMINANT_TIMES.forEach { add(JsonPrimitive(it)) }
                            })
                        })
                        put("content_detail", buildJsonObject { put("type", "STRING") })
                    })
                    put("required", buildJsonArray {
                        listOf(
                            "source",
                            "category",
                            "impact",
                            "duration_minutes",
                            "open_count",
                            "dominant_time",
                            "content_detail"
                        ).forEach { add(JsonPrimitive(it)) }
                    })
                })
            })
        })
        put("required", buildJsonArray {
            add(JsonPrimitive("date"))
            add(JsonPrimitive("summary"))
            add(JsonPrimitive("activities"))
        })
    }

    companion object {
        private const val MODEL = "gemini-2.5-flash"
        private const val ENDPOINT_URL =
            "https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        val CATEGORIES = listOf(
            "Kerja",
            "Belajar",
            "Produktif",
            "Komunikasi",
            "Utilitas",
            "Hiburan Wajar",
            "Scrolling (Hal Buruk)"
        )

        val IMPACTS = listOf("Positif", "Netral", "Negatif")
        val DOMINANT_TIMES = listOf("Pagi", "Siang", "Sore", "Malam")

        private val SYSTEM_PROMPT = """
            Kamu adalah asisten evaluasi kesadaran digital (self-awareness) pribadi yang jujur, lugas, dan berbasis data.
            Tugasmu menganalisis log penggunaan HP harian (durasi, frekuensi buka, waktu dominan, serta konteks situs Brave & video/Shorts YouTube).

            Aturan kategorisasi (WAJIB berdasarkan konteks, bukan hanya nama aplikasi):
            - Positif:
              * Kerja: tools kerja, email kerja, dokumen, coding/riset kerja di Brave/YouTube
              * Belajar: video tutorial di YouTube, dokumentasi teknis, artikel edukasi di Brave
              * Produktif: catatan, manajemen tugas, baca berita/buku bermanfaat
            - Netral:
              * Komunikasi: WhatsApp, Telepon, Telegram
              * Utilitas: Maps, Gojek/Grab, m-Banking, Settings, Kalkulator
              * Hiburan Wajar: menonton 1 video panjang/podcast/film utuh di YouTube
            - Negatif:
              * Scrolling (Hal Buruk): Instagram, TikTok, YouTube Shorts, situs hiburan tanpa tujuan

            Instruksi penting:
            1. Pisahkan YouTube Shorts sebagai entri aktivitas tersendiri berkategori "Scrolling (Hal Buruk)" dengan dampak "Negatif".
            2. Jika YouTube atau Brave digunakan untuk lebih dari satu konteks (misal Belajar dan Hiburan Wajar), pecah menjadi beberapa entri aktivitas sesuai konteksnya dengan ringkasan content_detail yang jelas.
            3. Hitung summary: total_minutes, positive_minutes (Kerja+Belajar+Produktif), scrolling_minutes, scrolling_open_count, dan awareness_score (skala 1-10, makin rendah jika scrolling & refleks buka tinggi).
            4. Tulis honest_evaluation dalam bahasa Indonesia yang jujur, langsung menyoroti kebiasaan buruk berulang dan jam rawan kambuh (maks 2-3 kalimat).
            5. Tulis tomorrow_action berupa 1 langkah konkret, spesifik, dan realistis untuk besok.
        """.trimIndent()

        private fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(20, TimeUnit.SECONDS)
            .readTimeout(60, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}

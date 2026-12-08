package com.personal.awareness.data.remote.dto

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DailyEvaluationResult(
    val date: String,
    val summary: DailySummaryDto,
    val activities: List<ActivityItemDto>
)

@Serializable
data class DailySummaryDto(
    @SerialName("total_minutes")
    val totalMinutes: Int,
    @SerialName("positive_minutes")
    val positiveMinutes: Int,
    @SerialName("scrolling_minutes")
    val scrollingMinutes: Int,
    @SerialName("scrolling_open_count")
    val scrollingOpenCount: Int,
    @SerialName("awareness_score")
    val awarenessScore: Int,
    @SerialName("honest_evaluation")
    val honestEvaluation: String,
    @SerialName("tomorrow_action")
    val tomorrowAction: String
)

@Serializable
data class ActivityItemDto(
    val source: String,
    val category: String,
    val impact: String,
    @SerialName("duration_minutes")
    val durationMinutes: Int,
    @SerialName("open_count")
    val openCount: Int,
    @SerialName("dominant_time")
    val dominantTime: String,
    @SerialName("content_detail")
    val contentDetail: String
)

@Serializable
data class DailyRawPayload(
    val date: String,
    @SerialName("total_screen_minutes")
    val totalScreenMinutes: Int,
    @SerialName("total_open_count")
    val totalOpenCount: Int,
    val apps: List<RawAppUsageDto>,
    @SerialName("brave_sites")
    val braveSites: List<RawContextGroupDto>,
    @SerialName("youtube_videos")
    val youtubeVideos: List<RawContextGroupDto>,
    @SerialName("youtube_shorts_minutes")
    val youtubeShortsMinutes: Int,
    @SerialName("youtube_shorts_sessions")
    val youtubeShortsSessions: Int
)

@Serializable
data class RawAppUsageDto(
    @SerialName("app_name")
    val appName: String,
    @SerialName("package_name")
    val packageName: String,
    @SerialName("duration_minutes")
    val durationMinutes: Int,
    @SerialName("open_count")
    val openCount: Int,
    @SerialName("dominant_time")
    val dominantTime: String,
    @SerialName("time_breakdown_minutes")
    val timeBreakdownMinutes: Map<String, Int>
)

@Serializable
data class RawContextGroupDto(
    val title: String,
    val detail: String? = null,
    @SerialName("duration_minutes")
    val durationMinutes: Double,
    val sessions: Int
)

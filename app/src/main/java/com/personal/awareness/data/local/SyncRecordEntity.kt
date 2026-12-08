package com.personal.awareness.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "sync_records")
data class SyncRecordEntity(
    @PrimaryKey
    val date: String,
    val status: String, // SUCCESS, FAILED, PENDING
    val syncedAtMillis: Long,
    val totalMinutes: Int = 0,
    val scrollingMinutes: Int = 0,
    val awarenessScore: Int? = null,
    val honestEvaluation: String? = null,
    val tomorrowAction: String? = null,
    val notionDailyPageId: String? = null,
    val errorMessage: String? = null
)

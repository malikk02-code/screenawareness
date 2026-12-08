package com.personal.awareness.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "context_logs",
    indices = [Index(value = ["date"])]
)
data class ContextLogEntity(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    val date: String,
    val packageName: String,
    val sourceApp: String,
    val contentTitle: String,
    val channelOrDomain: String? = null,
    val isShorts: Boolean = false,
    val startedAtMillis: Long,
    val durationSeconds: Long
)

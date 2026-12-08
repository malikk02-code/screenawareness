package com.personal.awareness.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface LogDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertContextLog(log: ContextLogEntity): Long

    @Query("SELECT * FROM context_logs WHERE date = :date ORDER BY startedAtMillis DESC")
    fun observeContextLogsForDate(date: String): Flow<List<ContextLogEntity>>

    @Query("SELECT * FROM context_logs WHERE date = :date ORDER BY startedAtMillis ASC")
    suspend fun getContextLogsForDate(date: String): List<ContextLogEntity>

    @Query("DELETE FROM context_logs WHERE date < :cutoffDate")
    suspend fun deleteContextLogsBefore(cutoffDate: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertSyncRecord(record: SyncRecordEntity)

    @Query("SELECT * FROM sync_records ORDER BY date DESC")
    fun observeAllSyncRecords(): Flow<List<SyncRecordEntity>>

    @Query("SELECT * FROM sync_records ORDER BY syncedAtMillis DESC LIMIT 1")
    fun observeLatestSyncRecord(): Flow<SyncRecordEntity?>

    @Query("SELECT * FROM sync_records WHERE date = :date LIMIT 1")
    suspend fun getSyncRecordByDate(date: String): SyncRecordEntity?
}

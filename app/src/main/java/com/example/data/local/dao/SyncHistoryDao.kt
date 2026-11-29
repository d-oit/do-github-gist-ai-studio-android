package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.example.data.local.entity.SyncHistoryEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SyncHistoryDao {
  @Query("SELECT * FROM sync_history ORDER BY timestamp DESC LIMIT :limit")
  fun observeRecentSyncHistory(limit: Int = 30): Flow<List<SyncHistoryEntity>>

  @Query("SELECT * FROM sync_history ORDER BY timestamp DESC")
  fun observeAllSyncHistory(): Flow<List<SyncHistoryEntity>>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertSyncEvent(entity: SyncHistoryEntity): Long

  @Query("DELETE FROM sync_history") suspend fun clearSyncHistory()

  @Query("DELETE FROM sync_history WHERE id = :id") suspend fun deleteSyncEventById(id: Long)
}

package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Represents a historical record of a Gist synchronization event. Tracks timestamps, status
 * (SUCCESS / FAILURE), messages, synced/failed items, cached items count, and sync trigger (MANUAL,
 * BACKGROUND, OFFLINE_EVENT).
 */
@Entity(tableName = "sync_history")
data class SyncHistoryEntity(
  @PrimaryKey(autoGenerate = true) val id: Long = 0L,
  val timestamp: Long = System.currentTimeMillis(),
  val status: String, // "SUCCESS" or "FAILURE"
  val message: String,
  val syncedCount: Int = 0,
  val failedCount: Int = 0,
  val cachedGistsCount: Int = 0,
  val trigger: String = "MANUAL", // "MANUAL", "BACKGROUND", or "OFFLINE_EVENT"
)

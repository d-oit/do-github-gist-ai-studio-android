package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import com.example.data.local.converters.RoomConverters
import com.example.data.local.dao.GistDao
import com.example.data.local.dao.SearchHistoryDao
import com.example.data.local.dao.SyncHistoryDao
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.SearchHistoryEntity
import com.example.data.local.entity.SyncHistoryEntity

@Database(
  entities =
    [
      GistEntity::class, GistFileEntity::class, SearchHistoryEntity::class, SyncHistoryEntity::class
    ],
  version = 8,
  exportSchema = false
)
@TypeConverters(RoomConverters::class)
abstract class AppDatabase : RoomDatabase() {
  abstract fun gistDao(): GistDao

  abstract fun searchHistoryDao(): SearchHistoryDao

  abstract fun syncHistoryDao(): SyncHistoryDao

  companion object {
    @Volatile private var INSTANCE: AppDatabase? = null

    fun getInstance(context: android.content.Context): AppDatabase {
      return INSTANCE
        ?: synchronized(this) {
          val instance =
            androidx.room.Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "gist_database"
              )
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
          INSTANCE = instance
          instance
        }
    }
  }
}

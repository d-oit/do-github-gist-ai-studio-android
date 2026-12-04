package com.example.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.local.converters.RoomConverters
import com.example.data.local.dao.GistCommentDao
import com.example.data.local.dao.GistDao
import com.example.data.local.dao.SearchHistoryDao
import com.example.data.local.dao.SyncHistoryDao
import com.example.data.local.entity.GistCommentEntity
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistSearchFtsEntity
import com.example.data.local.entity.SearchHistoryEntity
import com.example.data.local.entity.SyncHistoryEntity

@Database(
  entities =
    [
      GistEntity::class,
      GistFileEntity::class,
      GistSearchFtsEntity::class,
      GistCommentEntity::class,
      SearchHistoryEntity::class,
      SyncHistoryEntity::class,
    ],
  version = 10,
  exportSchema = false,
)
@TypeConverters(RoomConverters::class)
abstract class AppDatabase : RoomDatabase() {
  abstract fun gistDao(): GistDao

  abstract fun gistCommentDao(): GistCommentDao

  abstract fun searchHistoryDao(): SearchHistoryDao

  abstract fun syncHistoryDao(): SyncHistoryDao

  companion object {
    private const val VERSION_BEFORE_FTS = 8
    private const val VERSION_WITH_FTS = 9
    private const val VERSION_WITH_COMMENTS = 10

    /** Non-destructive migration adding the SQLite FTS4 full-text search index table. */
    val MIGRATION_8_9 =
      object : Migration(VERSION_BEFORE_FTS, VERSION_WITH_FTS) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE VIRTUAL TABLE IF NOT EXISTS `gists_fts` USING FTS4(
              `gistId` TEXT NOT NULL,
              `description` TEXT NOT NULL,
              `filenames` TEXT NOT NULL,
              `languages` TEXT NOT NULL,
              `tags` TEXT NOT NULL,
              `content` TEXT NOT NULL,
              tokenize=unicode61
            )
            """
              .trimIndent(),
          )
        }
      }

    /** Non-destructive migration adding offline-first local storage for Gist comments. */
    val MIGRATION_9_10 =
      object : Migration(VERSION_WITH_FTS, VERSION_WITH_COMMENTS) {
        override fun migrate(db: SupportSQLiteDatabase) {
          db.execSQL(
            """
            CREATE TABLE IF NOT EXISTS `gist_comments` (
              `id` INTEGER NOT NULL,
              `gistId` TEXT NOT NULL,
              `nodeId` TEXT NOT NULL,
              `url` TEXT NOT NULL,
              `body` TEXT NOT NULL,
              `authorLogin` TEXT NOT NULL,
              `authorId` INTEGER NOT NULL,
              `authorAvatarUrl` TEXT NOT NULL,
              `createdAt` TEXT NOT NULL,
              `updatedAt` TEXT NOT NULL,
              `isLocalOnly` INTEGER NOT NULL,
              `isDirty` INTEGER NOT NULL,
              `isDeleted` INTEGER NOT NULL,
              PRIMARY KEY(`id`)
            )
            """
              .trimIndent(),
          )
          db.execSQL(
            "CREATE INDEX IF NOT EXISTS `index_gist_comments_gistId` ON `gist_comments` (`gistId`)",
          )
        }
      }

    @Volatile private var INSTANCE: AppDatabase? = null

    fun getInstance(context: android.content.Context): AppDatabase {
      return INSTANCE
        ?: synchronized(this) {
          val instance =
            androidx.room.Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "gist_database",
              )
              .addMigrations(MIGRATION_8_9, MIGRATION_9_10)
              .fallbackToDestructiveMigration(dropAllTables = true)
              .build()
          INSTANCE = instance
          instance
        }
    }
  }
}

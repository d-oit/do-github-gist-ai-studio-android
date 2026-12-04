package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistSearchFtsEntity
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.search.GistFullTextSearchEngine
import kotlinx.coroutines.flow.Flow

@Dao
interface GistDao {

  @Transaction
  @Query("SELECT * FROM gists WHERE isDeleted = 0 ORDER BY createdAt DESC")
  fun observeAllGists(): Flow<List<GistWithFiles>>

  @Transaction
  @Query("SELECT * FROM gists WHERE id = :id AND isDeleted = 0")
  fun observeGistById(id: String): Flow<GistWithFiles?>

  @Transaction
  @Query("SELECT * FROM gists WHERE id = :id AND isDeleted = 0")
  suspend fun getGistById(id: String): GistWithFiles?

  @Transaction
  @Query("SELECT * FROM gists WHERE id = :id")
  suspend fun getGistByIdIncludingDeleted(id: String): GistWithFiles?

  @Insert(onConflict = OnConflictStrategy.REPLACE) suspend fun insertGist(gist: GistEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertFiles(files: List<GistFileEntity>)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertFtsEntry(entry: GistSearchFtsEntity)

  @Query("DELETE FROM gists_fts WHERE gistId = :gistId")
  suspend fun deleteFtsByGistId(gistId: String)

  @Query("DELETE FROM gists_fts") suspend fun clearAllFts()

  @Query("SELECT COUNT(*) FROM gists_fts") suspend fun countFtsEntries(): Int

  @Query("DELETE FROM gist_files WHERE gistId = :gistId")
  suspend fun deleteFilesByGistId(gistId: String)

  @Query("DELETE FROM gists WHERE id = :id") suspend fun deleteGistById(id: String)

  @Query("UPDATE gists SET tags = :tags WHERE id = :id")
  suspend fun updateTags(id: String, tags: List<String>)

  @Query("UPDATE gists SET isStarred = :isStarred, isStarredDirty = :isStarredDirty WHERE id = :id")
  suspend fun updateStarState(id: String, isStarred: Boolean, isStarredDirty: Boolean)

  @Query("UPDATE gists SET isPinned = :isPinned WHERE id = :id")
  suspend fun updatePinState(id: String, isPinned: Boolean)

  @Transaction
  suspend fun upsertGistWithFiles(gist: GistEntity, files: List<GistFileEntity>) {
    deleteFilesByGistId(gist.id)
    insertGist(gist)
    insertFiles(files)
    deleteFtsByGistId(gist.id)
    insertFtsEntry(GistFullTextSearchEngine.buildFtsEntity(gist, files))
  }

  /**
   * Atomically persists a Gist with encrypted [files] while indexing decrypted searchable fields
   * into the Room SQLite FTS4 virtual table `gists_fts`.
   */
  @Transaction
  suspend fun upsertGistWithFilesAndFts(
    gist: GistEntity,
    files: List<GistFileEntity>,
    ftsEntry: GistSearchFtsEntity,
  ) {
    deleteFilesByGistId(gist.id)
    insertGist(gist)
    insertFiles(files)
    deleteFtsByGistId(gist.id)
    insertFtsEntry(ftsEntry)
  }

  @Transaction
  suspend fun upsertFtsEntry(entry: GistSearchFtsEntity) {
    deleteFtsByGistId(entry.gistId)
    insertFtsEntry(entry)
  }

  @Transaction
  suspend fun deleteGistAndFtsById(id: String) {
    deleteFtsByGistId(id)
    deleteGistById(id)
  }

  @Transaction
  @Query(
    "SELECT * FROM gists WHERE isDirty = 1 OR isLocalOnly = 1 OR isDeleted = 1 OR isStarredDirty = 1",
  )
  suspend fun getUnsynchronizedGists(): List<GistWithFiles>

  @Transaction
  @Query(
    "SELECT * FROM gists WHERE isDirty = 1 OR isLocalOnly = 1 OR isDeleted = 1 OR isStarredDirty = 1",
  )
  fun observeUnsynchronizedGists(): Flow<List<GistWithFiles>>

  /**
   * Executes a native SQLite FTS4 `MATCH` full-text query against the `gists_fts` virtual table
   * joined with active (non-deleted) local Gists.
   */
  @Transaction
  @Query(
    """
        SELECT DISTINCT gists.* FROM gists
        INNER JOIN gists_fts ON gists.id = gists_fts.gistId
        WHERE gists.isDeleted = 0 AND gists_fts MATCH :ftsQuery
        ORDER BY gists.isPinned DESC, gists.updatedAt DESC
    """,
  )
  fun searchLocalGistsFts(ftsQuery: String): Flow<List<GistWithFiles>>

  @Transaction
  @Query(
    """
        SELECT DISTINCT gists.* FROM gists
        INNER JOIN gists_fts ON gists.id = gists_fts.gistId
        WHERE gists.isDeleted = 0 AND gists_fts MATCH :ftsQuery
        ORDER BY gists.isPinned DESC, gists.updatedAt DESC
    """,
  )
  suspend fun searchLocalGistsFtsDirect(ftsQuery: String): List<GistWithFiles>

  @Transaction
  @Query(
    """
        SELECT DISTINCT gists.* FROM gists
        LEFT JOIN gist_files ON gists.id = gist_files.gistId
        WHERE gists.isDeleted = 0 AND (gists.description LIKE '%' || :query || '%'
           OR gist_files.filename LIKE '%' || :query || '%'
           OR gist_files.content LIKE '%' || :query || '%')
        ORDER BY gists.createdAt DESC
    """,
  )
  fun searchLocalGists(query: String): Flow<List<GistWithFiles>>

  @Transaction
  @Query("SELECT * FROM gists WHERE isLocalOnly = 0 AND isDeleted = 0")
  suspend fun getSyncedGists(): List<GistWithFiles>

  @Transaction
  @Query("SELECT * FROM gists WHERE isStarred = 1 AND isDeleted = 0 ORDER BY createdAt DESC")
  suspend fun getStarredGists(): List<GistWithFiles>

  @Transaction
  @Query("SELECT * FROM gists WHERE isStarred = 1 AND isDeleted = 0 ORDER BY createdAt DESC")
  fun observeStarredGists(): Flow<List<GistWithFiles>>

  @Query("DELETE FROM gists") suspend fun deleteAllGists()

  @Query("DELETE FROM gist_files") suspend fun deleteAllFiles()

  @Transaction
  suspend fun clearAllData() {
    clearAllFts()
    deleteAllFiles()
    deleteAllGists()
  }
}

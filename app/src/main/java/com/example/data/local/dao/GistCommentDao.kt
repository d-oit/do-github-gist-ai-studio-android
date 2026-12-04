package com.example.data.local.dao

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import com.example.data.local.entity.GistCommentEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface GistCommentDao {
  @Query(
    "SELECT * FROM gist_comments WHERE gistId = :gistId AND isDeleted = 0 " +
      "ORDER BY createdAt ASC, id ASC",
  )
  fun observeCommentsForGist(gistId: String): Flow<List<GistCommentEntity>>

  @Query(
    "SELECT * FROM gist_comments WHERE gistId = :gistId AND isDeleted = 0 " +
      "ORDER BY createdAt ASC, id ASC",
  )
  suspend fun getCommentsForGist(gistId: String): List<GistCommentEntity>

  @Query("SELECT * FROM gist_comments WHERE gistId = :gistId")
  suspend fun getAllCommentsForGistIncludingDeleted(gistId: String): List<GistCommentEntity>

  @Query("SELECT * FROM gist_comments WHERE id = :id")
  suspend fun getCommentById(id: Long): GistCommentEntity?

  @Query(
    "SELECT * FROM gist_comments " +
      "WHERE isLocalOnly = 1 OR isDirty = 1 OR isDeleted = 1 " +
      "ORDER BY createdAt ASC, id ASC",
  )
  fun observeUnsynchronizedComments(): Flow<List<GistCommentEntity>>

  @Query(
    "SELECT * FROM gist_comments " +
      "WHERE isLocalOnly = 1 OR isDirty = 1 OR isDeleted = 1 " +
      "ORDER BY createdAt ASC, id ASC",
  )
  suspend fun getUnsynchronizedComments(): List<GistCommentEntity>

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertComment(comment: GistCommentEntity)

  @Insert(onConflict = OnConflictStrategy.REPLACE)
  suspend fun insertComments(comments: List<GistCommentEntity>)

  @Query("DELETE FROM gist_comments WHERE id = :id") suspend fun deleteCommentById(id: Long)

  @Query("DELETE FROM gist_comments WHERE gistId = :gistId")
  suspend fun deleteCommentsForGist(gistId: String)

  @Query("DELETE FROM gist_comments") suspend fun deleteAllComments()

  @Query("UPDATE gist_comments SET gistId = :newGistId WHERE gistId = :oldGistId")
  suspend fun remapGistId(oldGistId: String, newGistId: String)

  @Transaction
  suspend fun replaceLocalCommentWithRemote(localId: Long, remoteComment: GistCommentEntity) {
    deleteCommentById(localId)
    insertComment(remoteComment)
  }

  /**
   * Merges freshly fetched GitHub comments into Room while preserving any unsynchronized local
   * mutations (`isLocalOnly`, `isDirty`, `isDeleted`).
   */
  @Transaction
  suspend fun reconcileRemoteComments(gistId: String, remoteComments: List<GistCommentEntity>) {
    val existing = getAllCommentsForGistIncludingDeleted(gistId)
    val protectedIds =
      existing.filter { it.isLocalOnly || it.isDirty || it.isDeleted }.map { it.id }.toSet()
    val remoteIds = remoteComments.map { it.id }.toSet()

    existing
      .filter { !protectedIds.contains(it.id) && !remoteIds.contains(it.id) }
      .forEach { stale -> deleteCommentById(stale.id) }

    val toUpsert = remoteComments.filter { !protectedIds.contains(it.id) }
    if (toUpsert.isNotEmpty()) {
      insertComments(toUpsert)
    }
  }
}

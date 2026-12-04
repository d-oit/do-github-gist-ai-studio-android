package com.example.data.repository

import com.example.core.util.UtcTimeFormatter
import com.example.data.local.entity.GistCommentEntity
import com.example.data.local.entity.toCommentResponse
import com.example.data.local.entity.toEntity
import com.example.data.remote.api.GitHubHttpHeaders
import com.example.data.remote.api.extractETag
import com.example.data.remote.model.GistCommentRequest
import com.example.data.remote.model.GistCommentResponse
import java.io.IOException
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOf
import retrofit2.HttpException

private const val HTTP_NO_CONTENT = 204
private const val HTTP_UNAUTHORIZED = 401
private const val HTTP_FORBIDDEN = 403
private const val HTTP_NOT_FOUND = 404
private const val HTTP_UNPROCESSABLE = 422
private const val DRAFT_ID_PREFIX = "draft_"
private const val TOKEN_MISSING_ERROR = "GitHub token is not configured"
private const val BLANK_COMMENT_ERROR = "Comment body cannot be blank"

private val localCommentIdCounter = AtomicLong(0L)

internal fun nextLocalCommentId(): Long {
  val candidate = -System.currentTimeMillis()
  return localCommentIdCounter.updateAndGet { prev ->
    if (prev == 0L || candidate < prev) candidate else prev - 1L
  }
}

private fun isPermanentClientError(error: Throwable): Boolean {
  val httpError = error as? HttpException ?: return false
  return httpError.code() == HTTP_UNAUTHORIZED ||
    httpError.code() == HTTP_FORBIDDEN ||
    httpError.code() == HTTP_UNPROCESSABLE
}

private suspend fun GistRepository.isParentGistLocalOnly(gistId: String): Boolean {
  if (gistId.startsWith(DRAFT_ID_PREFIX)) return true
  return gistDao.getGistById(gistId)?.gist?.isLocalOnly == true
}

/** Observes locally stored (non-deleted) comments for a Gist reactively from Room. */
fun GistRepository.observeGistComments(gistId: String): Flow<List<GistCommentEntity>> =
  gistCommentDao?.observeCommentsForGist(gistId) ?: flowOf(emptyList())

/**
 * Fetches comments for a Gist from GitHub and reconciles them into local Room storage while
 * preserving unsynchronized offline mutations (`isLocalOnly`, `isDirty`, `isDeleted`). Falls back
 * gracefully to cached Room comments when offline, in Offline-Only mode, or for local-only drafts.
 */
suspend fun GistRepository.fetchGistComments(gistId: String): Result<List<GistCommentResponse>> {
  val dao = gistCommentDao
  val cached = dao?.getCommentsForGist(gistId).orEmpty()

  if (dao != null && (isParentGistLocalOnly(gistId) || configPrefs.isOfflineOnly())) {
    return Result.success(cached.map { it.toCommentResponse() })
  }

  val token = configPrefs.getGithubToken().trim()
  if (token.isEmpty()) {
    return if (dao != null && cached.isNotEmpty()) {
      Result.success(cached.map { it.toCommentResponse() })
    } else {
      Result.failure(Exception(TOKEN_MISSING_ERROR))
    }
  }

  return try {
    val savedEtag = if (dao != null) getGistCommentsEtag(gistId) else null
    val response = apiService.getGistCommentsWithResponse(id = gistId, ifNoneMatch = savedEtag)
    if (response.code() == GitHubHttpHeaders.HTTP_NOT_MODIFIED) {
      return Result.success(cached.map { it.toCommentResponse() })
    }
    if (!response.isSuccessful) {
      throw HttpException(response)
    }
    val freshEtag = response.extractETag()
    if (!freshEtag.isNullOrBlank()) {
      saveGistCommentsEtag(gistId, freshEtag)
    }
    val remoteComments = response.body().orEmpty()
    if (dao != null) {
      val entities = remoteComments.mapNotNull { it.toEntity(gistId = gistId) }
      dao.reconcileRemoteComments(gistId, entities)
      Result.success(dao.getCommentsForGist(gistId).map { it.toCommentResponse() })
    } else {
      Result.success(remoteComments)
    }
  } catch (e: IOException) {
    if (dao != null) {
      Result.success(dao.getCommentsForGist(gistId).map { it.toCommentResponse() })
    } else {
      Result.failure(e)
    }
  } catch (e: Exception) {
    if (dao != null && cached.isNotEmpty()) {
      Result.success(dao.getCommentsForGist(gistId).map { it.toCommentResponse() })
    } else {
      Result.failure(e)
    }
  }
}

/**
 * Adds a comment using offline-first persistence: writes immediately to Room with `isLocalOnly =
 * true`, then attempts an immediate GitHub push when online and authenticated. If offline, in
 * Offline-Only mode, or attached to a local-only draft Gist, the comment remains queued for
 * background synchronization via `GistSyncWorker`.
 */
suspend fun GistRepository.postGistComment(
  gistId: String,
  body: String,
): Result<GistCommentResponse> {
  val trimmedBody = body.trim()
  if (trimmedBody.isEmpty()) {
    return Result.failure(IllegalArgumentException(BLANK_COMMENT_ERROR))
  }

  val dao = gistCommentDao
  val token = configPrefs.getGithubToken().trim()
  if (dao == null) {
    if (token.isEmpty()) {
      return Result.failure(Exception(TOKEN_MISSING_ERROR))
    }
    return try {
      Result.success(apiService.createGistComment(gistId, GistCommentRequest(trimmedBody)))
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  val now = UtcTimeFormatter.nowIsoUtc()
  val localId = nextLocalCommentId()
  val localEntity =
    GistCommentEntity(
      id = localId,
      gistId = gistId,
      body = trimmedBody,
      authorLogin = configPrefs.getOwnerLogin().ifBlank { "anonymous" },
      authorId = configPrefs.getOwnerId(),
      authorAvatarUrl = configPrefs.getOwnerAvatarUrl(),
      createdAt = now,
      updatedAt = now,
      isLocalOnly = true,
      isDirty = false,
      isDeleted = false,
    )
  dao.insertComment(localEntity)

  val canPushNow =
    !configPrefs.isOfflineOnly() && token.isNotEmpty() && !isParentGistLocalOnly(gistId)
  if (!canPushNow) {
    return Result.success(localEntity.toCommentResponse())
  }

  return try {
    val remote = apiService.createGistComment(gistId, GistCommentRequest(trimmedBody))
    invalidateGistCommentsEtag(gistId)
    val syncedEntity =
      remote.toEntity(gistId = gistId, isLocalOnly = false, isDirty = false, isDeleted = false)
    if (syncedEntity != null) {
      dao.replaceLocalCommentWithRemote(localId, syncedEntity)
      Result.success(syncedEntity.toCommentResponse())
    } else {
      Result.success(localEntity.toCommentResponse())
    }
  } catch (e: Exception) {
    if (isPermanentClientError(e)) {
      dao.deleteCommentById(localId)
      Result.failure(e)
    } else {
      // Keep locally queued with isLocalOnly = true for background sync
      Result.success(localEntity.toCommentResponse())
    }
  }
}

/**
 * Updates an existing comment locally in Room first (`isDirty = true` for synced comments, or
 * updates the local draft in-place for `isLocalOnly` comments) and pushes immediately if online.
 */
suspend fun GistRepository.updateGistComment(
  gistId: String,
  commentId: Long,
  body: String,
): Result<GistCommentResponse> {
  val trimmedBody = body.trim()
  if (trimmedBody.isEmpty()) {
    return Result.failure(IllegalArgumentException(BLANK_COMMENT_ERROR))
  }

  val dao = gistCommentDao
  val token = configPrefs.getGithubToken().trim()
  if (dao == null) {
    if (token.isEmpty()) {
      return Result.failure(Exception(TOKEN_MISSING_ERROR))
    }
    return try {
      Result.success(
        apiService.updateGistComment(gistId, commentId, GistCommentRequest(trimmedBody)),
      )
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  val existing = dao.getCommentById(commentId)
  val now = UtcTimeFormatter.nowIsoUtc()
  val isLocalOnly = existing?.isLocalOnly ?: (commentId < 0L)
  val updatedLocal =
    (existing
        ?: GistCommentEntity(
          id = commentId,
          gistId = gistId,
          body = trimmedBody,
          authorLogin = configPrefs.getOwnerLogin().ifBlank { "anonymous" },
          authorId = configPrefs.getOwnerId(),
          authorAvatarUrl = configPrefs.getOwnerAvatarUrl(),
          createdAt = now,
          updatedAt = now,
          isLocalOnly = isLocalOnly,
        ))
      .copy(
        body = trimmedBody,
        updatedAt = now,
        isLocalOnly = isLocalOnly,
        isDirty = !isLocalOnly,
        isDeleted = false,
      )
  dao.insertComment(updatedLocal)

  val canPushNow =
    !isLocalOnly &&
      !configPrefs.isOfflineOnly() &&
      token.isNotEmpty() &&
      !isParentGistLocalOnly(gistId)
  if (!canPushNow) {
    return Result.success(updatedLocal.toCommentResponse())
  }

  return try {
    val remote = apiService.updateGistComment(gistId, commentId, GistCommentRequest(trimmedBody))
    invalidateGistCommentsEtag(gistId)
    val syncedEntity =
      remote.toEntity(gistId = gistId, isLocalOnly = false, isDirty = false, isDeleted = false)
        ?: updatedLocal.copy(isDirty = false)
    dao.insertComment(syncedEntity)
    Result.success(syncedEntity.toCommentResponse())
  } catch (e: Exception) {
    if (isPermanentClientError(e)) {
      if (existing != null) dao.insertComment(existing)
      Result.failure(e)
    } else {
      // Keep locally flagged isDirty = true for background sync
      Result.success(updatedLocal.toCommentResponse())
    }
  }
}

/**
 * Deletes a comment offline-first: local-only comments are removed immediately; synced comments are
 * deleted remotely when online or soft-deleted (`isDeleted = true`) in Room for background sync.
 */
suspend fun GistRepository.deleteGistComment(gistId: String, commentId: Long): Result<Unit> {
  val dao = gistCommentDao
  val token = configPrefs.getGithubToken().trim()
  if (dao == null) {
    if (token.isEmpty()) {
      return Result.failure(Exception(TOKEN_MISSING_ERROR))
    }
    return try {
      val response = apiService.deleteGistComment(gistId, commentId)
      if (response.isSuccessful || response.code() == HTTP_NO_CONTENT) {
        Result.success(Unit)
      } else {
        Result.failure(Exception("Failed to delete comment: HTTP ${response.code()}"))
      }
    } catch (e: Exception) {
      Result.failure(e)
    }
  }

  val existing = dao.getCommentById(commentId)
  if (existing != null && existing.isLocalOnly) {
    dao.deleteCommentById(commentId)
    return Result.success(Unit)
  }
  if (existing == null && commentId < 0L) {
    return Result.success(Unit)
  }

  val canPushNow =
    !configPrefs.isOfflineOnly() && token.isNotEmpty() && !isParentGistLocalOnly(gistId)
  if (!canPushNow) {
    if (existing != null) {
      dao.insertComment(existing.copy(isDeleted = true))
    }
    return Result.success(Unit)
  }

  return try {
    val response = apiService.deleteGistComment(gistId, commentId)
    when {
      response.isSuccessful ||
        response.code() == HTTP_NO_CONTENT ||
        response.code() == HTTP_NOT_FOUND -> {
        dao.deleteCommentById(commentId)
        invalidateGistCommentsEtag(gistId)
        Result.success(Unit)
      }
      response.code() == HTTP_UNAUTHORIZED || response.code() == HTTP_FORBIDDEN -> {
        Result.failure(Exception("Failed to delete comment: HTTP ${response.code()}"))
      }
      else -> {
        if (existing != null) {
          dao.insertComment(existing.copy(isDeleted = true))
        }
        Result.success(Unit)
      }
    }
  } catch (e: Exception) {
    if (existing != null) {
      dao.insertComment(existing.copy(isDeleted = true))
      Result.success(Unit)
    } else {
      Result.failure(e)
    }
  }
}

/**
 * Pushes all pending local comment mutations (`isDeleted`, `isLocalOnly`, `isDirty`) to GitHub.
 * Comments belonging to a still-unsynced local draft Gist are skipped until their parent Gist
 * receives a remote GitHub ID and remaps their `gistId`.
 *
 * @return Pair of `(syncedCount, failCount)`.
 */
suspend fun GistRepository.syncPendingComments(): Pair<Int, Int> {
  val dao = gistCommentDao ?: return 0 to 0
  val pendingComments = dao.getUnsynchronizedComments()
  if (pendingComments.isEmpty()) return 0 to 0

  var syncedCount = 0
  var failCount = 0

  for (comment in pendingComments) {
    if (comment.isDeleted && comment.isLocalOnly) {
      dao.deleteCommentById(comment.id)
      syncedCount++
      continue
    }
    if (isParentGistLocalOnly(comment.gistId)) {
      continue
    }

    try {
      when {
        comment.isDeleted -> {
          val response = apiService.deleteGistComment(comment.gistId, comment.id)
          if (
            response.isSuccessful ||
              response.code() == HTTP_NO_CONTENT ||
              response.code() == HTTP_NOT_FOUND
          ) {
            dao.deleteCommentById(comment.id)
            invalidateGistCommentsEtag(comment.gistId)
            syncedCount++
          } else {
            failCount++
          }
        }
        comment.isLocalOnly -> {
          val created =
            apiService.createGistComment(comment.gistId, GistCommentRequest(comment.body))
          val syncedEntity =
            created.toEntity(
              gistId = comment.gistId,
              isLocalOnly = false,
              isDirty = false,
              isDeleted = false,
            )
          if (syncedEntity != null) {
            dao.replaceLocalCommentWithRemote(comment.id, syncedEntity)
            invalidateGistCommentsEtag(comment.gistId)
            syncedCount++
          } else {
            failCount++
          }
        }
        comment.isDirty -> {
          val updated =
            apiService.updateGistComment(
              comment.gistId,
              comment.id,
              GistCommentRequest(comment.body),
            )
          val syncedEntity =
            updated.toEntity(
              gistId = comment.gistId,
              isLocalOnly = false,
              isDirty = false,
              isDeleted = false,
            )
          if (syncedEntity != null) {
            dao.insertComment(syncedEntity)
            invalidateGistCommentsEtag(comment.gistId)
            syncedCount++
          } else {
            failCount++
          }
        }
      }
    } catch (_: Exception) {
      failCount++
    }
  }

  return syncedCount to failCount
}

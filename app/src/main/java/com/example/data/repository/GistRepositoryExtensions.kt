package com.example.data.repository

import com.example.data.local.entity.GistWithFiles
import com.example.data.remote.model.GistFileRequest
import com.example.data.remote.model.GistRequest
import com.example.data.remote.model.GistResponse

private const val HTTP_NO_CONTENT = 204
private const val HTTP_NOT_FOUND = 404

suspend fun GistRepository.syncWithGitHub(trigger: String = "MANUAL"): Result<String> {
  if (configPrefs.getGithubToken().trim().isEmpty()) {
    val msg = "GitHub token is not configured"
    recordSyncEvent(status = "ERROR", message = msg, failedCount = 1, trigger = trigger)
    return Result.failure(Exception(msg))
  }
  val unsynced = getUnsynchronizedGists()
  if (unsynced.isEmpty()) {
    return try {
      val fetchResult = fetchFromRemoteConditional(page = 1)
      if (fetchResult.isSuccess) {
        val conditional = fetchResult.getOrNull()
        val cachedCount = gistDao.getSyncedGists().size
        val msg =
          if (conditional?.wasNotModified == true) {
            "Already fully synchronized (304 Not Modified)"
          } else {
            "Already fully synchronized (fetched from remote)"
          }
        recordSyncEvent(
          status = "SUCCESS",
          message = msg,
          cachedCount = cachedCount,
          trigger = trigger
        )
        Result.success(msg)
      } else {
        val error = fetchResult.exceptionOrNull() ?: Exception("Remote fetch failed")
        recordSyncEvent(
          status = "ERROR",
          message = error.localizedMessage ?: "Remote fetch failed",
          failedCount = 1,
          trigger = trigger
        )
        Result.failure(error)
      }
    } catch (e: Exception) {
      recordSyncEvent(
        status = "ERROR",
        message = e.localizedMessage ?: "Remote fetch failed",
        failedCount = 1,
        trigger = trigger
      )
      Result.failure(e)
    }
  }

  var successCount = 0
  var failCount = 0
  var conflictCount = 0

  for (item in unsynced) {
    try {
      if (item.gist.isDeleted) {
        val response = apiService.deleteGist(item.gist.id)
        if (response.isSuccessful || response.code() == HTTP_NOT_FOUND) {
          gistDao.deleteGistById(item.gist.id)
          successCount++
        } else {
          failCount++
        }
      } else if (item.gist.isLocalOnly) {
        val syncedGists = decryptGistWithFilesList(gistDao.getSyncedGists())
        val matchingGist = findMatchingSyncedGist(syncedGists, item)

        if (matchingGist != null) {
          val updatedSyncedGist =
            matchingGist.gist.copy(
              isPinned = item.gist.isPinned || matchingGist.gist.isPinned,
              isStarred = item.gist.isStarred || matchingGist.gist.isStarred,
              tags = (matchingGist.gist.tags + item.gist.tags).distinct()
            )
          gistDao.deleteGistById(item.gist.id)
          gistDao.insertGist(updatedSyncedGist)
          successCount++
        } else {
          val fileRequests =
            item.files.associate { file ->
              file.filename to GistFileRequest(content = decryptContent(file.content))
            }
          val request =
            GistRequest(
              description = item.gist.description,
              isPublic = item.gist.isPublic,
              files = fileRequests
            )
          val response = apiService.createGist(request)
          val remoteId = response.id
          if (remoteId.isNullOrBlank()) {
            failCount++
          } else {
            if (item.gist.isStarred) {
              try {
                apiService.starGist(remoteId)
              } catch (e: Exception) {
                // Keep synced gist even if optional star request fails
              }
            }
            gistDao.deleteGistById(item.gist.id)
            saveResponseToDb(
              response = response,
              isPinned = item.gist.isPinned,
              isLocalOnly = false,
              isDirty = false,
              isStarred = item.gist.isStarred,
              isStarredDirty = false,
              overrideTags = item.gist.tags
            )
            successCount++
          }
        }
      } else {
        var isStarred = item.gist.isStarred
        var isStarredDirty = item.gist.isStarredDirty

        if (item.gist.isStarredDirty) {
          try {
            val response =
              if (item.gist.isStarred) {
                apiService.starGist(item.gist.id)
              } else {
                apiService.unstarGist(item.gist.id)
              }
            if (response.isSuccessful || response.code() == HTTP_NO_CONTENT) {
              isStarredDirty = false
            }
          } catch (e: Exception) {
            // If push fails, keep it dirty
          }
        }

        if (item.gist.isDirty) {
          val detectedConflict = detectRemoteConflict(item)
          if (detectedConflict != null) {
            setActiveConflict(detectedConflict)
            conflictCount++
          } else {
            val fileRequests = linkedMapOf<String, GistFileRequest?>()
            item.files.forEach { file ->
              fileRequests[file.filename] = GistFileRequest(content = decryptContent(file.content))
            }
            val currentFilenames = item.files.map { it.filename }.toSet()
            item.gist.syncedFilenames
              .filter { oldName -> oldName.isNotBlank() && !currentFilenames.contains(oldName) }
              .forEach { removedName -> fileRequests[removedName] = null }

            val request =
              GistRequest(
                description = item.gist.description,
                isPublic = item.gist.isPublic,
                files = fileRequests
              )
            val response = apiService.updateGist(item.gist.id, request)
            saveResponseToDb(
              response = response,
              isPinned = item.gist.isPinned,
              isLocalOnly = false,
              isDirty = false,
              isStarred = isStarred,
              isStarredDirty = isStarredDirty,
              overrideTags = item.gist.tags
            )
            successCount++
          }
        } else if (item.gist.isStarredDirty && !isStarredDirty) {
          gistDao.insertGist(item.gist.copy(isStarred = isStarred, isStarredDirty = false))
          successCount++
        } else if (item.gist.isStarredDirty) {
          failCount++
        }
      }
    } catch (e: Exception) {
      failCount++
    }
  }

  if (successCount > 0) {
    configPrefs.clearAllEtags()
  }

  // Fetch latest gists to align state
  try {
    fetchFromRemote()
  } catch (e: Exception) {
    if (successCount == 0 && failCount == 0 && conflictCount == 0) {
      recordSyncEvent(
        status = "ERROR",
        message = e.localizedMessage ?: "Failed to refresh from remote",
        failedCount = 1,
        trigger = trigger
      )
      return Result.failure(e)
    }
  }

  val cachedCount = gistDao.getSyncedGists().size
  return when {
    conflictCount > 0 -> {
      val conflictMsg = "Sync paused: $conflictCount conflict(s) detected on GitHub"
      recordSyncEvent(
        status = "CONFLICT",
        message = conflictMsg,
        syncedCount = successCount,
        failedCount = failCount + conflictCount,
        cachedCount = cachedCount,
        trigger = trigger
      )
      Result.failure(Exception(conflictMsg))
    }
    failCount == 0 -> {
      val msg = "Successfully synchronized $successCount items"
      recordSyncEvent(
        status = "SUCCESS",
        message = msg,
        syncedCount = successCount,
        cachedCount = cachedCount,
        trigger = trigger
      )
      Result.success(msg)
    }
    else -> {
      val errorDetails =
        if (successCount > 0) {
          "Synchronized $successCount items ($failCount failed)"
        } else {
          "Failed to upload $failCount item(s)"
        }
      recordSyncEvent(
        status = if (successCount > 0) "PARTIAL" else "ERROR",
        message = errorDetails,
        syncedCount = successCount,
        failedCount = failCount,
        cachedCount = cachedCount,
        trigger = trigger
      )
      Result.failure(Exception(errorDetails))
    }
  }
}

private fun findMatchingSyncedGist(
  syncedGists: List<GistWithFiles>,
  localDraft: GistWithFiles
): GistWithFiles? {
  return syncedGists.find { synced ->
    val descMatches =
      (synced.gist.description ?: "").trim() == (localDraft.gist.description ?: "").trim()
    val filesMatch =
      if (synced.files.size == localDraft.files.size) {
        val syncedFilesMap = synced.files.associate { it.filename to it.content }
        localDraft.files.all { localFile ->
          syncedFilesMap[localFile.filename] == localFile.content
        }
      } else {
        false
      }
    descMatches && filesMatch
  }
}

private suspend fun GistRepository.detectRemoteConflict(item: GistWithFiles): ConflictGistData? {
  val baselineUpdatedAt = item.gist.lastSyncedUpdatedAt
  if (baselineUpdatedAt.isBlank()) return null

  val remoteLatest =
    try {
      apiService.getGist(item.gist.id)
    } catch (e: Exception) {
      return null
    }
  val remoteUpdatedAt = remoteLatest.updatedAt
  if (remoteUpdatedAt.isNullOrBlank() || remoteUpdatedAt == baselineUpdatedAt) {
    return null
  }
  return ConflictGistData(
    localGist = item,
    remoteGist = remoteLatest,
    reason =
      "Remote Gist was updated on GitHub ($remoteUpdatedAt) since last sync ($baselineUpdatedAt)."
  )
}

suspend fun GistRepository.saveResponseToDb(
  response: GistResponse,
  isPinned: Boolean,
  isLocalOnly: Boolean,
  isDirty: Boolean,
  isStarred: Boolean = false,
  isStarredDirty: Boolean = false,
  overrideTags: List<String>? = null
) {
  val id = response.id ?: return
  val existing = gistDao.getGistById(id)
  val tags = overrideTags ?: existing?.gist?.tags ?: emptyList()

  val entity =
    GistMapper.mapToEntity(
      response = response,
      id = id,
      isPinned = isPinned,
      isLocalOnly = isLocalOnly,
      isDirty = isDirty,
      isStarred = isStarred,
      isStarredDirty = isStarredDirty,
      tags = tags,
      ownerLogin = configPrefs.getOwnerLogin(),
      ownerId = configPrefs.getOwnerId(),
      ownerAvatarUrl = configPrefs.getOwnerAvatarUrl()
    )

  val rawFiles = GistMapper.mapToFiles(response, id) { detectLanguage(it) }
  val encryptedFiles = rawFiles.map { file -> file.copy(content = encryptContent(file.content)) }

  gistDao.upsertGistWithFiles(entity, encryptedFiles)
}

fun parseGistId(input: String?): String? {
  if (input == null) return null
  val trimmed = input.trim()
  if (trimmed.isEmpty()) return null

  val urlPattern =
    Regex("""^(?:https?://)?gist\.github\.com/(?:[a-zA-Z0-9_\-]+/)?([a-fA-F0-9]+)/?$""")
  val urlMatch = urlPattern.find(trimmed)
  if (urlMatch != null) {
    return urlMatch.groupValues[1]
  }

  val hexPattern = Regex("""^[a-fA-F0-9]{15,40}$""")
  if (hexPattern.matches(trimmed)) {
    return trimmed
  }

  return null
}

suspend fun GistRepository.importGistById(queryOrId: String): Result<GistWithFiles> {
  val gistId =
    parseGistId(queryOrId)
      ?: return Result.failure(IllegalArgumentException("Invalid Gist ID or URL: $queryOrId"))

  return try {
    val remoteGist = apiService.getGist(gistId)
    saveResponseToDb(response = remoteGist, isPinned = false, isLocalOnly = false, isDirty = false)
    val localGist = getGist(gistId)
    if (localGist != null) {
      Result.success(localGist)
    } else {
      Result.failure(IllegalStateException("Failed to load imported Gist from database"))
    }
  } catch (e: Exception) {
    Result.failure(e)
  }
}

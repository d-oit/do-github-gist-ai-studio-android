package com.example.data.repository

import com.example.data.local.entity.GistFileEntity
import com.example.data.remote.model.GistFileRequest
import com.example.data.remote.model.GistRequest
import java.util.UUID

suspend fun GistRepository.resolveConflict(
  conflict: ConflictGistData,
  strategy: ConflictResolutionStrategy,
): Result<Unit> {
  return try {
    when (strategy) {
      ConflictResolutionStrategy.KEEP_LOCAL -> {
        // Force-push decrypted local modifications to remote GitHub, including explicit nulls for
        // files removed or renamed locally
        val fileRequests = linkedMapOf<String, GistFileRequest?>()
        conflict.localGist.files.forEach { file ->
          fileRequests[file.filename] = GistFileRequest(content = decryptContent(file.content))
        }
        val currentFilenames = conflict.localGist.files.map { it.filename }.toSet()
        val previouslyKnownFilenames =
          (conflict.localGist.gist.syncedFilenames + conflict.remoteGist.files?.keys.orEmpty())
            .distinct()
        previouslyKnownFilenames
          .filter { oldName -> oldName.isNotBlank() && !currentFilenames.contains(oldName) }
          .forEach { removedName -> fileRequests[removedName] = null }

        val request =
          GistRequest(
            description = conflict.localGist.gist.description,
            isPublic = conflict.localGist.gist.isPublic,
            files = fileRequests,
          )
        val response = apiService.updateGist(conflict.localGist.gist.id, request)
        saveResponseToDb(
          response = response,
          isPinned = conflict.localGist.gist.isPinned,
          isLocalOnly = false,
          isDirty = false,
          isStarred = conflict.localGist.gist.isStarred,
          isStarredDirty = false,
          overrideTags = conflict.localGist.gist.tags,
        )
        invalidateListEtags(gistId = conflict.localGist.gist.id)
        setActiveConflict(null)
        recordSyncEvent(
          status = "SUCCESS",
          message = "Conflict resolved: kept local version",
          syncedCount = 1,
          trigger = "CONFLICT_RESOLUTION",
        )
        Result.success(Unit)
      }
      ConflictResolutionStrategy.ACCEPT_REMOTE -> {
        // Overwrite local modifications with remote GitHub version
        saveResponseToDb(
          response = conflict.remoteGist,
          isPinned = conflict.localGist.gist.isPinned,
          isLocalOnly = false,
          isDirty = false,
          isStarred = conflict.localGist.gist.isStarred,
          isStarredDirty = false,
          overrideTags = conflict.localGist.gist.tags,
        )
        setActiveConflict(null)
        recordSyncEvent(
          status = "SUCCESS",
          message = "Conflict resolved: accepted remote version",
          syncedCount = 1,
          trigger = "CONFLICT_RESOLUTION",
        )
        Result.success(Unit)
      }
      ConflictResolutionStrategy.SAVE_AS_COPY -> {
        // 1. Create a separate local-only draft with local edits to guarantee no loss of work
        val copyDraftId = "draft_" + UUID.randomUUID().toString()
        val copyDescription = "[Local Copy] " + (conflict.localGist.gist.description ?: "")
        val copyGistEntity =
          conflict.localGist.gist.copy(
            id = copyDraftId,
            description = copyDescription,
            isLocalOnly = true,
            isDirty = false,
            lastSyncedUpdatedAt = "",
          )
        val copyFiles =
          conflict.localGist.files.map { file ->
            val plain = decryptContent(file.content)
            GistFileEntity(
              fileId = UUID.randomUUID().toString(),
              gistId = copyDraftId,
              filename = file.filename,
              type = file.type,
              language = file.language,
              rawUrl = "",
              size = plain.length.toLong(),
              content = encryptContent(plain),
            )
          }
        gistDao.upsertGistWithFiles(copyGistEntity, copyFiles)

        // 2. Overwrite the original Gist entity with the remote version
        saveResponseToDb(
          response = conflict.remoteGist,
          isPinned = conflict.localGist.gist.isPinned,
          isLocalOnly = false,
          isDirty = false,
          isStarred = conflict.localGist.gist.isStarred,
          isStarredDirty = false,
          overrideTags = conflict.localGist.gist.tags,
        )
        setActiveConflict(null)
        recordSyncEvent(
          status = "SUCCESS",
          message = "Conflict resolved: saved local copy and accepted remote",
          syncedCount = 1,
          trigger = "CONFLICT_RESOLUTION",
        )
        Result.success(Unit)
      }
    }
  } catch (e: Exception) {
    Result.failure(e)
  }
}

package com.example.data.repository

import com.example.data.local.entity.GistWithFiles

private const val HTTP_NOT_MODIFIED = 304

/**
 * Extension functions for [GistRepository] supporting conditional ETag-cached synchronization and
 * querying of user-starred GitHub Gists.
 */
suspend fun GistRepository.fetchStarredGists(): Result<Unit> {
  val token = configPrefs.getGithubToken().trim()
  if (token.isEmpty()) {
    return Result.failure(Exception("GitHub token is not configured"))
  }
  return try {
    val savedEtag = getStarredListEtag()
    val listResponse = apiService.getStarredGistsWithResponse(ifNoneMatch = savedEtag)
    if (listResponse.code() == HTTP_NOT_MODIFIED) {
      return Result.success(Unit)
    }
    if (!listResponse.isSuccessful) {
      return Result.failure(
        Exception("GitHub API error: HTTP ${listResponse.code()} ${listResponse.message()}")
      )
    }
    val newListEtag = listResponse.headers()["ETag"] ?: listResponse.headers()["etag"]
    if (!newListEtag.isNullOrBlank()) {
      saveStarredListEtag(newListEtag)
    }

    val responses = listResponse.body().orEmpty()
    val localUnsynced = gistDao.getUnsynchronizedGists()
    val unsyncedIds = localUnsynced.map { it.gist.id }.toSet()

    for (response in responses) {
      val id = response.id ?: continue
      if (unsyncedIds.contains(id)) continue

      val previousLocal = gistDao.getGistById(id)
      val savedDetailEtag =
        if (previousLocal != null && previousLocal.files.isNotEmpty()) {
          getGistDetailEtag(id)
        } else {
          null
        }
      val detailResponse =
        try {
          apiService.getGistWithResponse(id = id, ifNoneMatch = savedDetailEtag)
        } catch (e: Exception) {
          null
        }

      val isPinned = previousLocal?.gist?.isPinned ?: false
      val isStarredDirty = previousLocal?.gist?.isStarredDirty ?: false
      val isStarred = if (isStarredDirty) previousLocal?.gist?.isStarred ?: true else true

      if (
        detailResponse != null &&
          detailResponse.code() == HTTP_NOT_MODIFIED &&
          previousLocal != null
      ) {
        if (previousLocal.gist.isStarred != isStarred) {
          gistDao.insertGist(previousLocal.gist.copy(isStarred = isStarred))
        }
        continue
      }

      val fullGist =
        if (detailResponse != null && detailResponse.isSuccessful) {
          val detailEtag = detailResponse.headers()["ETag"] ?: detailResponse.headers()["etag"]
          if (!detailEtag.isNullOrBlank()) {
            saveGistDetailEtag(id, detailEtag)
          }
          detailResponse.body() ?: response
        } else {
          response
        }

      saveResponseToDb(
        response = fullGist,
        isPinned = isPinned,
        isLocalOnly = false,
        isDirty = false,
        isStarred = isStarred,
        isStarredDirty = isStarredDirty
      )
    }
    Result.success(Unit)
  } catch (e: Exception) {
    Result.failure(e)
  }
}

suspend fun GistRepository.getStarredGistsDirect(): List<GistWithFiles> =
  gistDao.getStarredGists().mapNotNull { decryptGist(it) }

private fun GistRepository.decryptGist(gistWithFiles: GistWithFiles?): GistWithFiles? {
  if (gistWithFiles == null) return null
  val decryptedFiles =
    gistWithFiles.files.map { file -> file.copy(content = decryptContent(file.content)) }
  return gistWithFiles.copy(files = decryptedFiles)
}

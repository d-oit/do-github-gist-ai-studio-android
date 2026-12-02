package com.example.data.repository

suspend fun GistRepository.batchDeleteGists(ids: List<String>): Result<Int> {
  var count = 0
  ids.forEach { id ->
    val res = deleteGist(id)
    if (res.isSuccess) {
      count++
    }
  }
  return Result.success(count)
}

suspend fun GistRepository.batchTogglePin(ids: List<String>, pin: Boolean) {
  ids.forEach { id ->
    val item = getGist(id) ?: return@forEach
    if (item.gist.isPinned != pin) {
      togglePin(id)
    }
  }
}

suspend fun GistRepository.batchToggleStar(ids: List<String>, star: Boolean) {
  ids.forEach { id ->
    val item = getGist(id) ?: return@forEach
    if (item.gist.isStarred != star) {
      toggleStar(id)
    }
  }
}

suspend fun GistRepository.batchAddTag(ids: List<String>, tag: String) {
  val cleanTag = tag.trim().lowercase()
  if (cleanTag.isBlank()) return
  ids.forEach { id ->
    val item = getGist(id) ?: return@forEach
    if (!item.gist.tags.contains(cleanTag)) {
      val updatedTags = item.gist.tags + cleanTag
      updateGistLocal(
        id = id,
        description = item.gist.description ?: "",
        files = item.files.map { it.filename to it.content },
        isPublic = item.gist.isPublic,
        isPinned = item.gist.isPinned,
        tags = updatedTags,
      )
    }
  }
}

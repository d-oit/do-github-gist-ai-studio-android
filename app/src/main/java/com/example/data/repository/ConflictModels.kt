package com.example.data.repository

import com.example.data.local.entity.GistWithFiles
import com.example.data.remote.model.GistResponse

enum class ConflictResolutionStrategy {
  KEEP_LOCAL,
  ACCEPT_REMOTE,
  SAVE_AS_COPY,
}

data class ConflictGistData(
  val localGist: GistWithFiles,
  val remoteGist: GistResponse,
  val reason: String,
)

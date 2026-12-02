package com.example.data.local.entity

import androidx.room.Entity
import androidx.room.Fts4
import androidx.room.FtsOptions

/**
 * SQLite FTS4 virtual table indexing local Gists for fast offline full-text search across
 * descriptions, filenames, detected languages, tags, and decrypted file contents.
 */
@Fts4(tokenizer = FtsOptions.TOKENIZER_UNICODE61)
@Entity(tableName = "gists_fts")
data class GistSearchFtsEntity(
  val gistId: String,
  val description: String,
  val filenames: String,
  val languages: String,
  val tags: String,
  val content: String,
)

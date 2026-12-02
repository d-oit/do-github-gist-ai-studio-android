package com.example.data.repository

import com.example.data.local.entity.GistWithFiles
import com.example.data.local.search.GistFullTextSearchEngine
import com.example.data.local.search.SearchScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

/**
 * Rebuilds the SQLite FTS4 row for a single Gist using decrypted file content, or removes it from
 * `gists_fts` if the Gist was deleted or no longer exists.
 */
suspend fun GistRepository.reindexGistFts(id: String) {
  val decrypted = getGist(id)
  if (decrypted == null || decrypted.gist.isDeleted) {
    gistDao.deleteFtsByGistId(id)
  } else {
    val ftsEntry = GistFullTextSearchEngine.buildFtsEntity(decrypted.gist, decrypted.files)
    gistDao.upsertFtsEntry(ftsEntry)
  }
}

/**
 * Rebuilds the entire Room SQLite FTS4 virtual table (`gists_fts`) from all non-deleted local Gists
 * with decrypted content. Safe to invoke after schema migrations (e.g., v8 -> v9) or manual index
 * repair.
 */
suspend fun GistRepository.rebuildFullTextSearchIndex(): Int {
  val activeGists = allGists.first()
  gistDao.clearAllFts()
  activeGists.forEach { item ->
    val ftsEntry = GistFullTextSearchEngine.buildFtsEntity(item.gist, item.files)
    gistDao.insertFtsEntry(ftsEntry)
  }
  return activeGists.size
}

/**
 * Lazily populates `gists_fts` on first run after upgrading from a pre-FTS Room schema when local
 * Gists exist but the FTS4 virtual table is empty.
 */
suspend fun GistRepository.ensureFullTextIndexReady() {
  if (gistDao.countFtsEntries() == 0) {
    val activeGists = allGists.first()
    if (activeGists.isNotEmpty()) {
      activeGists.forEach { item ->
        val ftsEntry = GistFullTextSearchEngine.buildFtsEntity(item.gist, item.files)
        gistDao.insertFtsEntry(ftsEntry)
      }
    }
  }
}

/**
 * Executes an offline-first full-text search backed by Room SQLite FTS4 (`gists_fts MATCH`) with
 * seamless decrypted fallback for symbol-only queries, mid-word substrings, and unindexed rows,
 * returning relevance-ranked results.
 */
fun GistRepository.searchLocalGistsFullText(
  query: String,
  scope: SearchScope = SearchScope.ALL,
): Flow<List<GistWithFiles>> {
  val trimmed = query.trim()
  if (trimmed.isEmpty()) return allGists

  val ftsMatchQuery = GistFullTextSearchEngine.buildFtsMatchQuery(trimmed, scope)
  if (ftsMatchQuery == null) {
    return allGists.map { list ->
      val matched = list.filter { GistFullTextSearchEngine.matchesGist(it, trimmed, scope) }
      GistFullTextSearchEngine.rankSearchResults(matched, trimmed, scope)
    }
  }

  val ftsFlow: Flow<List<GistWithFiles>> =
    gistDao
      .searchLocalGistsFts(ftsMatchQuery)
      .map { list -> decryptGistWithFilesList(list) }
      .catch { emit(emptyList()) }

  return combine(ftsFlow, allGists) { ftsMatches, allDecrypted ->
    val mergedById = LinkedHashMap<String, GistWithFiles>()
    // Primary FTS4 matches verified against decrypted content & scope rules
    ftsMatches
      .filter { GistFullTextSearchEngine.matchesGist(it, trimmed, scope) }
      .forEach { mergedById[it.gist.id] = it }

    // Catch mid-word substrings, punctuation/symbol tokens, or pre-migration unindexed rows
    allDecrypted.forEach { item ->
      if (
        !mergedById.containsKey(item.gist.id) &&
          GistFullTextSearchEngine.matchesGist(item, trimmed, scope)
      ) {
        mergedById[item.gist.id] = item
      }
    }
    GistFullTextSearchEngine.rankSearchResults(mergedById.values.toList(), trimmed, scope)
  }
}

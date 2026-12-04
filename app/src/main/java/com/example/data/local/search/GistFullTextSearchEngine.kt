package com.example.data.local.search

import com.example.data.local.entity.GistEntity
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistSearchFtsEntity
import com.example.data.local.entity.GistWithFiles

/** Scope filters for narrowing offline full-text search to specific indexed Gist fields. */
enum class SearchScope(val label: String, val ftsColumn: String?) {
  ALL("All", null),
  CONTENT("Code", "content"),
  FILENAME("Files", "filenames"),
  DESCRIPTION("Description", "description"),
  TAGS("Tags", "tags"),
}

/** Represents a parsed query token, optional exact phrase, and optional field prefix filter. */
data class ParsedSearchToken(
  val text: String,
  val isPhrase: Boolean = false,
  val scopeOverride: SearchScope? = null,
)

/** Extracted context preview showing where a full-text search query matched inside a Gist. */
data class SearchMatchSnippet(
  val fieldLabel: String,
  val filename: String? = null,
  val lineNumber: Int? = null,
  val snippetText: String,
  val matchedTerms: List<String>,
  val relevanceScore: Int,
)

/**
 * Pure Kotlin offline full-text search engine backing Room SQLite FTS4 indexing, safe FTS4 `MATCH`
 * query construction, camelCase/snake_case identifier expansion, multi-term matching, relevance
 * ranking, and highlighted context snippet extraction.
 */
object GistFullTextSearchEngine {
  private const val SNIPPET_MAX_LENGTH = 120
  private const val SNIPPET_CONTEXT_BEFORE = 28
  private const val SCORE_EXACT_FILENAME = 120
  private const val SCORE_FILENAME_CONTAINS = 85
  private const val SCORE_DESCRIPTION = 70
  private const val SCORE_TAG = 60
  private const val SCORE_LANGUAGE = 45
  private const val SCORE_CONTENT = 40
  private const val SCORE_PHRASE_BONUS = 25

  private val CAMEL_SPLIT_REGEX = Regex("""(?<=[a-z0-9])(?=[A-Z])|(?<=[A-Z])(?=[A-Z][a-z])""")
  private val IDENTIFIER_SEPARATOR_REGEX = Regex("""[_\-./\\:]+""")
  private val NON_FTS_TOKEN_CHARS = Regex("""[^\p{L}\p{N}_]+""")
  private val TOKEN_PATTERN = Regex("""(?:(\w+):)?(?:"([^"]+)"|(\S+))""")

  /**
   * Builds a [GistSearchFtsEntity] row with camelCase & snake_case identifier expansion so SQLite
   * FTS4 prefix matching finds identifiers like `AppDatabase` when searching `"Database"` or
   * `script_quantum.py` when searching `"quantum"`.
   */
  fun buildFtsEntity(gist: GistEntity, decryptedFiles: List<GistFileEntity>): GistSearchFtsEntity {
    val rawDesc = gist.description.orEmpty()
    val rawFilenames = decryptedFiles.joinToString(" ") { it.filename }
    val rawLanguages = decryptedFiles.mapNotNull { it.language }.distinct().joinToString(" ")
    val rawTags = gist.tags.joinToString(" ")
    val rawContent = decryptedFiles.joinToString("\n") { it.content }

    return GistSearchFtsEntity(
      gistId = gist.id,
      description = expandIdentifiersForFts(rawDesc),
      filenames = expandIdentifiersForFts(rawFilenames),
      languages = expandIdentifiersForFts(rawLanguages),
      tags = expandIdentifiersForFts(rawTags),
      content = expandIdentifiersForFts(rawContent),
    )
  }

  /**
   * Expands camelCase and delimited tokens while preserving the original string for exact phrase
   * queries in SQLite FTS4.
   */
  fun expandIdentifiersForFts(text: String): String {
    if (text.isBlank()) return ""
    val expanded =
      text.replace(CAMEL_SPLIT_REGEX, " ").replace(IDENTIFIER_SEPARATOR_REGEX, " ").trim()
    return if (expanded.equals(text.trim(), ignoreCase = true)) {
      text.trim()
    } else {
      "${text.trim()} $expanded"
    }
  }

  /** Parses user search input into structured terms, quoted phrases, and optional field filters. */
  fun parseQuery(rawQuery: String): List<ParsedSearchToken> {
    val trimmed = rawQuery.trim()
    if (trimmed.isEmpty()) return emptyList()

    val tokens = mutableListOf<ParsedSearchToken>()
    for (match in TOKEN_PATTERN.findAll(trimmed)) {
      val prefix = match.groupValues[1].lowercase().ifBlank { null }
      val quoted = match.groupValues[2]
      val bare = match.groupValues[3]
      val scopeOverride =
        when (prefix) {
          "tag",
          "tags" -> SearchScope.TAGS
          "file",
          "filename",
          "files" -> SearchScope.FILENAME
          "desc",
          "description",
          "title" -> SearchScope.DESCRIPTION
          "code",
          "content",
          "body" -> SearchScope.CONTENT
          else -> null
        }

      val isPhrase = quoted.isNotEmpty()
      val tokenText =
        if (isPhrase) {
          quoted.trim()
        } else if (prefix != null && scopeOverride == null) {
          // Unknown prefix like "http://..." or "foo:bar" — treat full token as literal
          "$prefix:$bare".trim()
        } else {
          bare.trim()
        }

      if (tokenText.isNotEmpty()) {
        tokens.add(
          ParsedSearchToken(text = tokenText, isPhrase = isPhrase, scopeOverride = scopeOverride),
        )
      }
    }
    return tokens
  }

  /**
   * Constructs a sanitized SQLite FTS4 `MATCH` expression supporting multi-word AND, prefix
   * matching (`token*`), quoted exact phrases, and column-scoped search. Returns `null` if the
   * query contains no indexable alphanumeric FTS tokens (e.g. symbol-only queries like `"->"`).
   */
  fun buildFtsMatchQuery(rawQuery: String, scope: SearchScope = SearchScope.ALL): String? {
    val parsed = parseQuery(rawQuery)
    if (parsed.isEmpty()) return null

    val clauses = mutableListOf<String>()
    for (token in parsed) {
      val effectiveColumn = (token.scopeOverride ?: scope).ftsColumn
      val cleanWords =
        token.text
          .replace(CAMEL_SPLIT_REGEX, " ")
          .split(NON_FTS_TOKEN_CHARS)
          .map { it.trim().lowercase() }
          .filter { it.isNotEmpty() }

      if (cleanWords.isEmpty()) continue

      if (token.isPhrase && cleanWords.size > 1) {
        val phraseBody = cleanWords.joinToString(" ")
        val clause =
          if (effectiveColumn != null) {
            "$effectiveColumn:\"$phraseBody\""
          } else {
            "\"$phraseBody\""
          }
        clauses.add(clause)
      } else {
        cleanWords.forEach { word ->
          val clause =
            if (effectiveColumn != null) {
              "$effectiveColumn:$word*"
            } else {
              "$word*"
            }
          clauses.add(clause)
        }
      }
    }
    return clauses.takeIf { it.isNotEmpty() }?.joinToString(" ")
  }

  /**
   * Returns true if [item] satisfies every parsed term/phrase in [rawQuery] under [scope]. Keeps
   * Room FTS results and Compose UI state 100% consistent and supports symbol/mid-word fallback.
   */
  fun matchesGist(
    item: GistWithFiles,
    rawQuery: String,
    scope: SearchScope = SearchScope.ALL,
  ): Boolean {
    val parsed = parseQuery(rawQuery)
    if (parsed.isEmpty()) return true
    return parsed.all { token -> matchesSingleToken(item, token, scope) }
  }

  private fun matchesSingleToken(
    item: GistWithFiles,
    token: ParsedSearchToken,
    defaultScope: SearchScope,
  ): Boolean {
    val activeScope = token.scopeOverride ?: defaultScope
    val needle = token.text
    val desc = item.gist.description.orEmpty()
    val tags = item.gist.tags
    val files = item.files

    return when (activeScope) {
      SearchScope.DESCRIPTION -> desc.contains(needle, ignoreCase = true)
      SearchScope.FILENAME -> files.any { it.filename.contains(needle, ignoreCase = true) }
      SearchScope.TAGS -> tags.any { it.contains(needle, ignoreCase = true) }
      SearchScope.CONTENT -> files.any { it.content.contains(needle, ignoreCase = true) }
      SearchScope.ALL -> {
        desc.contains(needle, ignoreCase = true) ||
          tags.any { it.contains(needle, ignoreCase = true) } ||
          files.any { file ->
            file.filename.contains(needle, ignoreCase = true) ||
              file.content.contains(needle, ignoreCase = true) ||
              (file.language?.contains(needle, ignoreCase = true) == true)
          }
      }
    }
  }

  /** Computes relevance score and extracts a trimmed match context snippet for UI highlighting. */
  fun extractMatchSnippet(
    item: GistWithFiles,
    rawQuery: String,
    scope: SearchScope = SearchScope.ALL,
  ): SearchMatchSnippet? {
    val parsed = parseQuery(rawQuery)
    if (parsed.isEmpty()) return null
    val terms = parsed.map { it.text }.distinct()
    val score = computeRelevanceScore(item, parsed, scope)
    if (score <= 0) return null

    // Prioritize showing a code-line snippet when any term matches file content
    if (scope == SearchScope.ALL || scope == SearchScope.CONTENT) {
      val contentMatch = findBestContentLineMatch(item.files, terms)
      if (contentMatch != null) {
        return SearchMatchSnippet(
          fieldLabel = "Code",
          filename = contentMatch.first,
          lineNumber = contentMatch.second,
          snippetText = contentMatch.third,
          matchedTerms = terms,
          relevanceScore = score,
        )
      }
    }

    if (scope == SearchScope.ALL || scope == SearchScope.FILENAME) {
      val matchedFile =
        item.files.firstOrNull { file ->
          terms.any { term -> file.filename.contains(term, ignoreCase = true) }
        }
      if (matchedFile != null) {
        return SearchMatchSnippet(
          fieldLabel = "Filename",
          filename = matchedFile.filename,
          lineNumber = null,
          snippetText = matchedFile.filename,
          matchedTerms = terms,
          relevanceScore = score,
        )
      }
    }

    if (scope == SearchScope.ALL || scope == SearchScope.TAGS) {
      val matchedTags =
        item.gist.tags.filter { tag -> terms.any { term -> tag.contains(term, ignoreCase = true) } }
      if (matchedTags.isNotEmpty()) {
        return SearchMatchSnippet(
          fieldLabel = "Tags",
          filename = null,
          lineNumber = null,
          snippetText = matchedTags.joinToString(" ") { "#$it" },
          matchedTerms = terms,
          relevanceScore = score,
        )
      }
    }

    val desc = item.gist.description.orEmpty()
    if ((scope == SearchScope.ALL || scope == SearchScope.DESCRIPTION) && desc.isNotBlank()) {
      val firstIdx =
        terms
          .mapNotNull { term -> desc.indexOf(term, ignoreCase = true).takeIf { it >= 0 } }
          .minOrNull()
      if (firstIdx != null) {
        return SearchMatchSnippet(
          fieldLabel = "Description",
          filename = null,
          lineNumber = null,
          snippetText = buildWindowedSnippet(desc, firstIdx),
          matchedTerms = terms,
          relevanceScore = score,
        )
      }
    }

    return null
  }

  /**
   * Ranks search results by relevance score descending, then pinned, then most recently updated.
   */
  fun rankSearchResults(
    items: List<GistWithFiles>,
    rawQuery: String,
    scope: SearchScope = SearchScope.ALL,
  ): List<GistWithFiles> {
    val parsed = parseQuery(rawQuery)
    if (parsed.isEmpty()) return items
    return items.sortedWith(
      compareByDescending<GistWithFiles> { computeRelevanceScore(it, parsed, scope) }
        .thenByDescending { it.gist.isPinned }
        .thenByDescending { it.gist.updatedAt.ifBlank { it.gist.createdAt } },
    )
  }

  private fun computeRelevanceScore(
    item: GistWithFiles,
    tokens: List<ParsedSearchToken>,
    defaultScope: SearchScope,
  ): Int {
    var totalScore = 0
    val desc = item.gist.description.orEmpty()

    for (token in tokens) {
      val activeScope = token.scopeOverride ?: defaultScope
      val needle = token.text
      var tokenScore = 0

      if (activeScope == SearchScope.ALL || activeScope == SearchScope.FILENAME) {
        val exactFile = item.files.any { it.filename.equals(needle, ignoreCase = true) }
        val partialFile = item.files.any { it.filename.contains(needle, ignoreCase = true) }
        if (exactFile) tokenScore = maxOf(tokenScore, SCORE_EXACT_FILENAME)
        else if (partialFile) tokenScore = maxOf(tokenScore, SCORE_FILENAME_CONTAINS)
      }
      if (activeScope == SearchScope.ALL || activeScope == SearchScope.DESCRIPTION) {
        if (desc.contains(needle, ignoreCase = true)) {
          tokenScore = maxOf(tokenScore, SCORE_DESCRIPTION)
        }
      }
      if (activeScope == SearchScope.ALL || activeScope == SearchScope.TAGS) {
        if (item.gist.tags.any { it.contains(needle, ignoreCase = true) }) {
          tokenScore = maxOf(tokenScore, SCORE_TAG)
        }
      }
      if (activeScope == SearchScope.ALL) {
        if (item.files.any { it.language?.contains(needle, ignoreCase = true) == true }) {
          tokenScore = maxOf(tokenScore, SCORE_LANGUAGE)
        }
      }
      if (activeScope == SearchScope.ALL || activeScope == SearchScope.CONTENT) {
        if (item.files.any { it.content.contains(needle, ignoreCase = true) }) {
          tokenScore = maxOf(tokenScore, SCORE_CONTENT)
        }
      }

      if (tokenScore == 0) return 0
      totalScore += tokenScore + if (token.isPhrase) SCORE_PHRASE_BONUS else 0
    }
    return totalScore
  }

  private fun findBestContentLineMatch(
    files: List<GistFileEntity>,
    terms: List<String>,
  ): Triple<String, Int, String>? {
    var bestMatch: Triple<String, Int, String>? = null
    var bestTermHits = 0

    for (file in files) {
      val lines = file.content.lines()
      lines.forEachIndexed { index, rawLine ->
        val trimmedLine = rawLine.trim()
        if (trimmedLine.isEmpty()) return@forEachIndexed
        val hits = terms.count { term -> trimmedLine.contains(term, ignoreCase = true) }
        if (hits > bestTermHits) {
          val matchPos =
            terms
              .mapNotNull { term ->
                trimmedLine.indexOf(term, ignoreCase = true).takeIf { it >= 0 }
              }
              .minOrNull() ?: 0
          bestTermHits = hits
          bestMatch = Triple(file.filename, index + 1, buildWindowedSnippet(trimmedLine, matchPos))
        }
      }
    }
    return bestMatch
  }

  private fun buildWindowedSnippet(source: String, matchIndex: Int): String {
    val clean = source.replace('\n', ' ').trim()
    if (clean.length <= SNIPPET_MAX_LENGTH) return clean
    val start = (matchIndex - SNIPPET_CONTEXT_BEFORE).coerceAtLeast(0)
    val end = (start + SNIPPET_MAX_LENGTH).coerceAtMost(clean.length)
    val prefix = if (start > 0) "…" else ""
    val suffix = if (end < clean.length) "…" else ""
    return prefix + clean.substring(start, end).trim() + suffix
  }
}

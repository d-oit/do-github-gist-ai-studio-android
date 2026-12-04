package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.OfflineBolt
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.search.GistFullTextSearchEngine
import com.example.data.local.search.SearchMatchSnippet
import com.example.data.local.search.SearchScope
import com.example.ui.theme.JetBrainsMonoFontFamily

/** Highlights all case-insensitive occurrences of parsed full-text search terms inside [text]. */
fun highlightSearchText(
  text: String,
  query: String,
  highlightBg: Color,
  highlightFg: Color,
): AnnotatedString {
  if (query.isBlank() || text.isEmpty()) return AnnotatedString(text)
  val terms =
    GistFullTextSearchEngine.parseQuery(query)
      .map { it.text }
      .filter { it.isNotBlank() }
      .distinct()
      .sortedByDescending { it.length }
  if (terms.isEmpty()) return AnnotatedString(text)

  return buildAnnotatedString {
    append(text)
    val style =
      SpanStyle(background = highlightBg, color = highlightFg, fontWeight = FontWeight.Bold)
    for (term in terms) {
      var startIndex = text.indexOf(term, startIndex = 0, ignoreCase = true)
      while (startIndex >= 0) {
        val endIndex = (startIndex + term.length).coerceAtMost(text.length)
        addStyle(style = style, start = startIndex, end = endIndex)
        startIndex = text.indexOf(term, startIndex = endIndex, ignoreCase = true)
      }
    }
  }
}

/**
 * Renders an inline offline full-text match snippet showing the matched field/filename, line
 * number, and highlighted text context directly on a Gist card.
 */
@Composable
fun SearchMatchSnippetBox(
  snippet: SearchMatchSnippet,
  gistId: String,
  searchQuery: String,
  modifier: Modifier = Modifier,
) {
  val highlightBg = MaterialTheme.colorScheme.tertiaryContainer
  val highlightFg = MaterialTheme.colorScheme.onTertiaryContainer
  val highlightedSnippet =
    remember(snippet.snippetText, searchQuery, highlightBg, highlightFg) {
      highlightSearchText(snippet.snippetText, searchQuery, highlightBg, highlightFg)
    }

  val headerText =
    if (snippet.filename != null && snippet.lineNumber != null) {
      stringResource(R.string.search_match_in_file_line, snippet.filename, snippet.lineNumber)
    } else if (snippet.filename != null) {
      stringResource(R.string.search_match_in_field, snippet.filename)
    } else {
      stringResource(R.string.search_match_in_field, snippet.fieldLabel)
    }

  val isCodeSnippet = snippet.lineNumber != null

  Column(
    modifier =
      modifier
        .fillMaxWidth()
        .clip(RoundedCornerShape(10.dp))
        .background(MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.35f))
        .border(
          width = 1.dp,
          color = MaterialTheme.colorScheme.primary.copy(alpha = 0.28f),
          shape = RoundedCornerShape(10.dp),
        )
        .padding(horizontal = 10.dp, vertical = 7.dp)
        .testTag("search_match_snippet_$gistId"),
  ) {
    Row(verticalAlignment = Alignment.CenterVertically) {
      Icon(
        imageVector = if (isCodeSnippet) Icons.Default.Code else Icons.Default.Search,
        contentDescription = headerText,
        tint = MaterialTheme.colorScheme.primary,
        modifier = Modifier.size(13.dp),
      )
      Spacer(modifier = Modifier.width(5.dp))
      Text(
        text = headerText,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.primary,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
    Spacer(modifier = Modifier.height(3.dp))
    Text(
      text = highlightedSnippet,
      fontSize = 12.sp,
      fontFamily = if (isCodeSnippet) JetBrainsMonoFontFamily else null,
      color = MaterialTheme.colorScheme.onSurface,
      maxLines = 2,
      overflow = TextOverflow.Ellipsis,
      lineHeight = 16.sp,
    )
  }
}

/**
 * Horizontal scope-selector bar shown during active search to narrow Room FTS4 full-text queries to
 * specific fields (`All`, `Code`, `Files`, `Description`, `Tags`) and display offline match count.
 */
@Composable
fun SearchScopeBar(
  selectedScope: SearchScope,
  onScopeSelected: (SearchScope) -> Unit,
  matchCount: Int,
  modifier: Modifier = Modifier,
) {
  LazyRow(
    modifier = modifier.fillMaxWidth().padding(vertical = 2.dp).testTag("search_scope_bar"),
    horizontalArrangement = Arrangement.spacedBy(6.dp),
    verticalAlignment = Alignment.CenterVertically,
  ) {
    item(key = "offline_fts_badge") {
      Box(
        modifier =
          Modifier.background(
              MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.75f),
              RoundedCornerShape(10.dp),
            )
            .padding(horizontal = 8.dp, vertical = 5.dp)
            .testTag("offline_fts_match_count"),
      ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
          Icon(
            imageVector = Icons.Default.OfflineBolt,
            contentDescription = stringResource(R.string.search_fts_offline_count, matchCount),
            tint = MaterialTheme.colorScheme.onTertiaryContainer,
            modifier = Modifier.size(13.dp),
          )
          Spacer(modifier = Modifier.width(4.dp))
          Text(
            text = stringResource(R.string.search_fts_offline_count, matchCount),
            fontSize = 11.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onTertiaryContainer,
          )
        }
      }
    }

    items(SearchScope.entries, key = { it.name }) { scope ->
      val labelRes =
        when (scope) {
          SearchScope.ALL -> R.string.search_scope_all
          SearchScope.CONTENT -> R.string.search_scope_content
          SearchScope.FILENAME -> R.string.search_scope_filename
          SearchScope.DESCRIPTION -> R.string.search_scope_description
          SearchScope.TAGS -> R.string.search_scope_tags
        }
      FilterChip(
        selected = selectedScope == scope,
        onClick = { onScopeSelected(scope) },
        label = {
          Text(text = stringResource(labelRes), fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        },
        shape = RoundedCornerShape(10.dp),
        modifier = Modifier.testTag("search_scope_chip_${scope.name.lowercase()}"),
      )
    }
  }
}

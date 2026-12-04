package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Public
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.entity.GistWithFiles
import com.example.data.local.search.GistFullTextSearchEngine
import com.example.data.local.search.SearchScope
import com.example.ui.theme.JetBrainsMonoFontFamily
import com.example.ui.theme.StarAmber
import com.example.ui.theme.WarningAmber
import com.example.ui.theme.WarningAmberContainer
import com.example.ui.theme.getLanguageColor

@Composable
fun borderButtonStroke() =
  androidx.compose.foundation.BorderStroke(
    1.dp,
    MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
  )

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GistCard(
  item: GistWithFiles,
  onTogglePin: () -> Unit,
  onToggleStar: () -> Unit,
  onEdit: () -> Unit,
  onDelete: () -> Unit,
  onPreview: () -> Unit,
  hasSyncError: Boolean = false,
  onSyncIndicatorClick: (() -> Unit)? = null,
  onQuickPreview: (() -> Unit)? = null,
  searchQuery: String = "",
  searchScope: SearchScope = SearchScope.ALL,
) {
  var isExpanded by remember { mutableStateOf(false) }
  val clipboardManager = LocalClipboardManager.current
  val firstFile = item.files.firstOrNull()
  val filename = firstFile?.filename ?: "untitled.kt"
  val langColor = getLanguageColor(filename)
  val highlightBg = MaterialTheme.colorScheme.tertiaryContainer
  val highlightFg = MaterialTheme.colorScheme.onTertiaryContainer
  val highlightedFilename =
    remember(filename, searchQuery, highlightBg, highlightFg) {
      highlightSearchText(filename, searchQuery, highlightBg, highlightFg)
    }
  val descriptionText = item.gist.description ?: "No description provided"
  val highlightedDescription =
    remember(descriptionText, searchQuery, highlightBg, highlightFg) {
      highlightSearchText(descriptionText, searchQuery, highlightBg, highlightFg)
    }
  val matchSnippet =
    remember(item, searchQuery, searchScope) {
      if (searchQuery.isBlank()) null
      else GistFullTextSearchEngine.extractMatchSnippet(item, searchQuery, searchScope)
    }

  Card(
    onClick = onPreview,
    modifier = Modifier.fillMaxWidth().testTag("gist_card_${item.gist.id}"),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    border = borderButtonStroke(),
    shape = RoundedCornerShape(16.dp),
    elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
  ) {
    Column(modifier = Modifier.fillMaxWidth().padding(16.dp)) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.Top,
      ) {
        Column(modifier = Modifier.weight(1f)) {
          Row(verticalAlignment = Alignment.CenterVertically) {
            // Language Dot
            Box(modifier = Modifier.size(10.dp).clip(CircleShape).background(langColor))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
              text = highlightedFilename,
              fontSize = 15.sp,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.onSurface,
              maxLines = 1,
              overflow = TextOverflow.Ellipsis,
            )
            Spacer(modifier = Modifier.width(8.dp))
            Icon(
              imageVector = if (item.gist.isPublic) Icons.Default.Public else Icons.Default.Lock,
              contentDescription = "Visibility",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(14.dp),
            )
          }
          Spacer(modifier = Modifier.height(4.dp))
          Text(
            text = highlightedDescription,
            fontSize = 13.sp,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
          )
          if (item.gist.tags.isNotEmpty()) {
            Spacer(modifier = Modifier.height(8.dp))
            Row(
              horizontalArrangement = Arrangement.spacedBy(4.dp),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              item.gist.tags.forEach { tag ->
                Box(
                  modifier =
                    Modifier.background(
                        MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f),
                        RoundedCornerShape(6.dp),
                      )
                      .padding(horizontal = 7.dp, vertical = 2.dp)
                      .testTag("gist_card_tag_$tag"),
                ) {
                  Text(
                    text = "#$tag",
                    fontSize = 10.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                  )
                }
              }
            }
          }
        }

        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(2.dp),
        ) {
          val starScale by
            animateFloatAsState(
              targetValue = if (item.gist.isStarred) 1.12f else 1f,
              animationSpec =
                spring(
                  dampingRatio = Spring.DampingRatioMediumBouncy,
                  stiffness = Spring.StiffnessMedium,
                ),
              label = "gist_card_star_scale",
            )
          IconButton(
            onClick = onToggleStar,
            modifier = Modifier.testTag("star_button_${item.gist.id}"),
          ) {
            Icon(
              imageVector =
                if (item.gist.isStarred) Icons.Default.Star else Icons.Default.StarBorder,
              contentDescription =
                stringResource(
                  if (item.gist.isStarred) R.string.star_action_unstar
                  else R.string.star_action_star,
                ),
              tint =
                if (item.gist.isStarred) StarAmber else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp).scale(starScale),
            )
          }
          IconButton(
            onClick = onTogglePin,
            modifier = Modifier.testTag("pin_button_${item.gist.id}"),
          ) {
            Icon(
              imageVector =
                if (item.gist.isPinned) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
              contentDescription = "Pin",
              tint =
                if (item.gist.isPinned) MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(20.dp),
            )
          }
        }
      }

      if (matchSnippet != null) {
        Spacer(modifier = Modifier.height(10.dp))
        SearchMatchSnippetBox(
          snippet = matchSnippet,
          gistId = item.gist.id,
          searchQuery = searchQuery,
        )
      }

      Spacer(modifier = Modifier.height(12.dp))

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        // Badges
        Row(
          horizontalArrangement = Arrangement.spacedBy(6.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          if (item.gist.isPinned) {
            Box(
              modifier =
                Modifier.background(
                    MaterialTheme.colorScheme.primaryContainer,
                    RoundedCornerShape(8.dp),
                  )
                  .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                  modifier =
                    Modifier.size(6.dp)
                      .clip(CircleShape)
                      .background(MaterialTheme.colorScheme.primary),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = "Pinned",
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
              }
            }
          }

          if (item.gist.isStarred || item.gist.isStarredDirty) {
            val isUnstarPending = !item.gist.isStarred && item.gist.isStarredDirty
            val badgeContainer =
              if (item.gist.isStarredDirty) WarningAmberContainer
              else MaterialTheme.colorScheme.tertiaryContainer
            val badgeBorder =
              if (item.gist.isStarredDirty) WarningAmber.copy(alpha = 0.55f)
              else MaterialTheme.colorScheme.tertiary.copy(alpha = 0.45f)
            val badgeContentColor =
              if (item.gist.isStarredDirty) WarningAmber
              else MaterialTheme.colorScheme.onTertiaryContainer
            val badgeText =
              when {
                isUnstarPending -> stringResource(R.string.star_badge_unstar_pending)
                item.gist.isStarredDirty -> stringResource(R.string.star_badge_star_pending)
                else -> stringResource(R.string.star_badge_starred)
              }
            val badgeTag =
              when {
                isUnstarPending -> "unstar_pending_badge_${item.gist.id}"
                item.gist.isStarredDirty -> "star_pending_badge_${item.gist.id}"
                else -> "starred_badge_${item.gist.id}"
              }
            Box(
              modifier =
                Modifier.testTag(badgeTag)
                  .background(badgeContainer, RoundedCornerShape(8.dp))
                  .border(1.dp, badgeBorder, RoundedCornerShape(8.dp))
                  .padding(horizontal = 8.dp, vertical = 3.dp),
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                  imageVector =
                    if (isUnstarPending) Icons.Default.StarBorder else Icons.Default.Star,
                  contentDescription = badgeText,
                  tint =
                    if (item.gist.isStarredDirty) WarningAmber
                    else MaterialTheme.colorScheme.tertiary,
                  modifier = Modifier.size(11.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                  text = badgeText,
                  fontSize = 11.sp,
                  fontWeight = FontWeight.Bold,
                  color = badgeContentColor,
                )
              }
            }
          }

          GistSyncStateIndicator(
            isLocalOnly = item.gist.isLocalOnly,
            isDirty = item.gist.isDirty,
            isDeleted = item.gist.isDeleted,
            hasError = hasSyncError,
            compact = true,
            onClick = onSyncIndicatorClick,
          )
        }

        // Action buttons
        Row(verticalAlignment = Alignment.CenterVertically) {
          IconButton(
            onClick = { isExpanded = !isExpanded },
            modifier = Modifier.testTag("expand_gist_button_${item.gist.id}"),
          ) {
            Icon(
              imageVector = if (isExpanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
              contentDescription = if (isExpanded) "Collapse Content" else "Expand Full Content",
              tint = MaterialTheme.colorScheme.primary,
              modifier = Modifier.size(20.dp),
            )
          }
          IconButton(
            onClick = { (onQuickPreview ?: onPreview).invoke() },
            modifier = Modifier.testTag("preview_button_${item.gist.id}"),
          ) {
            Icon(
              imageVector = Icons.Default.Visibility,
              contentDescription = "Preview Code",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
          IconButton(onClick = onEdit) {
            Icon(
              imageVector = Icons.Default.Edit,
              contentDescription = "Edit",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(18.dp),
            )
          }
          IconButton(
            onClick = onDelete,
            modifier = Modifier.testTag("delete_button_${item.gist.id}"),
          ) {
            Icon(
              imageVector = Icons.Default.Delete,
              contentDescription = "Delete",
              tint = MaterialTheme.colorScheme.error,
              modifier = Modifier.size(18.dp),
            )
          }
        }
      }

      if (isExpanded) {
        Spacer(modifier = Modifier.height(12.dp))
        Column(
          modifier =
            Modifier.fillMaxWidth()
              .testTag("expanded_content_${item.gist.id}")
              .clip(RoundedCornerShape(12.dp))
              .background(Color(0xFF161B22))
              .border(1.dp, Color(0xFF30363D), RoundedCornerShape(12.dp))
              .padding(12.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
              Icon(
                imageVector = Icons.Default.LockOpen,
                contentDescription = "Auto-Decrypted",
                tint = Color(0xFF81C784),
                modifier = Modifier.size(14.dp),
              )
              Spacer(modifier = Modifier.width(4.dp))
              Text(
                text = "Auto-Decrypted Content",
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF81C784),
                modifier = Modifier.testTag("auto_decrypted_badge_${item.gist.id}"),
              )
            }
            Text(
              text = "${item.files.size} file(s)",
              fontSize = 11.sp,
              color = Color(0xFF8B949E),
              fontWeight = FontWeight.Medium,
            )
          }
          Spacer(modifier = Modifier.height(10.dp))
          item.files.forEach { file ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                  modifier =
                    Modifier.size(8.dp)
                      .clip(CircleShape)
                      .background(getLanguageColor(file.filename)),
                )
                Spacer(modifier = Modifier.width(6.dp))
                Text(
                  text = file.filename,
                  fontSize = 12.sp,
                  fontWeight = FontWeight.Bold,
                  color = Color(0xFFE6EDF3),
                )
              }
              Text(
                text = "Copy",
                fontSize = 10.sp,
                fontWeight = FontWeight.SemiBold,
                color = Color(0xFF58A6FF),
                modifier =
                  Modifier.clickable { clipboardManager.setText(AnnotatedString(file.content)) }
                    .padding(4.dp),
              )
            }
            Spacer(modifier = Modifier.height(4.dp))
            Box(
              modifier =
                Modifier.fillMaxWidth()
                  .background(Color(0xFF0D1117), RoundedCornerShape(8.dp))
                  .padding(10.dp),
            ) {
              Text(
                text = file.content.ifEmpty { "// Empty content" },
                fontFamily = JetBrainsMonoFontFamily,
                fontSize = 11.5.sp,
                lineHeight = 16.sp,
                color = Color(0xFFC9D1D9),
                maxLines = 15,
                overflow = TextOverflow.Ellipsis,
              )
            }
            Spacer(modifier = Modifier.height(8.dp))
          }
        }
      }
    }
  }
}

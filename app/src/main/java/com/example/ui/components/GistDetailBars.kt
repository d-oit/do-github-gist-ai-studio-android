package com.example.ui.components

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.CallSplit
import androidx.compose.material.icons.filled.Bookmark
import androidx.compose.material.icons.filled.BookmarkBorder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.data.local.entity.GistWithFiles
import com.example.ui.theme.StarAmber

@Composable
fun GistDetailTopBar(
  item: GistWithFiles,
  showBackArrow: Boolean,
  onBack: () -> Unit,
  hasViewModel: Boolean,
  activeDetailTab: String,
  onToggleRevisions: () -> Unit,
  onFork: (() -> Unit)?,
  isForking: Boolean,
  onToggleStar: () -> Unit,
  onTogglePin: () -> Unit,
  onShare: (() -> Unit)? = null,
) {
  Surface(
    color = MaterialTheme.colorScheme.background,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth().statusBarsPadding(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 12.dp),
      verticalAlignment = Alignment.CenterVertically,
      horizontalArrangement = Arrangement.SpaceBetween,
    ) {
      Row(verticalAlignment = Alignment.CenterVertically) {
        if (showBackArrow) {
          IconButton(onClick = onBack, modifier = Modifier.testTag("detail_back_button")) {
            Icon(
              imageVector = Icons.AutoMirrored.Filled.ArrowBack,
              contentDescription = "Back",
              tint = MaterialTheme.colorScheme.onBackground,
            )
          }
          Spacer(modifier = Modifier.width(8.dp))
        }
        Text(
          text = "Gist Details",
          fontSize = 18.sp,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onBackground,
        )
      }

      Row(verticalAlignment = Alignment.CenterVertically) {
        if (hasViewModel && !item.gist.isLocalOnly) {
          IconButton(
            onClick = onToggleRevisions,
            modifier = Modifier.testTag("detail_revisions_toggle_button"),
          ) {
            Icon(
              imageVector = Icons.Default.History,
              contentDescription = "Revisions",
              tint =
                if (activeDetailTab == "revisions") MaterialTheme.colorScheme.primary
                else MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
          }
        }
        if (onFork != null) {
          IconButton(onClick = onFork, modifier = Modifier.testTag("detail_fork_button")) {
            if (isForking) {
              CircularProgressIndicator(
                modifier = Modifier.size(18.dp),
                strokeWidth = 1.5.dp,
                color = MaterialTheme.colorScheme.primary,
              )
            } else {
              Icon(
                imageVector = Icons.AutoMirrored.Filled.CallSplit,
                contentDescription = "Fork Gist",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp),
              )
            }
          }
        }
        val starScale by
          animateFloatAsState(
            targetValue = if (item.gist.isStarred) 1.12f else 1f,
            animationSpec =
              spring(
                dampingRatio = Spring.DampingRatioMediumBouncy,
                stiffness = Spring.StiffnessMedium,
              ),
            label = "detail_star_scale",
          )
        IconButton(onClick = onToggleStar, modifier = Modifier.testTag("detail_star_button")) {
          Icon(
            imageVector = if (item.gist.isStarred) Icons.Default.Star else Icons.Default.StarBorder,
            contentDescription =
              stringResource(
                if (item.gist.isStarred) R.string.star_action_unstar else R.string.star_action_star,
              ),
            tint =
              if (item.gist.isStarred) StarAmber else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp).scale(starScale),
          )
        }
        IconButton(onClick = onTogglePin, modifier = Modifier.testTag("detail_pin_button")) {
          Icon(
            imageVector =
              if (item.gist.isPinned) Icons.Default.Bookmark else Icons.Default.BookmarkBorder,
            contentDescription = "Pin",
            tint =
              if (item.gist.isPinned) MaterialTheme.colorScheme.primary
              else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(22.dp),
          )
        }
        if (onShare != null) {
          IconButton(onClick = onShare, modifier = Modifier.testTag("detail_share_button")) {
            Icon(
              imageVector = Icons.Default.Share,
              contentDescription = "Share",
              tint = MaterialTheme.colorScheme.onSurfaceVariant,
              modifier = Modifier.size(22.dp),
            )
          }
        }
      }
    }
  }
}

@Composable
fun GistDetailBottomBar(
  onDelete: () -> Unit,
  onEdit: () -> Unit,
  editButtonText: String = "Edit Draft",
) {
  Surface(
    color = MaterialTheme.colorScheme.background,
    tonalElevation = 2.dp,
    modifier = Modifier.fillMaxWidth().navigationBarsPadding(),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(16.dp),
      horizontalArrangement = Arrangement.spacedBy(16.dp),
      verticalAlignment = Alignment.CenterVertically,
    ) {
      OutlinedButton(
        onClick = onDelete,
        colors =
          ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error),
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.error),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.weight(1f).height(48.dp).testTag("detail_delete_button"),
      ) {
        Icon(
          imageVector = Icons.Default.Delete,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text("Delete", fontWeight = FontWeight.Bold, fontSize = 14.sp)
      }

      Button(
        onClick = onEdit,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.weight(1f).height(48.dp).testTag("detail_edit_button"),
      ) {
        Icon(
          imageVector = Icons.Default.Edit,
          contentDescription = null,
          modifier = Modifier.size(18.dp),
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(editButtonText, fontWeight = FontWeight.Bold, fontSize = 14.sp)
      }
    }
  }
}

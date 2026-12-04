package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R

@Composable
fun GistHubNavigationRail(
  activeTab: String,
  onTabSelected: (String) -> Unit,
  modifier: Modifier = Modifier,
) {
  NavigationRail(
    modifier = modifier.testTag("gist_hub_navigation_rail"),
    containerColor = MaterialTheme.colorScheme.surface,
    contentColor = MaterialTheme.colorScheme.onSurface,
  ) {
    Spacer(modifier = Modifier.height(16.dp))
    NavigationRailItem(
      selected = activeTab == "home",
      onClick = { onTabSelected("home") },
      icon = { Icon(Icons.Default.Home, contentDescription = stringResource(R.string.nav_home)) },
      label = { Text(stringResource(R.string.nav_home)) },
      modifier = Modifier.testTag("rail_tab_home"),
    )
    NavigationRailItem(
      selected = activeTab == "vault",
      onClick = { onTabSelected("vault") },
      icon = {
        Icon(Icons.Default.FolderOpen, contentDescription = stringResource(R.string.nav_vault))
      },
      label = { Text(stringResource(R.string.nav_vault)) },
      modifier = Modifier.testTag("rail_tab_vault"),
    )
    NavigationRailItem(
      selected = activeTab == "sync",
      onClick = { onTabSelected("sync") },
      icon = { Icon(Icons.Default.Sync, contentDescription = stringResource(R.string.nav_sync)) },
      label = { Text(stringResource(R.string.nav_sync)) },
      modifier = Modifier.testTag("rail_tab_sync"),
    )
    NavigationRailItem(
      selected = activeTab == "config",
      onClick = { onTabSelected("config") },
      icon = {
        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.nav_config))
      },
      label = { Text(stringResource(R.string.nav_config)) },
      modifier = Modifier.testTag("rail_tab_config"),
    )
  }
}

@Composable
fun AdaptiveDetailPlaceholder(modifier: Modifier = Modifier) {
  Box(
    modifier =
      modifier
        .fillMaxSize()
        .background(MaterialTheme.colorScheme.background)
        .testTag("adaptive_detail_placeholder"),
    contentAlignment = Alignment.Center,
  ) {
    Column(
      horizontalAlignment = Alignment.CenterHorizontally,
      verticalArrangement = Arrangement.Center,
      modifier = Modifier.padding(24.dp),
    ) {
      Box(
        modifier =
          Modifier.size(72.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MaterialTheme.colorScheme.primaryContainer),
        contentAlignment = Alignment.Center,
      ) {
        Icon(
          imageVector = Icons.Default.Code,
          contentDescription = null,
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(36.dp),
        )
      }
      Spacer(modifier = Modifier.height(16.dp))
      Text(
        text = stringResource(R.string.adaptive_no_gist_selected),
        style = MaterialTheme.typography.titleMedium,
        fontWeight = FontWeight.Bold,
        color = MaterialTheme.colorScheme.onSurface,
      )
      Spacer(modifier = Modifier.height(8.dp))
      Text(
        text = stringResource(R.string.adaptive_no_gist_desc),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        textAlign = TextAlign.Center,
        modifier = Modifier.widthIn(max = 320.dp),
      )
    }
  }
}

@Composable
fun AdaptiveDualPaneLayout(
  listPane: @Composable () -> Unit,
  detailPane: @Composable () -> Unit,
  modifier: Modifier = Modifier,
) {
  Row(modifier = modifier.fillMaxSize().testTag("adaptive_dual_pane_layout")) {
    Box(modifier = Modifier.weight(0.42f).fillMaxHeight()) { listPane() }
    Box(
      modifier =
        Modifier.width(1.dp).fillMaxHeight().background(MaterialTheme.colorScheme.outlineVariant),
    )
    Box(modifier = Modifier.weight(0.58f).fillMaxHeight()) { detailPane() }
  }
}

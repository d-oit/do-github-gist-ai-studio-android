package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Info
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

@Composable
fun GistAiAssistantCardView(
  isAnalyzing: Boolean,
  aiAnalysis: GistAiAnalysis?,
  onAnalyzeClick: () -> Unit,
  onClearAiClick: () -> Unit,
  onAppendRecommendedTag: (String) -> Unit,
  onAppendAllTags: () -> Unit = {},
  onApplyFixes: () -> Unit,
) {
  Column(
    modifier =
      Modifier.fillMaxWidth()
        .background(MaterialTheme.colorScheme.surfaceVariant, shape = RoundedCornerShape(12.dp))
        .border(1.dp, MaterialTheme.colorScheme.outline, shape = RoundedCornerShape(12.dp))
        .padding(12.dp),
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.SpaceBetween,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
      ) {
        Icon(
          imageVector = Icons.Default.Bolt,
          contentDescription = "Gist AI",
          tint = MaterialTheme.colorScheme.primary,
          modifier = Modifier.size(22.dp),
        )
        Text(
          text = "Gist AI Assistant",
          fontWeight = FontWeight.Bold,
          fontSize = 14.sp,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
      if (aiAnalysis != null) {
        TextButton(onClick = onClearAiClick) {
          Text("Clear", fontSize = 11.sp, color = MaterialTheme.colorScheme.error)
        }
      }
    }

    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = stringResource(R.string.ai_assistant_desc),
      fontSize = 11.sp,
      color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
    )
    Spacer(modifier = Modifier.height(10.dp))

    if (isAnalyzing) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        CircularProgressIndicator(
          modifier = Modifier.size(16.dp),
          strokeWidth = 2.dp,
          color = MaterialTheme.colorScheme.primary,
        )
        Spacer(modifier = Modifier.width(8.dp))
        Text(
          text = stringResource(R.string.ai_assistant_analyzing),
          fontSize = 12.sp,
          fontWeight = FontWeight.Medium,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
      }
    } else if (aiAnalysis != null) {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (!aiAnalysis.fallbackNotice.isNullOrBlank()) {
          Surface(
            color = MaterialTheme.colorScheme.secondaryContainer,
            shape = RoundedCornerShape(8.dp),
            modifier = Modifier.fillMaxWidth().testTag("ai_fallback_notice_banner"),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Icon(
                imageVector = Icons.Default.Info,
                contentDescription = "Fallback Notice",
                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                modifier = Modifier.size(14.dp),
              )
              Text(
                text = aiAnalysis.fallbackNotice,
                fontSize = 11.sp,
                color = MaterialTheme.colorScheme.onSecondaryContainer,
              )
            }
          }
        }

        // Summary Box
        Text(
          text = "Summary & Insights:",
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.primary,
        )
        Text(
          text = aiAnalysis.summary,
          fontSize = 12.sp,
          color = MaterialTheme.colorScheme.onSurface,
        )

        // Score indicators
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              "Complexity Level",
              fontSize = 10.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = "${aiAnalysis.complexityLevel} (${aiAnalysis.complexityScore}/10)",
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              color =
                if (aiAnalysis.complexityScore > 6) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.primary,
            )
          }
          Column(modifier = Modifier.weight(1f)) {
            Text(
              "Maintainability Index",
              fontSize = 10.sp,
              color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
              text = aiAnalysis.maintainabilityIndex,
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
          }
        }

        // Recommended Tags
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = "Recommended Tags (tap to append):",
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
          TextButton(
            onClick = onAppendAllTags,
            modifier = Modifier.height(32.dp).testTag("append_all_tags_btn"),
            contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp),
          ) {
            Text("Append All", fontSize = 11.sp, color = MaterialTheme.colorScheme.primary)
          }
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
          aiAnalysis.recommendedTags.forEach { tag ->
            Button(
              onClick = { onAppendRecommendedTag(tag) },
              colors =
                ButtonDefaults.buttonColors(
                  containerColor = MaterialTheme.colorScheme.primaryContainer,
                  contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                ),
              contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
              modifier = Modifier.height(28.dp),
              shape = RoundedCornerShape(6.dp),
            ) {
              Text(tag, fontSize = 10.sp, fontWeight = FontWeight.Bold)
            }
          }
        }

        // Recommendations
        Text(
          text = "Performance & Clean Code Proposals:",
          fontSize = 12.sp,
          fontWeight = FontWeight.Bold,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        aiAnalysis.optimizationSuggestions.forEach { proposal ->
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(4.dp),
            verticalAlignment = Alignment.Top,
          ) {
            Text(
              "•",
              fontSize = 12.sp,
              fontWeight = FontWeight.Bold,
              color = MaterialTheme.colorScheme.primary,
            )
            Text(proposal, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
          }
        }

        val hasFixable =
          aiAnalysis.optimizationSuggestions.any { suggestion ->
            suggestion.contains("mutableStateOf") ||
              suggestion.contains("Remove debug print/log") ||
              suggestion.contains("files do not have an extension") ||
              suggestion.contains("do not have an extension")
          }
        if (hasFixable) {
          Spacer(modifier = Modifier.height(6.dp))
          Button(
            onClick = onApplyFixes,
            colors =
              ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
              ),
            contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
            modifier = Modifier.fillMaxWidth().height(36.dp).testTag("apply_ai_fixes_btn"),
            shape = RoundedCornerShape(8.dp),
          ) {
            Text("Apply AI Fixes & Recommendations", fontSize = 11.sp, fontWeight = FontWeight.Bold)
          }
        }

        Surface(
          color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f),
          shape = RoundedCornerShape(6.dp),
          modifier = Modifier.testTag("ai_engine_badge"),
        ) {
          Text(
            text = aiAnalysis.engineLabel,
            fontSize = 10.sp,
            color = MaterialTheme.colorScheme.onPrimaryContainer,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
          )
        }
      }
    } else {
      Button(
        onClick = onAnalyzeClick,
        colors =
          ButtonDefaults.buttonColors(
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
          ),
        shape = RoundedCornerShape(8.dp),
        modifier = Modifier.fillMaxWidth().height(48.dp).testTag("analyze_gist_btn"),
      ) {
        Icon(imageVector = Icons.Default.Bolt, contentDescription = "AI")
        Spacer(modifier = Modifier.width(6.dp))
        Text("Analyze with Gist AI", fontWeight = FontWeight.Bold, fontSize = 13.sp)
      }
    }
  }
}

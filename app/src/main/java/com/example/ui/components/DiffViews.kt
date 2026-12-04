package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.ui.theme.DiffAddedGreenBright
import com.example.ui.theme.DiffAddedSurface
import com.example.ui.theme.DiffCanvasDark
import com.example.ui.theme.DiffCodeTextLight
import com.example.ui.theme.DiffDeletedRedBright
import com.example.ui.theme.DiffDeletedSurface
import com.example.ui.theme.DiffDividerDark
import com.example.ui.theme.DiffHeaderDark
import com.example.ui.theme.DiffMutedGray
import com.example.ui.theme.JetBrainsMonoFontFamily

@Composable
fun UnifiedDiffView(
  oldContent: String,
  newContent: String,
  precomputedDiffLines: List<DiffLine>? = null,
) {
  val diffLines =
    precomputedDiffLines ?: remember(oldContent, newContent) { computeDiff(oldContent, newContent) }

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
        .background(DiffCanvasDark, RoundedCornerShape(8.dp))
        .padding(vertical = 4.dp),
  ) {
    if (diffLines.isEmpty()) {
      Text(
        text = "No changes in this file.",
        fontSize = 12.sp,
        fontStyle = FontStyle.Italic,
        color = DiffMutedGray,
        modifier = Modifier.padding(12.dp),
      )
    } else {
      diffLines.forEach { line ->
        val bgColor =
          when (line.type) {
            DiffLineType.ADDED -> DiffAddedSurface.copy(alpha = 0.16f)
            DiffLineType.DELETED -> DiffDeletedSurface.copy(alpha = 0.16f)
            DiffLineType.UNCHANGED -> Color.Transparent
          }
        val textColor =
          when (line.type) {
            DiffLineType.ADDED -> DiffAddedGreenBright
            DiffLineType.DELETED -> DiffDeletedRedBright
            DiffLineType.UNCHANGED -> DiffCodeTextLight
          }
        val prefix =
          when (line.type) {
            DiffLineType.ADDED -> "+"
            DiffLineType.DELETED -> "-"
            DiffLineType.UNCHANGED -> " "
          }

        Row(
          modifier =
            Modifier.fillMaxWidth().background(bgColor).padding(horizontal = 8.dp, vertical = 2.dp),
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Text(
            text = line.oldLineNum?.toString() ?: "",
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            color = DiffMutedGray.copy(alpha = 0.7f),
            modifier = Modifier.width(28.dp),
          )
          Text(
            text = line.newLineNum?.toString() ?: "",
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 10.sp,
            color = DiffMutedGray.copy(alpha = 0.7f),
            modifier = Modifier.width(28.dp),
          )
          Text(
            text = prefix,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            color = textColor,
            modifier = Modifier.width(16.dp),
          )
          Text(
            text = line.text,
            fontFamily = JetBrainsMonoFontFamily,
            fontSize = 11.sp,
            color = textColor,
            lineHeight = 15.sp,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
fun SplitDiffView(
  oldContent: String,
  newContent: String,
  precomputedDiffLines: List<DiffLine>? = null,
  baseLabel: String = "Original File",
  targetLabel: String = "Revised File",
) {
  val diffLines =
    precomputedDiffLines ?: remember(oldContent, newContent) { computeDiff(oldContent, newContent) }
  val splitRows = remember(diffLines) { alignSplitDiff(diffLines) }
  val scrollState = rememberScrollState()

  Column(
    modifier =
      Modifier.fillMaxWidth()
        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp))
        .background(DiffCanvasDark, RoundedCornerShape(8.dp))
        .padding(vertical = 4.dp),
  ) {
    if (splitRows.isEmpty()) {
      Text(
        text = "No changes in this file.",
        fontSize = 12.sp,
        fontStyle = FontStyle.Italic,
        color = DiffMutedGray,
        modifier = Modifier.padding(12.dp),
      )
    } else {
      Box(modifier = Modifier.fillMaxWidth().horizontalScroll(scrollState)) {
        Column(modifier = Modifier.width(800.dp)) {
          Row(
            modifier =
              Modifier.fillMaxWidth()
                .background(DiffHeaderDark)
                .padding(vertical = 6.dp, horizontal = 8.dp),
          ) {
            Text(
              text = baseLabel,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = DiffMutedGray,
              modifier = Modifier.weight(1f),
            )
            Spacer(modifier = Modifier.width(16.dp))
            Text(
              text = targetLabel,
              fontSize = 11.sp,
              fontWeight = FontWeight.Bold,
              color = DiffMutedGray,
              modifier = Modifier.weight(1f),
            )
          }

          splitRows.forEach { row ->
            Row(
              modifier = Modifier.fillMaxWidth(),
              verticalAlignment = Alignment.CenterVertically,
            ) {
              val leftBg =
                when (row.left?.type) {
                  DiffLineType.DELETED -> DiffDeletedSurface.copy(alpha = 0.16f)
                  else -> Color.Transparent
                }
              val leftTextCol =
                when (row.left?.type) {
                  DiffLineType.DELETED -> DiffDeletedRedBright
                  else -> DiffCodeTextLight
                }
              val leftPrefix =
                when (row.left?.type) {
                  DiffLineType.DELETED -> "-"
                  else -> " "
                }

              Row(
                modifier =
                  Modifier.weight(1f)
                    .background(leftBg)
                    .padding(vertical = 2.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = row.left?.oldLineNum?.toString() ?: "",
                  fontFamily = JetBrainsMonoFontFamily,
                  fontSize = 10.sp,
                  color = DiffMutedGray.copy(alpha = 0.6f),
                  modifier = Modifier.width(28.dp),
                )
                Text(
                  text = leftPrefix,
                  fontFamily = JetBrainsMonoFontFamily,
                  fontSize = 11.sp,
                  color = leftTextCol,
                  modifier = Modifier.width(12.dp),
                )
                Text(
                  text = row.left?.text ?: "",
                  fontFamily = JetBrainsMonoFontFamily,
                  fontSize = 11.sp,
                  color = leftTextCol,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
              }

              Box(modifier = Modifier.width(1.dp).height(20.dp).background(DiffDividerDark))

              val rightBg =
                when (row.right?.type) {
                  DiffLineType.ADDED -> DiffAddedSurface.copy(alpha = 0.16f)
                  else -> Color.Transparent
                }
              val rightTextCol =
                when (row.right?.type) {
                  DiffLineType.ADDED -> DiffAddedGreenBright
                  else -> DiffCodeTextLight
                }
              val rightPrefix =
                when (row.right?.type) {
                  DiffLineType.ADDED -> "+"
                  else -> " "
                }

              Row(
                modifier =
                  Modifier.weight(1f)
                    .background(rightBg)
                    .padding(vertical = 2.dp, horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
              ) {
                Text(
                  text = row.right?.newLineNum?.toString() ?: "",
                  fontFamily = JetBrainsMonoFontFamily,
                  fontSize = 10.sp,
                  color = DiffMutedGray.copy(alpha = 0.6f),
                  modifier = Modifier.width(28.dp),
                )
                Text(
                  text = rightPrefix,
                  fontFamily = JetBrainsMonoFontFamily,
                  fontSize = 11.sp,
                  color = rightTextCol,
                  modifier = Modifier.width(12.dp),
                )
                Text(
                  text = row.right?.text ?: "",
                  fontFamily = JetBrainsMonoFontFamily,
                  fontSize = 11.sp,
                  color = rightTextCol,
                  maxLines = 1,
                  overflow = TextOverflow.Ellipsis,
                  modifier = Modifier.weight(1f),
                )
              }
            }
          }
        }
      }
    }
  }
}

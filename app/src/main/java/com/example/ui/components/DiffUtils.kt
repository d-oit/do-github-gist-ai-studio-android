package com.example.ui.components

import com.example.data.remote.model.GistResponse

enum class DiffLineType {
  ADDED,
  DELETED,
  UNCHANGED,
}

enum class FileChangeStatus {
  ADDED,
  MODIFIED,
  REMOVED,
  UNCHANGED,
}

data class DiffLine(
  val type: DiffLineType,
  val text: String,
  val oldLineNum: Int? = null,
  val newLineNum: Int? = null,
)

data class SplitDiffRow(val left: DiffLine?, val right: DiffLine?)

data class RevisionFileDiff(
  val filename: String,
  val oldContent: String,
  val newContent: String,
  val status: FileChangeStatus,
  val additions: Int,
  val deletions: Int,
  val diffLines: List<DiffLine>,
)

fun computeDiff(oldText: String, newText: String): List<DiffLine> {
  if (oldText.isEmpty() && newText.isEmpty()) return emptyList()
  if (oldText.isEmpty()) {
    return newText.split("\n").mapIndexed { index, line ->
      DiffLine(type = DiffLineType.ADDED, text = line, oldLineNum = null, newLineNum = index + 1)
    }
  }
  if (newText.isEmpty()) {
    return oldText.split("\n").mapIndexed { index, line ->
      DiffLine(type = DiffLineType.DELETED, text = line, oldLineNum = index + 1, newLineNum = null)
    }
  }

  val oldLines = oldText.split("\n")
  val newLines = newText.split("\n")
  val n = oldLines.size
  val m = newLines.size

  val dp = Array(n + 1) { IntArray(m + 1) }
  for (i in 1..n) {
    for (j in 1..m) {
      if (oldLines[i - 1] == newLines[j - 1]) {
        dp[i][j] = dp[i - 1][j - 1] + 1
      } else {
        dp[i][j] = maxOf(dp[i - 1][j], dp[i][j - 1])
      }
    }
  }

  val diff = mutableListOf<DiffLine>()
  var i = n
  var j = m
  while (i > 0 || j > 0) {
    if (i > 0 && j > 0 && oldLines[i - 1] == newLines[j - 1]) {
      diff.add(0, DiffLine(DiffLineType.UNCHANGED, oldLines[i - 1], i, j))
      i--
      j--
    } else if (j > 0 && (i == 0 || dp[i][j - 1] >= dp[i - 1][j])) {
      diff.add(0, DiffLine(DiffLineType.ADDED, newLines[j - 1], null, j))
      j--
    } else {
      diff.add(0, DiffLine(DiffLineType.DELETED, oldLines[i - 1], i, null))
      i--
    }
  }
  return diff
}

fun alignSplitDiff(diff: List<DiffLine>): List<SplitDiffRow> {
  val rows = mutableListOf<SplitDiffRow>()
  val tempDeletes = mutableListOf<DiffLine>()
  val tempAdds = mutableListOf<DiffLine>()

  fun flushPending() {
    val maxLen = maxOf(tempDeletes.size, tempAdds.size)
    for (k in 0 until maxLen) {
      val del = tempDeletes.getOrNull(k)
      val add = tempAdds.getOrNull(k)
      rows.add(SplitDiffRow(del, add))
    }
    tempDeletes.clear()
    tempAdds.clear()
  }

  for (line in diff) {
    when (line.type) {
      DiffLineType.UNCHANGED -> {
        flushPending()
        rows.add(SplitDiffRow(line, line))
      }
      DiffLineType.DELETED -> {
        tempDeletes.add(line)
      }
      DiffLineType.ADDED -> {
        tempAdds.add(line)
      }
    }
  }
  flushPending()
  return rows
}

/**
 * Compares all files present across [baseGist] (older/base commit, or null for the initial commit)
 * and [targetGist] (selected/newer commit), classifying each file as ADDED, MODIFIED, REMOVED, or
 * UNCHANGED with exact line addition/deletion statistics.
 */
fun buildRevisionFileDiffs(
  baseGist: GistResponse?,
  targetGist: GistResponse?,
): List<RevisionFileDiff> {
  val baseFiles = baseGist?.files.orEmpty()
  val targetFiles = targetGist?.files.orEmpty()
  val allFilenames = (baseFiles.keys + targetFiles.keys).toSet().sorted()

  return allFilenames.map { filename ->
    val oldFile = baseFiles[filename]
    val newFile = targetFiles[filename]
    val oldContent = oldFile?.content.orEmpty()
    val newContent = newFile?.content.orEmpty()
    val diffLines = computeDiff(oldText = oldContent, newText = newContent)
    val additions = diffLines.count { it.type == DiffLineType.ADDED }
    val deletions = diffLines.count { it.type == DiffLineType.DELETED }
    val status =
      when {
        oldFile == null && newFile != null -> FileChangeStatus.ADDED
        oldFile != null && newFile == null -> FileChangeStatus.REMOVED
        oldContent != newContent -> FileChangeStatus.MODIFIED
        else -> FileChangeStatus.UNCHANGED
      }

    RevisionFileDiff(
      filename = filename,
      oldContent = oldContent,
      newContent = newContent,
      status = status,
      additions = additions,
      deletions = deletions,
      diffLines = diffLines,
    )
  }
}

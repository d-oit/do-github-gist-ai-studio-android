package com.example.ui.util

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import com.example.data.local.entity.GistFileEntity
import com.example.data.local.entity.GistWithFiles
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object GistExportShareHelper {

  fun generateGistShareText(item: GistWithFiles): String {
    val builder = StringBuilder()
    val desc = item.gist.description
    if (!desc.isNullOrBlank()) {
      builder.append(desc).append("\n\n")
    }
    if (!item.gist.htmlUrl.isNullOrBlank()) {
      builder.append("Web URL: ").append(item.gist.htmlUrl).append("\n\n")
    }
    item.files.forEach { file ->
      builder.append("--- File: ${file.filename} ---\n")
      builder.append(file.content).append("\n\n")
    }
    return builder.toString().trim()
  }

  fun shareGistText(context: Context, item: GistWithFiles) {
    val shareText = generateGistShareText(item)
    val sendIntent =
      Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_SUBJECT, item.gist.description ?: "GitHub Gist Snippet")
        putExtra(Intent.EXTRA_TEXT, shareText)
        type = "text/plain"
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    val chooser =
      Intent.createChooser(sendIntent, "Share Gist").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(chooser)
  }

  fun exportGistFilesAsZip(context: Context, item: GistWithFiles): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val safeId = item.gist.id.replace(Regex("[^a-zA-Z0-9_-]"), "_")
    val zipFile = File(exportsDir, "gist_${safeId}_${System.currentTimeMillis()}.zip")

    ZipOutputStream(FileOutputStream(zipFile)).use { zipOut ->
      item.files.forEach { file ->
        val safeFileName = file.filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val zipEntry = ZipEntry(safeFileName)
        zipOut.putNextEntry(zipEntry)
        zipOut.write(file.content.toByteArray(Charsets.UTF_8))
        zipOut.closeEntry()
      }
    }
    return zipFile
  }

  fun shareGistZip(context: Context, item: GistWithFiles) {
    val zipFile = exportGistFilesAsZip(context, item)
    val authority = "${context.packageName}.fileprovider"
    val uri = FileProvider.getUriForFile(context, authority, zipFile)

    val sendIntent =
      Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_SUBJECT, item.gist.description ?: "Gist Files Archive")
        putExtra(Intent.EXTRA_STREAM, uri)
        type = "application/zip"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    val chooser =
      Intent.createChooser(sendIntent, "Export Gist Archive").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(chooser)
  }

  fun shareSingleFile(context: Context, file: GistFileEntity) {
    val sharedDir = File(context.cacheDir, "shared").apply { mkdirs() }
    val safeFileName = file.filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
    val codeFile = File(sharedDir, safeFileName)
    codeFile.writeText(file.content, Charsets.UTF_8)

    val authority = "${context.packageName}.fileprovider"
    val uri = FileProvider.getUriForFile(context, authority, codeFile)

    val sendIntent =
      Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_SUBJECT, file.filename)
        putExtra(Intent.EXTRA_STREAM, uri)
        type = "text/plain"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    val chooser =
      Intent.createChooser(sendIntent, "Share ${file.filename}").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(chooser)
  }

  fun exportMultipleGistsAsZip(context: Context, items: List<GistWithFiles>): File {
    val exportsDir = File(context.cacheDir, "exports").apply { mkdirs() }
    val timestamp = System.currentTimeMillis()
    val zipFile = File(exportsDir, "gists_bulk_export_$timestamp.zip")

    ZipOutputStream(FileOutputStream(zipFile)).use { zipOut ->
      items.forEachIndexed { index, item ->
        val gistFolderName =
          (item.gist.description?.take(30) ?: item.gist.id)
            .replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .ifBlank { "gist_${item.gist.id.take(8)}" }
        val prefix = "${index + 1}_$gistFolderName"

        item.files.forEach { file ->
          val safeFileName = file.filename.replace(Regex("[^a-zA-Z0-9._-]"), "_")
          val zipEntry = ZipEntry("$prefix/$safeFileName")
          zipOut.putNextEntry(zipEntry)
          zipOut.write(file.content.toByteArray(Charsets.UTF_8))
          zipOut.closeEntry()
        }
      }
    }
    return zipFile
  }

  fun shareMultipleGistsZip(context: Context, items: List<GistWithFiles>) {
    if (items.isEmpty()) return
    val zipFile = exportMultipleGistsAsZip(context, items)
    val authority = "${context.packageName}.fileprovider"
    val uri = FileProvider.getUriForFile(context, authority, zipFile)

    val sendIntent =
      Intent().apply {
        action = Intent.ACTION_SEND
        putExtra(Intent.EXTRA_SUBJECT, "Exported ${items.size} Gists Archive")
        putExtra(Intent.EXTRA_STREAM, uri)
        type = "application/zip"
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    val chooser =
      Intent.createChooser(sendIntent, "Export ${items.size} Gists").apply {
        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
      }
    context.startActivity(chooser)
  }
}

package com.example.core.intent

import android.content.Intent
import com.example.data.repository.LanguageDetector
import com.example.data.repository.parseGistId

/** Validated, one-off app actions parsed from incoming Android share or deep-link intents. */
sealed interface IncomingAppAction {
  data class CreateDraftFromShare(
    val description: String,
    val filename: String,
    val content: String,
  ) : IncomingAppAction

  data class OpenOrImportGist(val gistId: String) : IncomingAppAction
}

/**
 * Security-hardened parser for incoming `ACTION_SEND` and `ACTION_VIEW` intents.
 *
 * Enforces strict scheme/host allowlisting, rejects URI permission grant flags and nested intents,
 * and caps untrusted text payload sizes.
 */
object IncomingIntentHandler {
  private const val MAX_SHARED_SNIPPET_CHARS = 200_000
  private const val MAX_DESCRIPTION_CHARS = 256
  private const val ALLOWED_SCHEME = "https"
  private const val ALLOWED_HOST = "gist.github.com"
  private const val TEXT_PLAIN_MIME = "text/plain"
  private const val DEFAULT_SHARED_FILENAME = "shared_snippet"

  private val FORBIDDEN_URI_GRANT_FLAGS =
    Intent.FLAG_GRANT_READ_URI_PERMISSION or
      Intent.FLAG_GRANT_WRITE_URI_PERMISSION or
      Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION or
      Intent.FLAG_GRANT_PREFIX_URI_PERMISSION

  fun parse(intent: Intent?): IncomingAppAction? {
    if (intent == null) return null
    if ((intent.flags and FORBIDDEN_URI_GRANT_FLAGS) != 0) return null
    if (hasNestedIntentExtra(intent)) return null

    return when (intent.action) {
      Intent.ACTION_SEND -> parseShareIntent(intent)
      Intent.ACTION_VIEW -> parseDeepLinkIntent(intent)
      else -> null
    }
  }

  private fun hasNestedIntentExtra(intent: Intent): Boolean {
    val extras = intent.extras ?: return false
    return extras.containsKey(Intent.EXTRA_INTENT) || extras.containsKey(Intent.EXTRA_STREAM)
  }

  private fun parseShareIntent(intent: Intent): IncomingAppAction? {
    val mimeType = intent.type?.lowercase() ?: return null
    if (!mimeType.startsWith(TEXT_PLAIN_MIME)) return null

    val rawText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim() ?: return null
    if (rawText.isEmpty()) return null

    val sanitizedContent = rawText.take(MAX_SHARED_SNIPPET_CHARS)

    // If the user shared a single gist.github.com link, route directly to import/open.
    if (!sanitizedContent.contains('\n') && sanitizedContent.startsWith("https://$ALLOWED_HOST/")) {
      val gistId = parseGistId(sanitizedContent)
      if (gistId != null) {
        return IncomingAppAction.OpenOrImportGist(gistId)
      }
    }

    val rawSubject = intent.getStringExtra(Intent.EXTRA_SUBJECT)?.trim().orEmpty()
    val description = rawSubject.take(MAX_DESCRIPTION_CHARS).ifBlank { "Shared snippet" }
    val filename = inferFilenameForSnippet(sanitizedContent)

    return IncomingAppAction.CreateDraftFromShare(
      description = description,
      filename = filename,
      content = sanitizedContent,
    )
  }

  private fun parseDeepLinkIntent(intent: Intent): IncomingAppAction? {
    val uri = intent.data ?: return null
    val scheme = uri.scheme?.lowercase() ?: return null
    val host = uri.host?.lowercase() ?: return null
    if (scheme != ALLOWED_SCHEME || host != ALLOWED_HOST) return null

    // Strip query parameters or fragments before parsing the hex Gist ID.
    val cleanUrl = "$ALLOWED_SCHEME://$ALLOWED_HOST${uri.path.orEmpty()}"
    val gistId = parseGistId(cleanUrl) ?: return null
    return IncomingAppAction.OpenOrImportGist(gistId)
  }

  private fun inferFilenameForSnippet(content: String): String {
    val detection = LanguageDetector.detectLanguageResult("", content)
    val extension = detection.suggestedExtension ?: ".txt"
    return "$DEFAULT_SHARED_FILENAME$extension"
  }
}

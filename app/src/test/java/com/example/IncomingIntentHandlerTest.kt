package com.example

import android.content.Intent
import android.net.Uri
import com.example.core.intent.IncomingAppAction
import com.example.core.intent.IncomingIntentHandler
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class IncomingIntentHandlerTest {

  @Test
  fun parse_actionSend_kotlinSnippet_createsDraftWithInferredExtension() {
    val snippet =
      """
      package demo
      fun greet(name: String): String = "Hello, ${'$'}name"
      """
        .trimIndent()
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_SUBJECT, "Kotlin Greeter")
        putExtra(Intent.EXTRA_TEXT, snippet)
      }

    val action = IncomingIntentHandler.parse(intent)
    assertTrue(action is IncomingAppAction.CreateDraftFromShare)
    val draft = action as IncomingAppAction.CreateDraftFromShare
    assertEquals("Kotlin Greeter", draft.description)
    assertEquals("shared_snippet.kt", draft.filename)
    assertEquals(snippet, draft.content)
  }

  @Test
  fun parse_actionSend_truncatesOversizedPayload() {
    val oversized = "x".repeat(250_000)
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, oversized)
      }

    val action = IncomingIntentHandler.parse(intent) as? IncomingAppAction.CreateDraftFromShare
    assertNotNull(action)
    assertEquals("Shared snippet", action!!.description)
    assertEquals(200_000, action.content.length)
  }

  @Test
  fun parse_actionSend_withGistUrl_routesToOpenOrImport() {
    val gistId = "0123456789abcdef0123456789abcdef"
    val intent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "https://gist.github.com/octocat/$gistId")
      }

    val action = IncomingIntentHandler.parse(intent)
    assertEquals(IncomingAppAction.OpenOrImportGist(gistId), action)
  }

  @Test
  fun parse_actionView_validHttpsGistUrls_succeeds() {
    val gistId = "a1b2c3d4e5f6a1b2c3d4"
    val withUser =
      Intent(
        Intent.ACTION_VIEW,
        Uri.parse("https://gist.github.com/octocat/$gistId?file=main.kt#L10"),
      )
    val withoutUser = Intent(Intent.ACTION_VIEW, Uri.parse("https://gist.github.com/$gistId"))

    assertEquals(IncomingAppAction.OpenOrImportGist(gistId), IncomingIntentHandler.parse(withUser))
    assertEquals(
      IncomingAppAction.OpenOrImportGist(gistId),
      IncomingIntentHandler.parse(withoutUser),
    )
  }

  @Test
  fun parse_securityGuards_rejectHttpEvilHostGrantFlagsAndNestedIntents() {
    val gistId = "a1b2c3d4e5f6a1b2c3d4"

    // 1. Plaintext HTTP rejected
    val httpIntent = Intent(Intent.ACTION_VIEW, Uri.parse("http://gist.github.com/octocat/$gistId"))
    assertNull(IncomingIntentHandler.parse(httpIntent))

    // 2. Non-GitHub host rejected
    val evilHost = Intent(Intent.ACTION_VIEW, Uri.parse("https://evil.com/octocat/$gistId"))
    assertNull(IncomingIntentHandler.parse(evilHost))

    // 3. URI grant flags rejected (prevents confused-deputy content URI forwarding)
    val grantFlagIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "hello")
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
      }
    assertNull(IncomingIntentHandler.parse(grantFlagIntent))

    // 4. Nested EXTRA_INTENT rejected
    val nestedIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "hello")
        putExtra(Intent.EXTRA_INTENT, Intent(Intent.ACTION_MAIN))
      }
    assertNull(IncomingIntentHandler.parse(nestedIntent))

    // 5. EXTRA_STREAM rejected
    val streamIntent =
      Intent(Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(Intent.EXTRA_TEXT, "hello")
        putExtra(Intent.EXTRA_STREAM, Uri.parse("content://com.example.provider/secret"))
      }
    assertNull(IncomingIntentHandler.parse(streamIntent))
  }
}

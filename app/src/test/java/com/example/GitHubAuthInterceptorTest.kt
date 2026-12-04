package com.example

import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.interceptor.GitHubAuthInterceptor
import okhttp3.Interceptor
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GitHubAuthInterceptorTest {

  @Test
  fun interceptAddsStandardGithubHeadersAndAuthenticationToken() {
    val context = RuntimeEnvironment.getApplication()
    val configPrefs = ConfigPrefs(context)
    configPrefs.setGithubToken("my-secret-test-token")

    val interceptor = GitHubAuthInterceptor(configPrefs)
    val originalRequest = Request.Builder().url("https://api.github.com/gists").build()
    var interceptedRequest: Request? = null

    val client =
      OkHttpClient.Builder()
        .addInterceptor(interceptor)
        .addInterceptor(
          Interceptor { chain ->
            interceptedRequest = chain.request()
            Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .body("".toResponseBody(null))
              .build()
          },
        )
        .build()

    client.newCall(originalRequest).execute().close()

    val request = interceptedRequest!!
    assertEquals("application/vnd.github+json", request.header("Accept"))
    assertEquals("2022-11-28", request.header("X-GitHub-Api-Version"))
    assertEquals("Bearer my-secret-test-token", request.header("Authorization"))
  }

  @Test
  fun interceptDoesNotAddAuthorizationHeaderIfTokenIsEmpty() {
    val context = RuntimeEnvironment.getApplication()
    val configPrefs = ConfigPrefs(context)
    configPrefs.setGithubToken("")

    val interceptor = GitHubAuthInterceptor(configPrefs)
    val originalRequest = Request.Builder().url("https://api.github.com/gists").build()
    var interceptedRequest: Request? = null

    val client =
      OkHttpClient.Builder()
        .addInterceptor(interceptor)
        .addInterceptor(
          Interceptor { chain ->
            interceptedRequest = chain.request()
            Response.Builder()
              .request(chain.request())
              .protocol(Protocol.HTTP_1_1)
              .code(200)
              .message("OK")
              .body("".toResponseBody(null))
              .build()
          },
        )
        .build()

    client.newCall(originalRequest).execute().close()

    val request = interceptedRequest!!
    assertEquals("application/vnd.github+json", request.header("Accept"))
    assertEquals("2022-11-28", request.header("X-GitHub-Api-Version"))
    assertNull(request.header("Authorization"))
  }
}

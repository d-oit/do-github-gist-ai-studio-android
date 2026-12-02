package com.example

import com.example.data.remote.api.GithubGistApi
import com.example.data.remote.model.GistFileRequest
import com.example.data.remote.model.GistRequest
import com.example.di.NetworkModule
import kotlinx.coroutines.runBlocking
import okhttp3.Interceptor
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.Response
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GithubGistApiTest {

  private var lastCapturedRequest: Request? = null

  private fun createTestApi(responseBodyJson: String, responseCode: Int = 200): GithubGistApi {
    val fakeInterceptor = Interceptor { chain ->
      lastCapturedRequest = chain.request()
      Response.Builder()
        .request(chain.request())
        .protocol(Protocol.HTTP_1_1)
        .code(responseCode)
        .message("OK")
        .body(responseBodyJson.toResponseBody("application/json".toMediaType()))
        .build()
    }

    val okHttpClient = OkHttpClient.Builder().addInterceptor(fakeInterceptor).build()
    val moshi = NetworkModule.provideMoshi()
    val retrofit =
      Retrofit.Builder()
        .baseUrl("https://api.github.com/")
        .client(okHttpClient)
        .addConverterFactory(MoshiConverterFactory.create(moshi))
        .build()

    return retrofit.create(GithubGistApi::class.java)
  }

  @Test
  fun getGists_invokesCorrectEndpointAndIncludesPatToken() = runBlocking {
    val sampleResponse =
      """
      [
        {
          "id": "gist_123",
          "description": "Test Gist Description",
          "public": true,
          "html_url": "https://gist.github.com/gist_123",
          "url": "https://api.github.com/gists/gist_123",
          "created_at": "2026-08-01T00:00:00Z",
          "updated_at": "2026-08-01T00:00:00Z",
          "node_id": "node_123",
          "files": {
            "hello.kt": {
              "filename": "hello.kt",
              "type": "text/plain",
              "language": "Kotlin",
              "raw_url": "https://gist.githubusercontent.com/raw",
              "size": 25,
              "content": "fun main() {}"
            }
          },
          "owner": {
            "login": "octocat",
            "id": 1,
            "avatar_url": "https://github.com/images/error/octocat_happy.gif"
          }
        }
      ]
      """
        .trimIndent()

    val api = createTestApi(sampleResponse)
    val patToken = "token ghp_mockPatToken123456789"
    val result = api.getGists(authHeader = patToken, page = 1, perPage = 10)

    assertNotNull(lastCapturedRequest)
    assertEquals("GET", lastCapturedRequest?.method)
    assertTrue(lastCapturedRequest?.url.toString().startsWith("https://api.github.com/gists"))
    assertEquals("1", lastCapturedRequest?.url?.queryParameter("page"))
    assertEquals("10", lastCapturedRequest?.url?.queryParameter("per_page"))
    assertEquals(patToken, lastCapturedRequest?.header("Authorization"))

    assertEquals(1, result.size)
    assertEquals("gist_123", result[0].id)
    assertEquals("Test Gist Description", result[0].description)
  }

  @Test
  fun getGist_invokesSingleGistEndpointWithId() = runBlocking {
    val sampleResponse =
      """
      {
        "id": "gist_specific_999",
        "description": "Single Gist",
        "public": false,
        "html_url": "https://gist.github.com/gist_specific_999",
        "url": "https://api.github.com/gists/gist_specific_999",
        "created_at": "2026-08-01T00:00:00Z",
        "updated_at": "2026-08-01T00:00:00Z",
        "node_id": "node_999",
        "files": {},
        "owner": null
      }
      """
        .trimIndent()

    val api = createTestApi(sampleResponse)
    val patToken = "Bearer ghp_myPatSecret"
    val result = api.getGist(id = "gist_specific_999", authHeader = patToken)

    assertNotNull(lastCapturedRequest)
    assertEquals("GET", lastCapturedRequest?.method)
    assertEquals(
      "https://api.github.com/gists/gist_specific_999",
      lastCapturedRequest?.url.toString(),
    )
    assertEquals(patToken, lastCapturedRequest?.header("Authorization"))
    assertEquals("gist_specific_999", result.id)
    assertEquals("Single Gist", result.description)
  }

  @Test
  fun createGist_postsPayloadAndReturnsCreatedGist() = runBlocking {
    val sampleResponse =
      """
      {
        "id": "new_created_gist_111",
        "description": "Newly created snippet",
        "public": true,
        "html_url": "https://gist.github.com/new_created_gist_111",
        "url": "https://api.github.com/gists/new_created_gist_111",
        "created_at": "2026-08-01T12:00:00Z",
        "updated_at": "2026-08-01T12:00:00Z",
        "node_id": "node_111",
        "files": {
          "code.kt": {
            "filename": "code.kt",
            "type": "text/plain",
            "language": "Kotlin",
            "raw_url": "https://gist.github.com/raw/code.kt",
            "size": 15,
            "content": "val x = 42"
          }
        },
        "owner": null
      }
      """
        .trimIndent()

    val api = createTestApi(sampleResponse)
    val patToken = "Bearer ghp_createTokenSecret"
    val request =
      GistRequest(
        description = "Newly created snippet",
        isPublic = true,
        files = mapOf("code.kt" to GistFileRequest(content = "val x = 42")),
      )

    val response = api.createGist(request = request, authHeader = patToken)

    assertNotNull(lastCapturedRequest)
    assertEquals("POST", lastCapturedRequest?.method)
    assertEquals("https://api.github.com/gists", lastCapturedRequest?.url.toString())
    assertEquals(patToken, lastCapturedRequest?.header("Authorization"))
    assertEquals("new_created_gist_111", response.id)
    assertEquals("Newly created snippet", response.description)
  }

  @Test
  fun updateGist_patchesExistingGistWithPatHeader() = runBlocking {
    val sampleResponse =
      """
      {
        "id": "gist_to_update_222",
        "description": "Updated description",
        "public": false,
        "html_url": "https://gist.github.com/gist_to_update_222",
        "url": "https://api.github.com/gists/gist_to_update_222",
        "created_at": "2026-08-01T00:00:00Z",
        "updated_at": "2026-08-02T00:00:00Z",
        "node_id": "node_222",
        "files": {},
        "owner": null
      }
      """
        .trimIndent()

    val api = createTestApi(sampleResponse)
    val patToken = "Bearer ghp_updateToken"
    val request =
      GistRequest(
        description = "Updated description",
        isPublic = false,
        files = mapOf("patch.kt" to GistFileRequest(content = "val updated = true")),
      )

    val response =
      api.updateGist(id = "gist_to_update_222", request = request, authHeader = patToken)

    assertNotNull(lastCapturedRequest)
    assertEquals("PATCH", lastCapturedRequest?.method)
    assertEquals(
      "https://api.github.com/gists/gist_to_update_222",
      lastCapturedRequest?.url.toString(),
    )
    assertEquals(patToken, lastCapturedRequest?.header("Authorization"))
    assertEquals("gist_to_update_222", response.id)
    assertEquals("Updated description", response.description)
  }

  @Test
  fun deleteGist_sendsDeleteRequestWithPatHeader() = runBlocking {
    val api = createTestApi(responseBodyJson = "", responseCode = 204)
    val patToken = "Bearer ghp_deleteToken"

    val response = api.deleteGist(id = "gist_to_delete_333", authHeader = patToken)

    assertNotNull(lastCapturedRequest)
    assertEquals("DELETE", lastCapturedRequest?.method)
    assertEquals(
      "https://api.github.com/gists/gist_to_delete_333",
      lastCapturedRequest?.url.toString(),
    )
    assertEquals(patToken, lastCapturedRequest?.header("Authorization"))
    assertEquals(204, response.code())
  }
}

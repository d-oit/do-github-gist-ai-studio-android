package com.example.di

import android.content.Context
import com.example.data.remote.api.GistApiService
import com.example.data.remote.api.GitHubApiService
import com.example.data.remote.api.GitHubGistConditionalApiService
import com.example.data.remote.api.GithubGistApi
import com.example.data.remote.cache.EtagCacheStore
import com.example.data.remote.interceptor.ETagCacheControlNetworkInterceptor
import com.example.data.remote.interceptor.ETagConditionalCacheInterceptor
import com.example.data.remote.interceptor.GitHubAuthInterceptor
import com.example.data.remote.model.GitHubErrorResponse
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import java.io.File
import java.util.concurrent.TimeUnit
import okhttp3.Cache
import okhttp3.OkHttpClient
import okhttp3.ResponseBody
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.moshi.MoshiConverterFactory

object NetworkModule {
  const val GITHUB_API_BASE_URL = "https://api.github.com/"
  const val HTTP_CACHE_DIR_NAME = "github_http_cache"
  const val HTTP_CACHE_SIZE_BYTES = 10L * 1024L * 1024L // 10 MB
  private const val CONNECT_TIMEOUT_SECONDS = 15L
  private const val READ_TIMEOUT_SECONDS = 15L
  private const val WRITE_TIMEOUT_SECONDS = 15L

  fun provideMoshi(): Moshi {
    return Moshi.Builder()
      .add(com.example.data.remote.model.GistRequestAdapterFactory())
      .addLast(KotlinJsonAdapterFactory())
      .build()
  }

  fun provideMoshiConverterFactory(moshi: Moshi = provideMoshi()): MoshiConverterFactory {
    return MoshiConverterFactory.create(moshi)
  }

  fun parseGitHubError(
    errorBody: ResponseBody?,
    moshi: Moshi = provideMoshi(),
  ): GitHubErrorResponse? {
    val raw = runCatching { errorBody?.string() }.getOrNull()?.takeIf { it.isNotBlank() }
    if (raw == null) return null
    return runCatching { moshi.adapter(GitHubErrorResponse::class.java).fromJson(raw) }.getOrNull()
  }

  fun provideEtagCacheStore(context: Context): EtagCacheStore {
    return EtagCacheStore(context.applicationContext ?: context)
  }

  fun provideHttpCache(context: Context): Cache {
    val cacheDir = File(context.cacheDir, HTTP_CACHE_DIR_NAME)
    return Cache(cacheDir, HTTP_CACHE_SIZE_BYTES)
  }

  fun provideETagConditionalCacheInterceptor(
    etagCacheStore: EtagCacheStore,
  ): ETagConditionalCacheInterceptor {
    return ETagConditionalCacheInterceptor(etagCacheStore)
  }

  fun provideETagCacheControlNetworkInterceptor(): ETagCacheControlNetworkInterceptor {
    return ETagCacheControlNetworkInterceptor()
  }

  fun provideOkHttpClient(
    authInterceptor: GitHubAuthInterceptor,
    context: Context,
    etagCacheStore: EtagCacheStore = provideEtagCacheStore(context),
    cache: Cache = provideHttpCache(context),
  ): OkHttpClient {
    val logging = HttpLoggingInterceptor { message ->
      val sanitized = com.example.core.security.PrivacySanitizer.redact(message)
      android.util.Log.d("OkHttp", sanitized)
    }
      .apply {
        level =
          if (com.example.BuildConfig.DEBUG) {
            HttpLoggingInterceptor.Level.BASIC
          } else {
            HttpLoggingInterceptor.Level.NONE
          }
      }

    return OkHttpClient.Builder()
      .addInterceptor(authInterceptor)
      .addInterceptor(provideETagConditionalCacheInterceptor(etagCacheStore))
      .addInterceptor(logging)
      .addNetworkInterceptor(provideETagCacheControlNetworkInterceptor())
      .cache(cache)
      .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
      .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
      .writeTimeout(WRITE_TIMEOUT_SECONDS, TimeUnit.SECONDS)
      .build()
  }

  fun provideRetrofit(
    okHttpClient: OkHttpClient,
    moshi: Moshi,
    baseUrl: String = GITHUB_API_BASE_URL,
  ): Retrofit {
    return Retrofit.Builder()
      .baseUrl(baseUrl)
      .client(okHttpClient)
      .addConverterFactory(provideMoshiConverterFactory(moshi))
      .build()
  }

  fun provideGitHubApiService(retrofit: Retrofit): GitHubApiService {
    return retrofit.create(GitHubApiService::class.java)
  }

  fun provideGistApiService(retrofit: Retrofit): GistApiService {
    return retrofit.create(GistApiService::class.java)
  }

  fun provideGithubGistApi(retrofit: Retrofit): GithubGistApi {
    return retrofit.create(GithubGistApi::class.java)
  }

  fun provideGitHubGistConditionalApiService(retrofit: Retrofit): GitHubGistConditionalApiService {
    return retrofit.create(GitHubGistConditionalApiService::class.java)
  }
}

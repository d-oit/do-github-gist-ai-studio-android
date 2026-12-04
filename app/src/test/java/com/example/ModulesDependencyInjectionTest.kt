package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.pref.ConfigPrefs
import com.example.di.NetworkModule
import com.example.di.RepositoryModule
import com.example.di.StorageModule
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ModulesDependencyInjectionTest {

  @Test
  fun storageModule_providesDatabaseAndDao() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = StorageModule.provideAppDatabase(context)
    assertNotNull(database)

    val gistDao = StorageModule.provideGistDao(database)
    assertNotNull(gistDao)
  }

  @Test
  fun repositoryModule_providesGistRepositoryWithApiService() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = StorageModule.provideAppDatabase(context)
    val gistDao = StorageModule.provideGistDao(database)
    val configPrefs = ConfigPrefs(context)
    val fakeApiService = FakeGitHubApiService()

    val repo =
      RepositoryModule.provideGistRepository(
        gistDao = gistDao,
        apiService = fakeApiService,
        configPrefs = configPrefs,
      )

    assertNotNull(repo)
    assertNotNull(repo.gistDao)
    assertNotNull(repo.apiService)
  }

  @Test
  fun repositoryModule_providesGistRepositoryWithGithubGistApi() {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val database = StorageModule.provideAppDatabase(context)
    val gistDao = StorageModule.provideGistDao(database)
    val configPrefs = ConfigPrefs(context)
    val moshi = NetworkModule.provideMoshi()
    val okHttpClient = okhttp3.OkHttpClient.Builder().build()
    val retrofit = NetworkModule.provideRetrofit(okHttpClient, moshi)
    val gistApi = NetworkModule.provideGithubGistApi(retrofit)

    val repo =
      RepositoryModule.provideGistRepository(
        gistDao = gistDao,
        githubGistApi = gistApi,
        configPrefs = configPrefs,
      )

    assertNotNull(repo)
    assertNotNull(repo.githubGistApi)
  }

  @Test
  fun networkModule_providesGitHubGistConditionalApiService() {
    val moshi = NetworkModule.provideMoshi()
    val okHttpClient = okhttp3.OkHttpClient.Builder().build()
    val retrofit = NetworkModule.provideRetrofit(okHttpClient, moshi)
    val conditionalApiService = NetworkModule.provideGitHubGistConditionalApiService(retrofit)
    assertNotNull(conditionalApiService)
  }

  @Test
  fun networkModule_providesMoshiConverterAndAllRetrofitServices() {
    val moshi = NetworkModule.provideMoshi()
    val converterFactory = NetworkModule.provideMoshiConverterFactory(moshi)
    assertNotNull(converterFactory)

    val okHttpClient = okhttp3.OkHttpClient.Builder().build()
    val retrofit = NetworkModule.provideRetrofit(okHttpClient, moshi)
    assertNotNull(NetworkModule.provideGitHubApiService(retrofit))
    assertNotNull(NetworkModule.provideGistApiService(retrofit))
    assertNotNull(NetworkModule.provideGithubGistApi(retrofit))
  }
}

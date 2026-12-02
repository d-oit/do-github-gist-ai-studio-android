package com.example.di

import com.example.core.security.GistContentEncryptor
import com.example.data.local.dao.GistDao
import com.example.data.local.dao.SearchHistoryDao
import com.example.data.local.dao.SyncHistoryDao
import com.example.data.local.pref.ConfigPrefs
import com.example.data.remote.api.GitHubApiService
import com.example.data.remote.api.GithubGistApi
import com.example.data.repository.GistRepository

/**
 * Dependency provider module providing repository instances across the application, facilitating
 * decoupled testing, mocking, and dependency management.
 */
object RepositoryModule {

  fun provideGistRepository(
    gistDao: GistDao,
    apiService: GitHubApiService,
    configPrefs: ConfigPrefs,
    searchHistoryDao: SearchHistoryDao? = null,
    contentEncryptor: GistContentEncryptor? = null,
    syncHistoryDao: SyncHistoryDao? = null,
  ): GistRepository {
    return GistRepository(
      gistDao = gistDao,
      apiService = apiService,
      configPrefs = configPrefs,
      searchHistoryDao = searchHistoryDao,
      contentEncryptor = contentEncryptor,
      syncHistoryDao = syncHistoryDao,
    )
  }

  fun provideGistRepository(
    gistDao: GistDao,
    githubGistApi: GithubGistApi,
    configPrefs: ConfigPrefs,
    searchHistoryDao: SearchHistoryDao? = null,
    contentEncryptor: GistContentEncryptor? = null,
    syncHistoryDao: SyncHistoryDao? = null,
  ): GistRepository {
    return GistRepository(
      gistDao = gistDao,
      apiService = com.example.data.remote.api.GithubGistApiAdapter(githubGistApi),
      configPrefs = configPrefs,
      searchHistoryDao = searchHistoryDao,
      contentEncryptor = contentEncryptor,
      syncHistoryDao = syncHistoryDao,
    )
  }
}

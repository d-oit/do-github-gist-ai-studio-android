package com.example.data.local.pref

import android.content.Context
import android.util.Log
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.example.data.remote.api.GitHubPagination
import com.example.data.sync.GistSyncWorker
import com.squareup.moshi.Moshi
import com.squareup.moshi.kotlin.reflect.KotlinJsonAdapterFactory
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class DraftFile(val filename: String, val content: String)

data class AutoSavedDraft(
  val editingGistId: String?,
  val description: String,
  val files: List<DraftFile>,
  val isPublic: Boolean,
  val isPinned: Boolean,
  val tags: List<String>,
  val timestamp: Long,
)

class ConfigPrefs(private val context: Context) {
  private val prefs = context.getSharedPreferences("gist_config_prefs", Context.MODE_PRIVATE)

  private val _offlineOnlyFlow = MutableStateFlow(prefs.getBoolean(KEY_OFFLINE_ONLY_MODE, false))
  val offlineOnlyFlow: StateFlow<Boolean> = _offlineOnlyFlow.asStateFlow()

  private val _periodicSyncEnabledFlow =
    MutableStateFlow(prefs.getBoolean(KEY_PERIODIC_SYNC_ENABLED, true))
  val periodicSyncEnabledFlow: StateFlow<Boolean> = _periodicSyncEnabledFlow.asStateFlow()

  private val _periodicSyncIntervalMinutesFlow =
    MutableStateFlow(
      GistSyncWorker.sanitizePeriodicIntervalMinutes(
        prefs.getLong(
          KEY_PERIODIC_SYNC_INTERVAL_MINUTES,
          GistSyncWorker.DEFAULT_PERIODIC_INTERVAL_MINUTES,
        ),
      ),
    )
  val periodicSyncIntervalMinutesFlow: StateFlow<Long> =
    _periodicSyncIntervalMinutesFlow.asStateFlow()

  private val _wifiOnlySyncFlow = MutableStateFlow(prefs.getBoolean(KEY_WIFI_ONLY_SYNC, false))
  val wifiOnlySyncFlow: StateFlow<Boolean> = _wifiOnlySyncFlow.asStateFlow()

  private val masterKey by lazy {
    try {
      MasterKey.Builder(context).setKeyScheme(MasterKey.KeyScheme.AES256_GCM).build()
    } catch (e: Exception) {
      Log.e("ConfigPrefs", "Failed to create master key", e)
      null
    }
  }

  private val securePrefs by lazy {
    try {
      val mKey = masterKey
      if (mKey != null) {
        EncryptedSharedPreferences.create(
          context,
          "secure_gist_config_prefs",
          mKey,
          EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
          EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
      } else {
        null
      }
    } catch (e: Exception) {
      Log.e("ConfigPrefs", "Failed to initialize EncryptedSharedPreferences, falling back", e)
      null
    }
  }

  private fun getSecureString(key: String, defaultValue: String = ""): String {
    val sp = securePrefs
    return if (sp != null) {
      sp.getString(key, defaultValue) ?: defaultValue
    } else {
      prefs.getString(key, defaultValue) ?: defaultValue
    }
  }

  private fun setSecureString(key: String, value: String) {
    val sp = securePrefs
    if (sp != null) {
      sp.edit().putString(key, value).apply()
    } else {
      prefs.edit().putString(key, value).apply()
    }
  }

  private fun getSecureInt(key: String, defaultValue: Int = 0): Int {
    val sp = securePrefs
    return if (sp != null) {
      sp.getInt(key, defaultValue)
    } else {
      prefs.getInt(key, defaultValue)
    }
  }

  private fun setSecureInt(key: String, value: Int) {
    val sp = securePrefs
    if (sp != null) {
      sp.edit().putInt(key, value).apply()
    } else {
      prefs.edit().putInt(key, value).apply()
    }
  }

  private fun containsSecureKey(key: String): Boolean {
    val sp = securePrefs
    return if (sp != null) {
      sp.contains(key)
    } else {
      prefs.contains(key)
    }
  }

  var overrideToken: String? = null

  fun getGithubToken(): String {
    val ot = overrideToken
    if (ot != null) {
      return ot
    }
    if (containsSecureKey("github_token")) {
      return getSecureString("github_token", "")
    }
    val savedPlain = prefs.getString("github_token", null)
    if (savedPlain != null) {
      setGithubToken(savedPlain)
      prefs.edit().remove("github_token").apply()
      return savedPlain
    }
    val configPat =
      try {
        com.example.BuildConfig.GITHUB_PAT
      } catch (e: Exception) {
        ""
      }
    if (configPat.isNotEmpty() && configPat != "YOUR_GITHUB_PERSONAL_ACCESS_TOKEN_HERE") {
      return configPat
    }
    return ""
  }

  fun setGithubToken(token: String) {
    overrideToken = null
    setSecureString("github_token", token)
  }

  fun getOwnerLogin(): String {
    val savedSecure = getSecureString("owner_login", "")
    if (savedSecure.isNotEmpty()) {
      return savedSecure
    }
    val savedPlain = prefs.getString("owner_login", "") ?: ""
    if (savedPlain.isNotEmpty() && savedPlain != "anonymous") {
      setOwnerLogin(savedPlain)
      prefs.edit().remove("owner_login").apply()
      return savedPlain
    }
    return "anonymous"
  }

  fun setOwnerLogin(login: String) {
    setSecureString("owner_login", login)
  }

  fun getOwnerAvatarUrl(): String {
    val savedSecure = getSecureString("owner_avatar_url", "")
    if (savedSecure.isNotEmpty()) {
      return savedSecure
    }
    val savedPlain = prefs.getString("owner_avatar_url", "") ?: ""
    if (savedPlain.isNotEmpty()) {
      setOwnerAvatarUrl(savedPlain)
      prefs.edit().remove("owner_avatar_url").apply()
      return savedPlain
    }
    return ""
  }

  fun setOwnerAvatarUrl(url: String) {
    setSecureString("owner_avatar_url", url)
  }

  fun getOwnerId(): Int {
    val savedSecure = getSecureInt("owner_id", -1)
    if (savedSecure != -1) {
      return savedSecure
    }
    val savedPlain = prefs.getInt("owner_id", -1)
    if (savedPlain != -1) {
      setOwnerId(savedPlain)
      prefs.edit().remove("owner_id").apply()
      return savedPlain
    }
    return 0
  }

  fun setOwnerId(id: Int) {
    setSecureInt("owner_id", id)
  }

  fun getTheme(): String {
    return prefs.getString("app_theme", "light") ?: "light"
  }

  fun setTheme(theme: String) {
    prefs.edit().putString("app_theme", theme).apply()
  }

  fun getLastSyncError(): String? {
    val err = prefs.getString("last_sync_error", null)
    return if (err.isNullOrBlank()) null else err
  }

  fun setLastSyncError(error: String?) {
    prefs.edit().putString("last_sync_error", error).apply()
  }

  fun getLastSyncTime(): Long {
    return prefs.getLong("last_sync_time", 0L)
  }

  fun setLastSyncTime(time: Long) {
    prefs.edit().putLong("last_sync_time", time).apply()
  }

  fun isOfflineOnly(): Boolean {
    return prefs.getBoolean(KEY_OFFLINE_ONLY_MODE, false)
  }

  fun setOfflineOnly(offlineOnly: Boolean) {
    prefs.edit().putBoolean(KEY_OFFLINE_ONLY_MODE, offlineOnly).apply()
    _offlineOnlyFlow.value = offlineOnly
  }

  fun isPeriodicSyncEnabled(): Boolean {
    return prefs.getBoolean(KEY_PERIODIC_SYNC_ENABLED, true)
  }

  fun setPeriodicSyncEnabled(enabled: Boolean) {
    prefs.edit().putBoolean(KEY_PERIODIC_SYNC_ENABLED, enabled).apply()
    _periodicSyncEnabledFlow.value = enabled
  }

  fun getPeriodicSyncIntervalMinutes(): Long {
    val stored =
      prefs.getLong(
        KEY_PERIODIC_SYNC_INTERVAL_MINUTES,
        GistSyncWorker.DEFAULT_PERIODIC_INTERVAL_MINUTES,
      )
    return GistSyncWorker.sanitizePeriodicIntervalMinutes(stored)
  }

  fun setPeriodicSyncIntervalMinutes(intervalMinutes: Long) {
    val sanitized = GistSyncWorker.sanitizePeriodicIntervalMinutes(intervalMinutes)
    prefs.edit().putLong(KEY_PERIODIC_SYNC_INTERVAL_MINUTES, sanitized).apply()
    _periodicSyncIntervalMinutesFlow.value = sanitized
  }

  fun isWifiOnlySyncEnabled(): Boolean {
    return prefs.getBoolean(KEY_WIFI_ONLY_SYNC, false)
  }

  fun setWifiOnlySyncEnabled(wifiOnly: Boolean) {
    prefs.edit().putBoolean(KEY_WIFI_ONLY_SYNC, wifiOnly).apply()
    _wifiOnlySyncFlow.value = wifiOnly
  }

  fun getGistsListEtag(): String? {
    val etag = prefs.getString(KEY_GISTS_LIST_ETAG, null)
    return if (etag.isNullOrBlank()) null else etag
  }

  fun setGistsListEtag(etag: String?) {
    prefs.edit().putString(KEY_GISTS_LIST_ETAG, etag).apply()
  }

  fun getResourceEtag(resourceKey: String): String? {
    val etag = prefs.getString("$PREFIX_RESOURCE_ETAG$resourceKey", null)
    return if (etag.isNullOrBlank()) null else etag
  }

  fun setResourceEtag(resourceKey: String, etag: String?) {
    val editor = prefs.edit()
    val fullKey = "$PREFIX_RESOURCE_ETAG$resourceKey"
    if (etag.isNullOrBlank()) {
      editor.remove(fullKey)
    } else {
      editor.putString(fullKey, etag)
    }
    editor.apply()
  }

  fun clearAllEtags() {
    val editor = prefs.edit()
    editor.remove(KEY_GISTS_LIST_ETAG)
    prefs.all.keys
      .filter { key ->
        key.startsWith(PREFIX_RESOURCE_ETAG) || key.startsWith(PREFIX_PAGE_HAS_MORE)
      }
      .forEach { key -> editor.remove(key) }
    editor.apply()
  }

  fun getGistsPerPage(): Int {
    val stored = prefs.getInt(KEY_GISTS_PER_PAGE, GitHubPagination.DEFAULT_PER_PAGE)
    return GitHubPagination.sanitizePerPage(stored)
  }

  fun setGistsPerPage(perPage: Int) {
    val sanitized = GitHubPagination.sanitizePerPage(perPage)
    prefs.edit().putInt(KEY_GISTS_PER_PAGE, sanitized).apply()
  }

  fun getPageHasMore(page: Int, perPage: Int): Boolean? {
    val key = "$PREFIX_PAGE_HAS_MORE${page}_$perPage"
    return if (prefs.contains(key)) prefs.getBoolean(key, false) else null
  }

  fun setPageHasMore(page: Int, perPage: Int, hasMore: Boolean) {
    val key = "$PREFIX_PAGE_HAS_MORE${page}_$perPage"
    prefs.edit().putBoolean(key, hasMore).apply()
  }

  fun clear() {
    prefs.edit().clear().apply()
    try {
      securePrefs?.edit()?.clear()?.apply()
    } catch (e: Exception) {
      Log.e("ConfigPrefs", "Failed to clear secure preferences", e)
    }
    overrideToken = ""
    _offlineOnlyFlow.value = false
    _periodicSyncEnabledFlow.value = true
    _periodicSyncIntervalMinutesFlow.value = GistSyncWorker.DEFAULT_PERIODIC_INTERVAL_MINUTES
    _wifiOnlySyncFlow.value = false
  }

  private val draftMoshi by lazy { Moshi.Builder().addLast(KotlinJsonAdapterFactory()).build() }

  fun saveAutoSavedDraft(draft: AutoSavedDraft) {
    val key = "autosave_draft_" + (draft.editingGistId ?: "new")
    val adapter = draftMoshi.adapter(AutoSavedDraft::class.java)
    val json = adapter.toJson(draft)
    prefs.edit().putString(key, json).apply()
  }

  fun getAutoSavedDraft(editingGistId: String?): AutoSavedDraft? {
    val key = "autosave_draft_" + (editingGistId ?: "new")
    val json = prefs.getString(key, null) ?: return null
    return try {
      val adapter = draftMoshi.adapter(AutoSavedDraft::class.java)
      adapter.fromJson(json)
    } catch (e: Exception) {
      Log.e("ConfigPrefs", "Failed to parse auto-saved draft", e)
      null
    }
  }

  fun clearAutoSavedDraft(editingGistId: String?) {
    val key = "autosave_draft_" + (editingGistId ?: "new")
    prefs.edit().remove(key).apply()
  }

  companion object {
    private const val KEY_OFFLINE_ONLY_MODE = "offline_only_mode"
    private const val KEY_PERIODIC_SYNC_ENABLED = "periodic_sync_enabled"
    private const val KEY_PERIODIC_SYNC_INTERVAL_MINUTES = "periodic_sync_interval_minutes"
    private const val KEY_WIFI_ONLY_SYNC = "wifi_only_sync_enabled"
    private const val KEY_GISTS_LIST_ETAG = "gists_list_etag"
    private const val PREFIX_RESOURCE_ETAG = "etag_"
    private const val KEY_GISTS_PER_PAGE = "gists_per_page"
    private const val PREFIX_PAGE_HAS_MORE = "page_has_more_"
  }
}

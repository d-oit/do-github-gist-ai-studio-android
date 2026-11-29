package com.example.ui.viewmodel

import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.launch

fun GistViewModel.toggleOfflineOnly() {
  val newValue = !_isOfflineOnly.value
  _isOfflineOnly.value = newValue
  configPrefs.setOfflineOnly(newValue)
  if (newValue) {
    _statusMessage.value = "Offline-Only mode enabled. Network sync paused."
  } else {
    _statusMessage.value = "Offline-Only mode disabled. Network sync resumed."
  }
}

fun GistViewModel.setOfflineOnly(offlineOnly: Boolean) {
  if (_isOfflineOnly.value != offlineOnly) {
    _isOfflineOnly.value = offlineOnly
    configPrefs.setOfflineOnly(offlineOnly)
    if (offlineOnly) {
      _statusMessage.value = "Offline-Only mode enabled. Network sync paused."
    } else {
      _statusMessage.value = "Offline-Only mode disabled. Network sync resumed."
    }
  }
}

fun GistViewModel.updateToken(value: String) {
  _token.value = value
  _tokenVerificationState.value = TokenVerificationState.Idle
}

fun GistViewModel.updateOwnerLogin(value: String) {
  _ownerLogin.value = value
}

fun GistViewModel.updateOwnerAvatar(value: String) {
  _ownerAvatar.value = value
}

fun GistViewModel.validateAndFetchProfile() {
  val tokenVal = _token.value.trim()
  if (tokenVal.isEmpty()) {
    _errorMessage.value = "Please enter a GitHub Personal Access Token"
    _tokenVerificationState.value =
      TokenVerificationState.Error("Please enter a GitHub Personal Access Token")
    return
  }
  viewModelScope.launch {
    _isFetchingProfile.value = true
    _tokenVerificationState.value = TokenVerificationState.Verifying
    clearMessages()
    val oldToken = configPrefs.getGithubToken()
    configPrefs.setGithubToken(tokenVal)

    val result = repository.fetchUserProfile()
    result
      .onSuccess { profile ->
        val login = profile.login ?: "anonymous"
        val avatar = profile.avatarUrl ?: ""
        _ownerLogin.value = login
        _ownerAvatar.value = avatar
        configPrefs.setGithubToken(tokenVal)
        if (oldToken != tokenVal) {
          repository.clearAllCachedEtagsAndHttpCache()
        }
        configPrefs.setOwnerLogin(login)
        configPrefs.setOwnerAvatarUrl(avatar)
        profile.id?.let { configPrefs.setOwnerId(it) }
        _tokenVerificationState.value = TokenVerificationState.Success
        _statusMessage.value = "Token Verified & Saved Successfully! Connected as @${profile.login}"
      }
      .onFailure { error ->
        configPrefs.setGithubToken(oldToken)
        val errorMsg =
          "Verification failed: ${error.localizedMessage ?: "Check your token or connection"}"
        _tokenVerificationState.value = TokenVerificationState.Error(errorMsg)
        _errorMessage.value = errorMsg
      }
    _isFetchingProfile.value = false
  }
}

fun GistViewModel.saveConfig() {
  configPrefs.setGithubToken(_token.value)
  configPrefs.setOwnerLogin(_ownerLogin.value)
  configPrefs.setOwnerAvatarUrl(_ownerAvatar.value)
  _statusMessage.value = "Configuration saved successfully"
}

fun GistViewModel.clearConfig() {
  configPrefs.clear()
  _token.value = ""
  _ownerLogin.value = "anonymous"
  _ownerAvatar.value = ""
  _appTheme.value = "light"
  _tokenVerificationState.value = TokenVerificationState.Idle
  _statusMessage.value = "Configuration cleared"
  viewModelScope.launch {
    try {
      repository.clearAllLocalData()
    } catch (e: Exception) {
      // Log or handle any error if database clearing fails
    }
  }
}

fun GistViewModel.updateAppTheme(theme: String) {
  configPrefs.setTheme(theme)
  _appTheme.value = theme
}

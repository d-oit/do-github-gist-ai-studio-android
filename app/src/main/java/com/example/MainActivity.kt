package com.example

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.getValue
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.core.firebase.configureAppCheck
import com.example.core.intent.IncomingIntentHandler
import com.example.ui.screens.GistHubAppScreen
import com.example.ui.theme.MyApplicationTheme
import com.example.ui.viewmodel.GistViewModel
import com.example.ui.viewmodel.GistViewModelFactory

class MainActivity : ComponentActivity() {

  private val viewModel: GistViewModel by viewModels {
    val app = applicationContext as DoGistHubApp
    GistViewModelFactory(
      app.repository,
      app.configPrefs,
      app.appConfiguration,
      app.networkConnectivityMonitor,
    )
  }

  override fun onCreate(savedInstanceState: Bundle?) {
    super.onCreate(savedInstanceState)
    configureAppCheck(this, intent)
    enableEdgeToEdge()

    if (savedInstanceState == null) {
      dispatchIncomingIntent(intent)
    }

    setContent {
      val appTheme by viewModel.appTheme.collectAsStateWithLifecycle()
      MyApplicationTheme(themeMode = appTheme) { GistHubAppScreen(viewModel) }
    }
  }

  override fun onNewIntent(intent: Intent) {
    super.onNewIntent(intent)
    setIntent(intent)
    dispatchIncomingIntent(intent)
  }

  private fun dispatchIncomingIntent(intent: Intent?) {
    val action = IncomingIntentHandler.parse(intent) ?: return
    viewModel.handleIncomingAction(action)
  }
}

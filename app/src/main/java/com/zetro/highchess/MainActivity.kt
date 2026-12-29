package com.zetro.highchess

import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.core.HighChessTheme
import com.zetro.highchess.core.LocalBoardPalette
import com.zetro.highchess.core.boardPalette
import com.zetro.highchess.ui.AppRoot

class MainActivity : ComponentActivity() {
    private lateinit var app: App

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        app = application as App
        handleIntent(intent)
        setContent {
            val pluginOverrides by app.plugins.themeOverrides.collectAsState()
            val customTheme by app.prefs.customTheme.collectAsState()
            val overrides = pluginOverrides + customTheme
            val boardTheme by app.prefs.boardTheme.collectAsState()
            val themeMode by app.prefs.themeMode.collectAsState()
            val fontKey by app.prefs.fontKey.collectAsState()
            val systemDark = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) == Configuration.UI_MODE_NIGHT_YES
            val dark = when (themeMode) {
                "light" -> false
                "dark", "amoled" -> true
                else -> systemDark
            }
            HighChessColors.apply(dark = dark, amoled = themeMode == "amoled", overrides = overrides, font = fontKey)
            val palette = boardPalette(boardTheme, overrides)
            HighChessTheme(overrides) {
                CompositionLocalProvider(LocalBoardPalette provides palette) {
                    AppRoot(app)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val data = intent?.data ?: return
        if (data.scheme.equals("com.zetro.highchess", ignoreCase = true) && data.host.equals("oauth-callback", ignoreCase = true)) {
            app.auth.handleCallback(data)
        }
    }

    override fun onResume() {
        super.onResume()
        app.plugins.dispatch("app.resume", emptyMap<String, Any?>())
    }

    override fun onPause() {
        super.onPause()
        app.plugins.dispatch("app.pause", emptyMap<String, Any?>())
    }
}

package com.zetro.highchess.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow

class Prefs(context: Context) {
    private val appContext = context.applicationContext
    private val sp = appContext.getSharedPreferences("highchess", Context.MODE_PRIVATE)
    private val secure = SecureStore(appContext)

    init {
        // Миграция токена и PKCE-данных из открытых SharedPreferences в шифрованное хранилище.
        sp.getString("token", null)?.let {
            if (secure.get(KEY_TOKEN) == null) secure.put(KEY_TOKEN, it)
            sp.edit().remove("token").apply()
        }
        sp.getString("oauth_verifier", null)?.let {
            if (secure.get(KEY_VERIFIER) == null) secure.put(KEY_VERIFIER, it)
            sp.edit().remove("oauth_verifier").apply()
        }
        sp.getString("oauth_state", null)?.let {
            if (secure.get(KEY_STATE) == null) secure.put(KEY_STATE, it)
            sp.edit().remove("oauth_state").apply()
        }
    }

    var token: String?
        get() = secure.get(KEY_TOKEN)
        set(value) = secure.put(KEY_TOKEN, value)

    var oauthVerifier: String?
        get() = secure.get(KEY_VERIFIER)
        set(value) = secure.put(KEY_VERIFIER, value)

    var oauthState: String?
        get() = secure.get(KEY_STATE)
        set(value) = secure.put(KEY_STATE, value)

    var tokenScopes: String
        get() = sp.getString("token_scopes", "") ?: ""
        set(value) = sp.edit().putString("token_scopes", value).apply()

    var activeGameId: String?
        get() = sp.getString("active_game", null)?.takeIf { it.isNotBlank() }
        set(value) = sp.edit().putString("active_game", value).apply()

    var accountJson: String?
        get() = sp.getString("account", null)
        set(value) = sp.edit().putString("account", value).apply()

    val soundOn = MutableStateFlow(sp.getBoolean("sound", true))
    val boardTheme = MutableStateFlow(sp.getString("board_theme", "brown") ?: "brown")
    val showCoords = MutableStateFlow(sp.getBoolean("coords", true))
    val ratedDefault = MutableStateFlow(sp.getBoolean("rated_default", true))
    val pluginMaster = MutableStateFlow(sp.getBoolean("plugins_master", true))
    val puzzleSolved = MutableStateFlow(sp.getInt("puzzle_solved", 0))
    val puzzleFailed = MutableStateFlow(sp.getInt("puzzle_failed", 0))
    val themeOverrides = MutableStateFlow<Map<String, String>>(emptyMap())

    fun setSound(v: Boolean) {
        soundOn.value = v
        sp.edit().putBoolean("sound", v).apply()
    }

    fun setBoardTheme(v: String) {
        boardTheme.value = v
        sp.edit().putString("board_theme", v).apply()
    }

    fun setShowCoords(v: Boolean) {
        showCoords.value = v
        sp.edit().putBoolean("coords", v).apply()
    }

    fun setRatedDefault(v: Boolean) {
        ratedDefault.value = v
        sp.edit().putBoolean("rated_default", v).apply()
    }

    fun setPluginMaster(v: Boolean) {
        pluginMaster.value = v
        sp.edit().putBoolean("plugins_master", v).apply()
    }

    fun incPuzzleSolved() {
        val v = puzzleSolved.value + 1
        puzzleSolved.value = v
        sp.edit().putInt("puzzle_solved", v).apply()
    }

    fun incPuzzleFailed() {
        val v = puzzleFailed.value + 1
        puzzleFailed.value = v
        sp.edit().putInt("puzzle_failed", v).apply()
    }

    companion object {
        private const val KEY_TOKEN = "lichess_token"
        private const val KEY_VERIFIER = "pkce_verifier"
        private const val KEY_STATE = "oauth_state"
    }
}

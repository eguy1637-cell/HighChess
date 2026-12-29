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

    // Движок Stockfish
    val engineSkill = MutableStateFlow(sp.getInt("engine_skill", 5))
    val engineDepth = MutableStateFlow(sp.getInt("engine_depth", 14))
    val engineMovetimeMs = MutableStateFlow(sp.getInt("engine_movetime", 0))
    val engineThreads = MutableStateFlow(sp.getInt("engine_threads", 1))
    val engineHash = MutableStateFlow(sp.getInt("engine_hash", 32))
    val localColor = MutableStateFlow(sp.getString("local_color", "white") ?: "white")

    // Анализ
    val analysisDepth = MutableStateFlow(sp.getInt("analysis_depth", 14))
    val analysisMultiPv = MutableStateFlow(sp.getInt("analysis_multipv", 3))
    val analysisInacc = MutableStateFlow(sp.getInt("analysis_inacc", 50))
    val analysisMistake = MutableStateFlow(sp.getInt("analysis_mistake", 100))
    val analysisBlunder = MutableStateFlow(sp.getInt("analysis_blunder", 250))

    val soundVolume = MutableStateFlow(sp.getInt("sound_volume", 75))
    val pieceSet = MutableStateFlow(sp.getString("piece_set", "classic") ?: "classic")
    val showAnimations = MutableStateFlow(sp.getBoolean("animations", true))
    val themeMode = MutableStateFlow(sp.getString("theme_mode", "dark") ?: "dark")
    val fontKey = MutableStateFlow(sp.getString("font_key", "sans") ?: "sans")
    val boardTexture = MutableStateFlow(sp.getString("board_texture", "none") ?: "none")

    fun setThemeMode(v: String) { themeMode.value = v; sp.edit().putString("theme_mode", v).apply() }
    fun setFontKey(v: String) { fontKey.value = v; sp.edit().putString("font_key", v).apply() }
    fun setBoardTexture(v: String) { boardTexture.value = v; sp.edit().putString("board_texture", v).apply() }

    val learnDone = MutableStateFlow(sp.getStringSet("learn_done", emptySet())?.toSet() ?: emptySet())
    val learnLast = MutableStateFlow(sp.getString("learn_last", null))

    fun markLessonDone(id: String) {
        learnDone.value = learnDone.value + id
        learnLast.value = id
        sp.edit().putStringSet("learn_done", learnDone.value).putString("learn_last", id).apply()
    }

    fun setLearnLast(id: String) {
        learnLast.value = id
        sp.edit().putString("learn_last", id).apply()
    }

    var localGameJson: String?
        get() = sp.getString("local_game", null)
        set(value) = sp.edit().putString("local_game", value).apply()

    fun setSoundVolume(v: Int) { val c = v.coerceIn(0, 100); soundVolume.value = c; sp.edit().putInt("sound_volume", c).apply() }
    fun setPieceSet(v: String) { pieceSet.value = v; sp.edit().putString("piece_set", v).apply() }
    fun setAnimations(v: Boolean) { showAnimations.value = v; sp.edit().putBoolean("animations", v).apply() }

    fun setEngineSkill(v: Int) { val c = v.coerceIn(0, 20); engineSkill.value = c; sp.edit().putInt("engine_skill", c).apply() }
    fun setEngineDepth(v: Int) { val c = v.coerceIn(1, 30); engineDepth.value = c; sp.edit().putInt("engine_depth", c).apply() }
    fun setEngineMovetime(v: Int) { val c = v.coerceIn(0, 15000); engineMovetimeMs.value = c; sp.edit().putInt("engine_movetime", c).apply() }
    fun setEngineThreads(v: Int) { val c = v.coerceIn(1, 8); engineThreads.value = c; sp.edit().putInt("engine_threads", c).apply() }
    fun setEngineHash(v: Int) { val c = v.coerceIn(16, 512); engineHash.value = c; sp.edit().putInt("engine_hash", c).apply() }
    fun setLocalColor(v: String) { localColor.value = v; sp.edit().putString("local_color", v).apply() }
    fun setAnalysisDepth(v: Int) { val c = v.coerceIn(6, 24); analysisDepth.value = c; sp.edit().putInt("analysis_depth", c).apply() }
    fun setAnalysisMultiPv(v: Int) { val c = v.coerceIn(1, 5); analysisMultiPv.value = c; sp.edit().putInt("analysis_multipv", c).apply() }
    fun setAnalysisThresholds(inacc: Int, mistake: Int, blunder: Int) {
        val a = inacc.coerceIn(10, 300); val b = mistake.coerceIn(a + 10, 600); val c = blunder.coerceIn(b + 10, 1500)
        analysisInacc.value = a; analysisMistake.value = b; analysisBlunder.value = c
        sp.edit().putInt("analysis_inacc", a).putInt("analysis_mistake", b).putInt("analysis_blunder", c).apply()
    }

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

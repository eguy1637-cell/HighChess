package com.zetro.highchess.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import org.json.JSONObject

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
    val premoveEnabled = MutableStateFlow(sp.getBoolean("premove_enabled", true))

    var storeUrl: String
        get() = sp.getString("store_url", null)?.takeIf { it.isNotBlank() } ?: DEFAULT_STORE_URL
        set(value) = sp.edit().putString("store_url", value.trim()).apply()
    val puzzleSolved = MutableStateFlow(sp.getInt("puzzle_solved", 0))
    val puzzleFailed = MutableStateFlow(sp.getInt("puzzle_failed", 0))
    val themeOverrides = MutableStateFlow<Map<String, String>>(emptyMap())
    val customTheme = MutableStateFlow(loadCustomTheme())

    private fun loadCustomTheme(): Map<String, String> {
        val out = linkedMapOf<String, String>()
        runCatching {
            val o = JSONObject(sp.getString("custom_theme", "{}") ?: "{}")
            val keys = o.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = o.optString(k, "")
                if (v.isNotBlank()) out[k] = v
            }
        }
        return out
    }

    /** Сохраняет пользовательскую тему (набор цветов); некорректные значения отбрасываются. */
    fun setCustomTheme(colors: Map<String, String>) {
        val clean = linkedMapOf<String, String>()
        for ((k, v) in colors) {
            val t = v.trim()
            if (t.isNotEmpty() && Regex("^#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$").matches(t)) {
                clean[k] = if (t.startsWith("#")) t else "#$t"
            }
        }
        customTheme.value = clean
        val o = JSONObject()
        for ((k, v) in clean) o.put(k, v)
        sp.edit().putString("custom_theme", o.toString()).apply()
    }

    fun clearCustomTheme() {
        customTheme.value = emptyMap()
        sp.edit().remove("custom_theme").apply()
    }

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
    val analysisStyle = MutableStateFlow(sp.getString("analysis_style", "balanced") ?: "balanced")
    val puzzleDifficulty = MutableStateFlow(sp.getString("puzzle_difficulty", "normal") ?: "normal")
    val puzzleHintsUsed = MutableStateFlow(sp.getInt("puzzle_hints", 0))
    val puzzleBestStreak = MutableStateFlow(sp.getInt("puzzle_best_streak", 0))
    val puzzleStreak = MutableStateFlow(sp.getInt("puzzle_streak", 0))
    val puzzleHistory = MutableStateFlow(sp.getString("puzzle_history", "[]") ?: "[]")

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

    fun setPremoveEnabled(v: Boolean) {
        premoveEnabled.value = v
        sp.edit().putBoolean("premove_enabled", v).apply()
    }

    fun setPuzzleDifficulty(v: String) {
        puzzleDifficulty.value = v
        sp.edit().putString("puzzle_difficulty", v).apply()
    }

    fun incPuzzleHint() {
        val v = puzzleHintsUsed.value + 1
        puzzleHintsUsed.value = v
        sp.edit().putInt("puzzle_hints", v).apply()
    }

    /** Записывает результат задачи в локальную историю (до 100 последних). */
    fun recordPuzzleResult(id: String, solved: Boolean, theme: String?) {
        val arr = runCatching { org.json.JSONArray(puzzleHistory.value) }.getOrElse { org.json.JSONArray() }
        val o = JSONObject()
        o.put("id", id)
        o.put("solved", solved)
        o.put("theme", theme ?: "")
        o.put("ts", System.currentTimeMillis())
        arr.put(o)
        val trimmed = org.json.JSONArray()
        val start = maxOf(0, arr.length() - 100)
        for (i in start until arr.length()) trimmed.put(arr.get(i))
        puzzleHistory.value = trimmed.toString()
        sp.edit().putString("puzzle_history", trimmed.toString()).apply()
        if (solved) {
            val st = puzzleStreak.value + 1
            puzzleStreak.value = st
            sp.edit().putInt("puzzle_streak", st).apply()
            if (st > puzzleBestStreak.value) {
                puzzleBestStreak.value = st
                sp.edit().putInt("puzzle_best_streak", st).apply()
            }
        } else {
            puzzleStreak.value = 0
            sp.edit().putInt("puzzle_streak", 0).apply()
        }
    }

    fun setAnalysisStyle(style: String) {
        analysisStyle.value = style
        sp.edit().putString("analysis_style", style).apply()
        when (style) {
            "friendly" -> setAnalysisThresholds(75, 175, 400)
            "strict" -> setAnalysisThresholds(25, 60, 150)
            else -> setAnalysisThresholds(50, 100, 250)
        }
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

    /** Экспорт настроек (без токенов и личных данных) в JSON. */
    fun exportConfig(): String {
        val o = JSONObject()
        o.put("version", 1)
        o.put("sound", soundOn.value)
        o.put("sound_volume", soundVolume.value)
        o.put("board_theme", boardTheme.value)
        o.put("board_texture", boardTexture.value)
        o.put("piece_set", pieceSet.value)
        o.put("coords", showCoords.value)
        o.put("animations", showAnimations.value)
        o.put("theme_mode", themeMode.value)
        o.put("font_key", fontKey.value)
        o.put("rated_default", ratedDefault.value)
        o.put("plugin_master", pluginMaster.value)
        o.put("engine_skill", engineSkill.value)
        o.put("engine_depth", engineDepth.value)
        o.put("engine_movetime", engineMovetimeMs.value)
        o.put("engine_threads", engineThreads.value)
        o.put("engine_hash", engineHash.value)
        o.put("analysis_depth", analysisDepth.value)
        o.put("analysis_multipv", analysisMultiPv.value)
        o.put("analysis_inacc", analysisInacc.value)
        o.put("analysis_mistake", analysisMistake.value)
        o.put("analysis_blunder", analysisBlunder.value)
        o.put("analysis_style", analysisStyle.value)
        o.put("puzzle_difficulty", puzzleDifficulty.value)
        if (customTheme.value.isNotEmpty()) {
            val ct = JSONObject()
            for ((k, v) in customTheme.value) ct.put(k, v)
            o.put("custom_theme", ct)
        }
        return o.toString(2)
    }

    /** Импорт настроек из JSON; неизвестные ключи игнорируются. */
    fun importConfig(text: String): Boolean {
        return try {
            val o = JSONObject(text)
            if (o.has("sound")) setSound(o.optBoolean("sound", soundOn.value))
            if (o.has("sound_volume")) setSoundVolume(o.optInt("sound_volume", soundVolume.value))
            if (o.has("board_theme")) {
                val v = o.optString("board_theme", boardTheme.value)
                if (v in setOf("brown", "green", "blue", "gray", "walnut", "olive")) setBoardTheme(v)
            }
            if (o.has("board_texture")) {
                val v = o.optString("board_texture", boardTexture.value)
                if (v in setOf("none", "wood", "fabric")) setBoardTexture(v)
            }
            if (o.has("piece_set")) {
                val v = o.optString("piece_set", pieceSet.value)
                if (v in setOf("classic", "outline", "solid", "neon")) setPieceSet(v)
            }
            if (o.has("coords")) setShowCoords(o.optBoolean("coords", showCoords.value))
            if (o.has("animations")) setAnimations(o.optBoolean("animations", showAnimations.value))
            if (o.has("theme_mode")) {
                val v = o.optString("theme_mode", themeMode.value)
                if (v in setOf("dark", "light", "system", "amoled")) setThemeMode(v)
            }
            if (o.has("font_key")) {
                val v = o.optString("font_key", fontKey.value)
                if (v in setOf("sans", "serif", "mono", "cursive")) setFontKey(v)
            }
            if (o.has("rated_default")) setRatedDefault(o.optBoolean("rated_default", ratedDefault.value))
            if (o.has("plugin_master")) setPluginMaster(o.optBoolean("plugin_master", pluginMaster.value))
            if (o.has("engine_skill")) setEngineSkill(o.optInt("engine_skill", engineSkill.value))
            if (o.has("engine_depth")) setEngineDepth(o.optInt("engine_depth", engineDepth.value))
            if (o.has("engine_movetime")) setEngineMovetime(o.optInt("engine_movetime", engineMovetimeMs.value))
            if (o.has("engine_threads")) setEngineThreads(o.optInt("engine_threads", engineThreads.value))
            if (o.has("engine_hash")) setEngineHash(o.optInt("engine_hash", engineHash.value))
            if (o.has("analysis_depth")) setAnalysisDepth(o.optInt("analysis_depth", analysisDepth.value))
            if (o.has("analysis_multipv")) setAnalysisMultiPv(o.optInt("analysis_multipv", analysisMultiPv.value))
            if (o.has("analysis_inacc") || o.has("analysis_mistake") || o.has("analysis_blunder")) {
                setAnalysisThresholds(
                    o.optInt("analysis_inacc", analysisInacc.value),
                    o.optInt("analysis_mistake", analysisMistake.value),
                    o.optInt("analysis_blunder", analysisBlunder.value),
                )
            }
            if (o.has("analysis_style")) {
                val v = o.optString("analysis_style", analysisStyle.value)
                if (v in setOf("friendly", "balanced", "strict")) {
                    analysisStyle.value = v
                    sp.edit().putString("analysis_style", v).apply()
                }
            }
            if (o.has("puzzle_difficulty")) {
                val v = o.optString("puzzle_difficulty", puzzleDifficulty.value)
                if (v in setOf("easiest", "easier", "normal", "harder", "hardest")) setPuzzleDifficulty(v)
            }
            val ct = o.optJSONObject("custom_theme")
            if (ct != null) {
                val map = linkedMapOf<String, String>()
                val keys = ct.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    map[k] = ct.optString(k, "")
                }
                setCustomTheme(map)
            } else if (o.has("custom_theme")) {
                clearCustomTheme()
            }
            true
        } catch (e: Exception) {
            false
        }
    }

    /** Сброс всех настроек к значениям по умолчанию (аккаунт и партии не затрагиваются). */
    fun resetAllSettings() {
        setSound(true)
        setSoundVolume(75)
        setBoardTheme("brown")
        setBoardTexture("none")
        setPieceSet("classic")
        setShowCoords(true)
        setAnimations(true)
        setThemeMode("dark")
        setFontKey("sans")
        setRatedDefault(true)
        setPluginMaster(true)
        setEngineSkill(5)
        setEngineDepth(14)
        setEngineMovetime(0)
        setEngineThreads(1)
        setEngineHash(32)
        setAnalysisDepth(14)
        setAnalysisMultiPv(3)
        setAnalysisStyle("balanced")
        setPuzzleDifficulty("normal")
        clearCustomTheme()
        sp.edit().remove("analysis_style").apply()
        analysisStyle.value = "balanced"
    }

    companion object {
        const val DEFAULT_STORE_URL = "https://raw.githubusercontent.com/eguy1637-cell/HighChess/main/store/catalog.json"
        private const val KEY_TOKEN = "lichess_token"
        private const val KEY_VERIFIER = "pkce_verifier"
        private const val KEY_STATE = "oauth_state"
    }
}

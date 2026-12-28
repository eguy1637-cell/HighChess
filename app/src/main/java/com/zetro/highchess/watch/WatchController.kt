package com.zetro.highchess.watch

import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.net.LichessApi
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import okhttp3.Call
import org.json.JSONObject

data class TvChannel(val key: String, val label: String)

val TV_CHANNELS = listOf(
    TvChannel("best", "Топ"),
    TvChannel("bullet", "Пуля"),
    TvChannel("blitz", "Блиц"),
    TvChannel("rapid", "Рапид"),
    TvChannel("classical", "Классика"),
    TvChannel("ultraBullet", "Ультрапуля"),
    TvChannel("chess960", "Chess960"),
    TvChannel("crazyhouse", "Crazyhouse"),
    TvChannel("antichess", "Антишахматы"),
    TvChannel("atomic", "Атомные"),
    TvChannel("horde", "Орда"),
    TvChannel("kingOfTheHill", "Царь горы"),
    TvChannel("threeCheck", "Три шаха"),
)

data class WatchPlayer(
    val name: String = "",
    val title: String? = null,
    val rating: Int = 0,
    val seconds: Int = 0,
) {
    val displayName: String get() = if (title.isNullOrBlank()) name else "$title $name"
}

data class WatchUi(
    val channel: String = "best",
    val loading: Boolean = true,
    val gameId: String = "",
    val fen: String = ChessUtil.START_FEN,
    val orientation: String = "white",
    val lastMove: String? = null,
    val white: WatchPlayer = WatchPlayer(),
    val black: WatchPlayer = WatchPlayer(),
    val whiteClock: Int = 0,
    val blackClock: Int = 0,
    val error: String? = null,
)

class WatchController(
    private val api: LichessApi,
    private val plugins: PluginManager,
    private val scope: CoroutineScope,
) {
    val ui = MutableStateFlow(WatchUi())
    private var call: Call? = null
    private var gen = 0
    private var wanted = false

    fun connect(channel: String) {
        wanted = true
        cancelStream()
        ui.value = ui.value.copy(channel = channel, loading = true, error = null)
        openStream(channel, gen)
    }

    fun disconnect() {
        wanted = false
        cancelStream()
    }

    private fun cancelStream() {
        gen++
        call?.cancel()
        call = null
    }

    private fun openStream(channel: String, myGen: Int) {
        if (!wanted || myGen != gen) return
        call = api.stream(
            "GET",
            "/api/tv/$channel/feed",
            auth = false,
            onLine = { line -> handleLine(line, channel, myGen) },
            onClosed = { err ->
                if (!wanted || myGen != gen) return@stream
                if (err != null && err != "cancelled") {
                    ui.value = ui.value.copy(loading = false, error = "Lichess TV: $err")
                }
                scope.launch {
                    delay(3000)
                    if (wanted && myGen == gen) openStream(channel, myGen)
                }
            },
        )
    }

    private fun handleLine(line: String, channel: String, myGen: Int) {
        if (myGen != gen) return
        try {
            val root = JSONObject(line)
            val d = root.optJSONObject("d") ?: return
            when (root.optString("t")) {
                "featured" -> {
                    var white = WatchPlayer()
                    var black = WatchPlayer()
                    d.optJSONArray("players")?.let { players ->
                        for (i in 0 until players.length()) {
                            val pl = players.optJSONObject(i) ?: continue
                            val user = pl.optJSONObject("user")
                            val p = WatchPlayer(
                                name = user?.optString("name") ?: "?",
                                title = user?.optString("title")?.takeIf { it.isNotBlank() && it != "null" },
                                rating = pl.optInt("rating"),
                                seconds = pl.optInt("seconds"),
                            )
                            if (pl.optString("color") == "white") white = p else black = p
                        }
                    }
                    val next = WatchUi(
                        channel = channel,
                        loading = false,
                        gameId = d.optString("id"),
                        fen = d.optString("fen", ChessUtil.START_FEN),
                        orientation = d.optString("orientation", "white"),
                        lastMove = null,
                        white = white,
                        black = black,
                        whiteClock = white.seconds,
                        blackClock = black.seconds,
                        error = null,
                    )
                    ui.value = next
                    plugins.dispatch("watch.featured", snapshot(next))
                }
                "fen" -> {
                    val cur = ui.value
                    val next = cur.copy(
                        loading = false,
                        fen = d.optString("fen", cur.fen),
                        lastMove = d.optString("lm").takeIf { it.isNotBlank() } ?: cur.lastMove,
                        whiteClock = d.optInt("wc", cur.whiteClock),
                        blackClock = d.optInt("bc", cur.blackClock),
                        error = null,
                    )
                    ui.value = next
                    plugins.dispatch("watch.move", snapshot(next) + mapOf("move" to next.lastMove))
                }
            }
        } catch (e: Exception) {
            // ignore malformed line
        }
    }

    private fun snapshot(s: WatchUi): Map<String, Any?> = mapOf(
        "channel" to s.channel,
        "gameId" to s.gameId,
        "fen" to s.fen,
        "orientation" to s.orientation,
        "lastMove" to s.lastMove,
        "turn" to ChessUtil.sideToMove(s.fen),
        "white" to mapOf("name" to s.white.name, "title" to s.white.title, "rating" to s.white.rating, "seconds" to s.whiteClock),
        "black" to mapOf("name" to s.black.name, "title" to s.black.title, "rating" to s.black.rating, "seconds" to s.blackClock),
        "wc" to s.whiteClock,
        "bc" to s.blackClock,
    )

    fun currentSnapshot(): Map<String, Any?>? {
        val s = ui.value
        if (s.gameId.isBlank() && s.fen == ChessUtil.START_FEN) return null
        return snapshot(s)
    }
}

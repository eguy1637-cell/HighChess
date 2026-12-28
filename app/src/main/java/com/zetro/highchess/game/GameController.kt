package com.zetro.highchess.game

import android.os.SystemClock
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.net.AuthStore
import com.zetro.highchess.net.LichessApi
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import org.json.JSONObject

data class PlayerInfo(
    val id: String = "",
    val name: String = "",
    val title: String? = null,
    val rating: Int = 0,
) {
    val displayName: String get() = if (title.isNullOrBlank()) name else "$title $name"
}

data class GameUi(
    val gameId: String,
    val loading: Boolean = true,
    val initialFen: String = ChessUtil.START_FEN,
    val fen: String = ChessUtil.START_FEN,
    val moves: List<String> = emptyList(),
    val white: PlayerInfo = PlayerInfo(),
    val black: PlayerInfo = PlayerInfo(),
    val myColor: String? = null,
    val wtime: Long = 0,
    val btime: Long = 0,
    val winc: Int = 0,
    val binc: Int = 0,
    val clockSyncedAt: Long = SystemClock.elapsedRealtime(),
    val status: String = "started",
    val winner: String? = null,
    val rated: Boolean = false,
    val speed: String = "",
    val clockInitial: Long = 0,
    val clockInc: Long = 0,
    val drawOfferBy: String? = null,
    val connected: Boolean = true,
    val isMinimized: Boolean = false,
) {
    val finished: Boolean get() = status !in listOf("created", "started")
    val turn: String get() = ChessUtil.sideToMove(fen)
    val myTurn: Boolean get() = myColor != null && turn == myColor && status == "started"
    val lastMove: String? get() = moves.lastOrNull()
}

class GameController(
    private val api: LichessApi,
    private val auth: AuthStore,
    private val plugins: PluginManager,
    private val scope: CoroutineScope,
) {
    val game = MutableStateFlow<GameUi?>(null)
    val notice = MutableStateFlow<String?>(null)
    private var streamCall: Call? = null
    private var currentId: String? = null

    fun startGame(id: String) {
        if (currentId == id && game.value?.loading == false && game.value?.finished == false) {
            game.update { it?.copy(isMinimized = false) }
            return
        }
        streamCall?.cancel()
        currentId = id
        game.value = GameUi(gameId = id, isMinimized = false)
        openStream(id)
    }

    private fun openStream(id: String) {
        streamCall?.cancel()
        streamCall = api.stream(
            "GET",
            "/api/board/game/stream/$id",
            onLine = { line -> handleLine(id, line) },
            onClosed = { err -> handleClosed(id, err) },
        )
    }

    private fun handleClosed(id: String, err: String?) {
        if (currentId != id) return
        if (err == null || err == "cancelled") return
        val g = game.value ?: return
        if (!g.finished) {
            game.value = g.copy(connected = false)
            notice.value = "Связь с партией потеряна: $err"
        }
    }

    private fun player(obj: JSONObject?): PlayerInfo {
        obj ?: return PlayerInfo()
        return PlayerInfo(
            id = obj.optString("id"),
            name = obj.optString("name"),
            title = obj.optString("title").takeIf { it.isNotBlank() && it != "null" },
            rating = obj.optInt("rating"),
        )
    }

    private fun handleLine(id: String, line: String) {
        if (currentId != id) return
        try {
            val root = JSONObject(line)
            when (root.optString("type")) {
                "gameFull" -> {
                    val initialRaw = root.optString("initialFen")
                    val initialFen = if (initialRaw.isBlank() || initialRaw == "startpos") ChessUtil.START_FEN else initialRaw
                    val clock = root.optJSONObject("clock")
                    val players = root.optJSONObject("players")
                    val white = player(players?.optJSONObject("white") ?: root.optJSONObject("white"))
                    val black = player(players?.optJSONObject("black") ?: root.optJSONObject("black"))
                    val myId = auth.account.value?.id ?: ""
                    val myColor = when {
                        myId.isNotBlank() && white.id == myId -> "white"
                        myId.isNotBlank() && black.id == myId -> "black"
                        else -> null
                    }
                    val base = GameUi(
                        gameId = id,
                        loading = false,
                        initialFen = initialFen,
                        white = white,
                        black = black,
                        myColor = myColor,
                        rated = root.optBoolean("rated", false),
                        speed = root.optString("speed"),
                        clockInitial = clock?.optLong("initial", 0) ?: 0,
                        clockInc = clock?.optLong("increment", 0) ?: 0,
                        connected = true,
                    )
                    game.value = base
                    plugins.dispatch("game.start", snapshot(base))
                    root.optJSONObject("state")?.let { applyState(id, base, it, announceMoves = false) }
                }
                "gameState" -> {
                    val base = game.value ?: return
                    applyState(id, base, root, announceMoves = true)
                }
                else -> {}
            }
        } catch (e: Exception) {
            notice.value = "Ошибка данных партии: ${e.message}"
        }
    }

    private fun applyState(id: String, base: GameUi, obj: JSONObject, announceMoves: Boolean) {
        val movesStr = obj.optString("moves")
        val moves = if (movesStr.isBlank()) emptyList() else movesStr.trim().split(Regex("\\s+"))
        val fen = ChessUtil.applyMoves(base.initialFen, movesStr)
        val status = obj.optString("status").takeIf { it.isNotBlank() } ?: base.status
        val winner = obj.optString("winner").takeIf { it.isNotBlank() && it != "null" }
        val drawOffer = when {
            obj.optBoolean("wdraw", false) -> "white"
            obj.optBoolean("bdraw", false) -> "black"
            else -> null
        }
        val next = base.copy(
            loading = false,
            fen = fen,
            moves = moves,
            wtime = obj.optLong("wtime", base.wtime),
            btime = obj.optLong("btime", base.btime),
            winc = obj.optInt("winc", base.winc),
            binc = obj.optInt("binc", base.binc),
            clockSyncedAt = SystemClock.elapsedRealtime(),
            status = status,
            winner = winner,
            drawOfferBy = drawOffer,
            connected = true,
        )
        game.value = next
        if (announceMoves && moves.size > base.moves.size) {
            val lastIndex = moves.size - 1
            val newMoves = moves.subList(base.moves.size, moves.size)
            for (i in newMoves.indices) {
                val moveIndex = base.moves.size + i
                val color = if (moveIndex % 2 == 0) "white" else "black"
                val uci = newMoves[i]
                var fenAfter = base.fen
                for (j in 0..moveIndex) {
                    fenAfter = ChessUtil.applyMove(fenAfter, moves[j]) ?: fenAfter
                }
                plugins.dispatch(
                    "game.move",
                    mapOf(
                        "gameId" to id,
                        "uci" to uci,
                        "color" to color,
                        "byMe" to (color == next.myColor),
                        "moveNumber" to (lastIndex + 1),
                        "fen" to fenAfter,
                        "moves" to moves.take(moveIndex + 1),
                    ),
                )
            }
        }
        if (next.finished && !base.finished) {
            plugins.dispatch(
                "game.end",
                mapOf(
                    "gameId" to id,
                    "status" to next.status,
                    "winner" to next.winner,
                    "result" to resultText(next),
                    "resultForMe" to resultForMe(next),
                    "fen" to next.fen,
                ),
            )
        }
        if (!next.finished) {
            plugins.dispatch("game.state", snapshot(next))
        }
    }

    private fun resultForMe(g: GameUi): String {
        return when {
            g.winner == null -> "draw"
            g.myColor == null -> "unknown"
            g.winner == g.myColor -> "win"
            else -> "loss"
        }
    }

    fun resultText(g: GameUi): String = when (g.status) {
        "mate" -> "Мат"
        "resign" -> "Сдался ${if (g.winner == "white") "чёрный игрок" else "белый игрок"}"
        "stalemate" -> "Пат"
        "timeout", "outoftime" -> "Время вышло"
        "draw" -> "Ничья"
        "aborted" -> "Партия прервана"
        "noStart" -> "Партия не началась"
        "cheat" -> "Партия остановлена"
        "insufficientMaterialClaim" -> "Недостаточно материала"
        "variantEnd" -> "Партия завершена"
        "created", "started" -> "Игра идёт"
        else -> g.status
    }

    private fun snapshot(g: GameUi): Map<String, Any?> = mapOf(
        "gameId" to g.gameId,
        "fen" to g.fen,
        "moves" to g.moves,
        "lastMove" to g.lastMove,
        "myColor" to g.myColor,
        "turn" to g.turn,
        "myTurn" to g.myTurn,
        "status" to g.status,
        "winner" to g.winner,
        "result" to resultText(g),
        "resultForMe" to resultForMe(g),
        "rated" to g.rated,
        "speed" to g.speed,
        "white" to mapOf("name" to g.white.name, "id" to g.white.id, "title" to g.white.title, "rating" to g.white.rating),
        "black" to mapOf("name" to g.black.name, "id" to g.black.id, "title" to g.black.title, "rating" to g.black.rating),
        "wtime" to g.wtime,
        "btime" to g.btime,
        "winc" to g.winc,
        "binc" to g.binc,
        "finished" to g.finished,
    )

    fun currentSnapshot(): Map<String, Any?>? = game.value?.let { snapshot(it) }

    fun playUci(uci: String) {
        val g = game.value ?: return
        if (g.finished) return
        if (!g.myTurn) {
            notice.value = "Сейчас не ваш ход"
            return
        }
        scope.launch {
            val res = withContext(Dispatchers.IO) { api.call("POST", "/api/board/game/${g.gameId}/move/$uci") }
            if (!res.ok) notice.value = "Не удалось сделать ход: ${res.message}"
        }
    }

    private fun postAction(path: String, failText: String) {
        val g = game.value ?: return
        scope.launch {
            val res = withContext(Dispatchers.IO) { api.call("POST", "/api/board/game/${g.gameId}/$path") }
            if (!res.ok) notice.value = "$failText: ${res.message}"
        }
    }

    fun resign() = postAction("resign", "Не удалось сдаться")

    fun abort() = postAction("abort", "Не удалось прервать партию")

    fun offerDraw() = postAction("draw/yes", "Не удалось предложить ничью")

    fun acceptDraw() = postAction("draw/yes", "Не удалось принять ничью")

    fun declineDraw() = postAction("draw/no", "Не удалось отклонить ничью")

    fun claimVictory() = postAction("claim-victory", "Не удалось забрать победу")

    fun open() {
        game.update { it?.copy(isMinimized = false) }
    }

    fun minimize() {
        game.update { it?.copy(isMinimized = true) }
    }

    fun closeFinished() {
        val g = game.value ?: return
        if (g.finished) {
            streamCall?.cancel()
            currentId = null
            game.value = null
        }
    }

    fun onServerGameStart(id: String, open: Boolean = true) {
        if (open) startGame(id)
    }

    fun consumeNotice(): String? {
        val v = notice.value
        if (v != null) notice.value = null
        return v
    }

    fun showNotice(text: String) {
        notice.value = text
    }
}

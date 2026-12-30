package com.zetro.highchess.game

import android.os.SystemClock
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.Prefs
import com.zetro.highchess.net.AuthStore
import com.zetro.highchess.net.LichessApi
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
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
    val reconnecting: Boolean = false,
    val movePending: Boolean = false,
    val isMinimized: Boolean = false,
    /** Очередь премувов (Multi-Premove): мои ходы, составленные заранее на ход соперника. */
    val premoves: List<String> = emptyList(),
) {
    val finished: Boolean get() = status !in listOf("created", "started")
    val turn: String get() = ChessUtil.sideToMove(fen)
    val myTurn: Boolean get() = myColor != null && turn == myColor && status == "started"
    val lastMove: String? get() = moves.lastOrNull()
    val drawOfferedByOpponent: Boolean get() = drawOfferBy != null && myColor != null && drawOfferBy != myColor
    val drawOfferedByMe: Boolean get() = drawOfferBy != null && myColor != null && drawOfferBy == myColor
    val canAbort: Boolean get() = status == "created" || (moves.size < 2 && !finished)
    val canClaimVictory: Boolean get() = !finished && myColor != null &&
        ((myColor == "white" && black.name.isBlank()) || (myColor == "black" && white.name.isBlank()))
}

class GameController(
    private val api: LichessApi,
    private val auth: AuthStore,
    private val prefs: Prefs,
    private val plugins: PluginManager,
    private val scope: CoroutineScope,
) {
    val game = MutableStateFlow<GameUi?>(null)
    val notice = MutableStateFlow<String?>(null)
    private var streamCall: Call? = null
    private var currentId: String? = null
    private var streamGen = 0
    private var reconnectJob: Job? = null
    private var pendingClearJob: Job? = null

    fun restoreActive() {
        val id = prefs.activeGameId ?: return
        if (currentId == null && game.value == null) startGame(id)
    }

    fun startGame(id: String) {
        val cur = game.value
        if (currentId == id && cur != null && !cur.loading && !cur.finished) {
            game.update { it?.copy(isMinimized = false) }
            return
        }
        reconnectJob?.cancel()
        pendingClearJob?.cancel()
        streamGen++
        streamCall?.cancel()
        streamCall = null
        currentId = id
        prefs.activeGameId = id
        game.value = GameUi(gameId = id, isMinimized = false, premoves = cur?.takeIf { it.gameId == id }?.premoves.orEmpty())
        openStream(id, 0)
    }

    private fun openStream(id: String, attempt: Int) {
        if (currentId != id) return
        val myGen = streamGen
        streamCall?.cancel()
        streamCall = api.stream(
            "GET",
            "/api/board/game/stream/$id",
            onLine = { line -> if (myGen == streamGen) handleLine(id, line) },
            onClosed = { err -> if (myGen == streamGen) handleClosed(id, err, attempt) },
        )
    }

    private fun closeGame() {
        reconnectJob?.cancel()
        pendingClearJob?.cancel()
        streamCall?.cancel()
        streamCall = null
        currentId = null
        prefs.activeGameId = null
        game.value = null
    }

    private fun handleClosed(id: String, err: String?, attempt: Int) {
        if (currentId != id) return
        if (err == null || err == "cancelled") return
        val g = game.value ?: return
        if (g.finished) return
        when {
            err.startsWith("HTTP 404") || err.startsWith("HTTP 403") -> {
                notice.value = "Партия недоступна на сервере"
                closeGame()
            }
            err.startsWith("HTTP 401") -> {
                game.value = g.copy(connected = false, reconnecting = false, loading = false)
                notice.value = "Токен Lichess недействителен — войдите заново"
            }
            else -> {
                game.value = g.copy(connected = false, reconnecting = true, loading = false)
                if (attempt == 0) notice.value = "Связь с партией потеряна, переподключение…"
                val delayMs = minOf(1000L shl minOf(attempt, 3), 8000L)
                reconnectJob?.cancel()
                reconnectJob = scope.launch {
                    delay(delayMs)
                    if (currentId == id && game.value?.finished == false) openStream(id, attempt + 1)
                }
            }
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

    private fun detectMyColor(white: PlayerInfo, black: PlayerInfo): String? {
        val acc = auth.account.value
        val myId = acc?.id ?: ""
        val myName = acc?.username ?: ""
        return when {
            myId.isNotBlank() && white.id == myId -> "white"
            myId.isNotBlank() && black.id == myId -> "black"
            myName.isNotBlank() && white.name.equals(myName, ignoreCase = true) -> "white"
            myName.isNotBlank() && black.name.equals(myName, ignoreCase = true) -> "black"
            else -> null
        }
    }

    private fun handleLine(id: String, line: String) {
        if (currentId != id) return
        try {
            val root = JSONObject(line)
            when (root.optString("type")) {
                "gameFull" -> {
                    val prev = game.value?.takeIf { it.gameId == id && !it.loading }
                    val initialRaw = root.optString("initialFen")
                    val initialFen = if (initialRaw.isBlank() || initialRaw == "startpos") ChessUtil.START_FEN else initialRaw
                    val clock = root.optJSONObject("clock")
                    val players = root.optJSONObject("players")
                    val white = player(players?.optJSONObject("white") ?: root.optJSONObject("white"))
                    val black = player(players?.optJSONObject("black") ?: root.optJSONObject("black"))
                    val myColor = prev?.myColor ?: detectMyColor(white, black)
                    val base = if (prev != null) {
                        prev.copy(
                            loading = false,
                            initialFen = if (prev.initialFen.isBlank()) initialFen else prev.initialFen,
                            white = if (white.name.isNotBlank()) white else prev.white,
                            black = if (black.name.isNotBlank()) black else prev.black,
                            myColor = myColor,
                            rated = root.optBoolean("rated", prev.rated),
                            speed = root.optString("speed").ifBlank { prev.speed },
                            connected = true,
                            reconnecting = false,
                        )
                    } else {
                        GameUi(
                            gameId = id,
                            loading = false,
                            initialFen = initialFen,
                            fen = initialFen,
                            white = white,
                            black = black,
                            myColor = myColor,
                            rated = root.optBoolean("rated", false),
                            speed = root.optString("speed"),
                            clockInitial = clock?.optLong("initial", 0) ?: 0,
                            clockInc = clock?.optLong("increment", 0) ?: 0,
                            connected = true,
                        )
                    }
                    game.value = base
                    if (prev == null) plugins.dispatch("game.start", snapshot(base))
                    root.optJSONObject("state")?.let { applyState(id, base, it, announceMoves = prev != null) }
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
            reconnecting = false,
            movePending = false,
            premoves = if (status !in listOf("created", "started")) emptyList() else base.premoves,
        )
        game.value = next
        if (moves.size != base.moves.size) {
            pendingClearJob?.cancel()
        }
        if (announceMoves && moves.size > base.moves.size) {
            val newMoves = moves.subList(base.moves.size, moves.size)
            var runningFen = base.fen
            for (i in newMoves.indices) {
                val moveIndex = base.moves.size + i
                val color = if (moveIndex % 2 == 0) "white" else "black"
                val uci = newMoves[i]
                val fenAfter = ChessUtil.applyMove(runningFen, uci) ?: runningFen
                runningFen = fenAfter
                plugins.dispatch(
                    "game.move",
                    mapOf(
                        "gameId" to id,
                        "uci" to uci,
                        "color" to color,
                        "byMe" to (color == next.myColor),
                        "moveNumber" to (moveIndex + 1),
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
                    "moves" to next.moves,
                    "initialFen" to next.initialFen,
                    "white" to next.white.name,
                    "black" to next.black.name,
                ),
            )
        }
        if (!next.finished) {
            plugins.dispatch("game.state", snapshot(next))
            // Ревалидация премувов: если сейчас мой ход, первый премув либо играется, либо очередь снимается.
            if (next.myTurn && next.premoves.isNotEmpty()) {
                tryAutoPremove(next)
            }
        }
    }

    /** Выполняет первый премув, если он легален в актуальной позиции; иначе снимает очередь. */
    private fun tryAutoPremove(g: GameUi) {
        when (val res = PremovePlanner.resolve(g.fen, g.myColor, g.premoves, g.myTurn)) {
            is PremoveResolution.Play -> {
                val cur = game.value ?: return
                if (cur.gameId != g.gameId || cur.moves.size != g.moves.size || cur.fen != g.fen) return
                game.value = cur.copy(premoves = res.remaining)
                plugins.dispatch("game.premove", mapOf("gameId" to g.gameId, "uci" to res.uci, "auto" to true))
                playUci(res.uci)
            }
            is PremoveResolution.Cancelled -> {
                val cur = game.value ?: return
                if (cur.gameId != g.gameId || cur.moves.size != g.moves.size) return
                game.value = cur.copy(premoves = emptyList())
                notice.value = res.reason
                plugins.dispatch("game.premove.cancelled", mapOf("gameId" to g.gameId, "reason" to res.reason))
            }
            PremoveResolution.Idle -> {}
        }
    }

    /** Добавляет премув в очередь (только пока ходит соперник). Возвращает true при успехе. */
    fun addPremove(uci: String): Boolean {
        val g = game.value ?: return false
        if (g.finished || g.loading || !g.connected || g.myTurn) return false
        if (!prefs.premoveEnabled.value) return false
        val updated = PremovePlanner.queue(g.fen, g.myColor, g.premoves, uci)
        if (updated == g.premoves) return false
        game.value = g.copy(premoves = updated)
        plugins.dispatch("game.premove", mapOf("gameId" to g.gameId, "uci" to uci, "auto" to false, "queue" to updated))
        return true
    }

    /** Снимает все премувы. */
    fun clearPremoves() {
        game.update { it?.copy(premoves = emptyList()) }
    }

    fun resultForMe(g: GameUi): String {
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
        "connected" to g.connected,
    )

    fun currentSnapshot(): Map<String, Any?>? = game.value?.let { snapshot(it) }

    fun playUci(uci: String) {
        val g = game.value ?: return
        if (g.finished || g.loading) return
        if (!g.myTurn) {
            notice.value = "Сейчас не ваш ход"
            return
        }
        if (g.movePending) return
        val before = g.moves.size
        game.value = g.copy(movePending = true)
        pendingClearJob?.cancel()
        pendingClearJob = scope.launch {
            delay(6000)
            val cur = game.value
            if (cur != null && cur.gameId == g.gameId && cur.moves.size == before) {
                game.value = cur.copy(movePending = false)
            }
        }
        scope.launch {
            val res = withContext(Dispatchers.IO) {
                api.call("POST", "/api/board/game/${g.gameId}/move/$uci")
            }
            if (!res.ok) {
                game.update {
                    if (it != null && it.gameId == g.gameId) {
                        val unchanged = it.moves.size == before
                        it.copy(
                            movePending = false,
                            premoves = if (unchanged) emptyList() else it.premoves,
                        )
                    } else it
                }
                notice.value = "Не удалось сделать ход: ${res.message}"
            }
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
            streamGen++
            closeGame()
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

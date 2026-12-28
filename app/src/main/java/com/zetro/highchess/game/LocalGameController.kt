package com.zetro.highchess.game

import android.os.SystemClock
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.PosStatus
import com.zetro.highchess.core.Prefs
import com.zetro.highchess.engine.ChessEngine
import com.zetro.highchess.history.GameRecord
import com.zetro.highchess.history.HistoryStore
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

enum class LocalMode { LOCAL, ENGINE }

data class LocalMove(
    val uci: String,
    val san: String,
    val fenBefore: String = "",
    val fenAfter: String,
    val captured: Boolean = false,
    val isCastle: Boolean = false,
    val isPromotion: Boolean = false,
    val isCheck: Boolean = false,
    val isMate: Boolean = false,
)

data class LocalGameUi(
    val active: Boolean = false,
    val id: String = "",
    val mode: LocalMode = LocalMode.LOCAL,
    val initialFen: String = ChessUtil.START_FEN,
    val fen: String = ChessUtil.START_FEN,
    val moves: List<LocalMove> = emptyList(),
    val humanColor: String = "white",
    val engineSkill: Int = 5,
    val status: String = "playing",
    val winner: String? = null,
    val resultLabel: String = "",
    val clockLimitSec: Int = 0,
    val clockIncSec: Int = 0,
    val wtimeMs: Long = 0,
    val btimeMs: Long = 0,
    val clockSyncedAt: Long = 0,
    val clockRunning: Boolean = false,
    val engineThinking: Boolean = false,
    val engineDepth: Int = 0,
    val engineEval: String = "",
    val engineError: String? = null,
    val checkSquare: String? = null,
    val savedToHistory: Boolean = false,
) {
    val finished: Boolean get() = status != "playing"
    val turn: String get() = ChessUtil.sideToMove(fen)
    val lastMove: String? get() = moves.lastOrNull()?.uci
    val hasClock: Boolean get() = clockLimitSec > 0
}

/** Уровни Stockfish Skill Level (0..20) с понятными подписями. */
val ENGINE_LEVELS = listOf(
    0 to "Малыш",
    3 to "Новичок",
    6 to "Любитель",
    10 to "Средний",
    14 to "Клубный",
    17 to "Сильный",
    20 to "Максимум",
)

fun engineLevelName(skill: Int): String =
    ENGINE_LEVELS.minByOrNull { kotlin.math.abs(it.first - skill) }?.second ?: "Уровень $skill"

fun formatClock(ms: Long): String {
    val clamped = ms.coerceAtLeast(0)
    val totalSec = clamped / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return if (clamped < 20_000) {
        String.format(java.util.Locale.US, "%d:%02d.%d", m, s, (clamped % 1000) / 100)
    } else {
        String.format(java.util.Locale.US, "%d:%02d", m, s)
    }
}

/**
 * Локальная партия: два игрока за одним устройством или игра против Stockfish.
 * Полностью офлайн; состояние сохраняется и восстанавливается после перезапуска.
 */
class LocalGameController(
    private val engine: ChessEngine,
    private val prefs: Prefs,
    private val plugins: PluginManager,
    private val history: HistoryStore,
    private val scope: CoroutineScope,
) {
    val game = MutableStateFlow<LocalGameUi?>(null)
    val notice = MutableStateFlow<String?>(null)

    private var engineJob: Job? = null
    private var tickerJob: Job? = null
    private var gen = 0
    private val clockSnaps = ArrayList<Triple<Int, Long, Long>>()

    init {
        restore()
    }

    fun start(mode: LocalMode, humanColor: String, clockLimitSec: Int, clockIncSec: Int) {
        gen++
        engineJob?.cancel()
        engineJob = null
        tickerJob?.cancel()
        clockSnaps.clear()
        val color = if (mode == LocalMode.ENGINE) {
            if (humanColor == "random") {
                if (kotlin.random.Random.nextBoolean()) "white" else "black"
            } else humanColor
        } else "white"
        val now = SystemClock.elapsedRealtime()
        val limitMs = clockLimitSec * 1000L
        val state = LocalGameUi(
            active = true,
            id = UUID.randomUUID().toString(),
            mode = mode,
            humanColor = color,
            engineSkill = prefs.engineSkill.value,
            clockLimitSec = clockLimitSec,
            clockIncSec = clockIncSec,
            wtimeMs = limitMs,
            btimeMs = limitMs,
            clockSyncedAt = now,
            clockRunning = clockLimitSec > 0,
        )
        game.value = state
        persist(state)
        plugins.dispatch("game.start", snapshot(state))
        restartTicker()
        maybeEngineMove()
    }

    fun newGame() {
        gen++
        engineJob?.cancel()
        engineJob = null
        tickerJob?.cancel()
        tickerJob = null
        clockSnaps.clear()
        game.value = null
        prefs.localGameJson = null
        scope.launch { runCatching { engine.quit() } }
    }

    /** Вызывается при открытии экрана локальной игры: возобновляет ход движка, если нужно. */
    fun onScreenOpen() {
        val g = game.value ?: return
        if (g.active && !g.finished) restartTicker()
        maybeEngineMove()
    }

    /** Вызывается при закрытии экрана: останавливает движок, чтобы не занимал память. */
    fun onScreenClosed() {
        val g = game.value
        if (g != null && g.engineThinking && g.mode == LocalMode.ENGINE) {
            engineJob?.cancel()
            engineJob = null
            game.update { if (it != null && it.id == g.id) it.copy(engineThinking = false) else it }
        }
        tickerJob?.cancel()
        tickerJob = null
        scope.launch { runCatching { engine.quit() } }
    }

    fun legalTargets(fen: String, from: String): Set<String> =
        ChessUtil.legalMoves(fen)
            .filter { it.length >= 4 && it.startsWith(from.lowercase()) }
            .map { it.substring(2, 4) }
            .toSet()

    fun needsPromotion(fen: String, from: String, to: String): Boolean {
        val piece = ChessUtil.pieceAt(fen, from) ?: return false
        if (piece.lowercaseChar() != 'p') return false
        val rankTarget = to.getOrNull(1)
        val promoRank = if (ChessUtil.sideToMove(fen) == "white") '8' else '1'
        if (rankTarget != promoRank) return false
        return ChessUtil.findLegalUci(fen, from, to, "q") != null
    }

    fun canHumanInteract(g: LocalGameUi): Boolean {
        if (!g.active || g.finished) return false
        if (g.mode == LocalMode.ENGINE) {
            return !g.engineThinking && g.turn == g.humanColor
        }
        return true
    }

    fun playHuman(from: String, to: String, promotion: String? = null): Boolean {
        val g = game.value ?: return false
        if (!canHumanInteract(g)) return false
        val uci = ChessUtil.findLegalUci(g.fen, from, to, promotion) ?: return false
        return applyUci(uci)
    }

    private fun applyUci(uci: String): Boolean {
        val g = game.value ?: return false
        if (g.finished) return false
        val info = ChessUtil.moveInfo(g.fen, uci)
        if (info == null) {
            notice.value = "Недопустимый ход"
            return false
        }
        val now = SystemClock.elapsedRealtime()
        var w = g.wtimeMs
        var b = g.btimeMs
        if (g.hasClock && g.clockRunning) {
            val elapsed = (now - g.clockSyncedAt).coerceAtLeast(0)
            if (g.turn == "white") w = (w - elapsed).coerceAtLeast(0) else b = (b - elapsed).coerceAtLeast(0)
            if (w <= 0) {
                finishTimeout(g, "black")
                return false
            }
            if (b <= 0) {
                finishTimeout(g, "white")
                return false
            }
            if (g.turn == "white") w += g.clockIncSec * 1000L else b += g.clockIncSec * 1000L
        }
        val move = LocalMove(
            uci = info.uci,
            san = info.san,
            fenBefore = g.fen,
            fenAfter = info.fenAfter,
            captured = info.captured != null,
            isCastle = info.isCastle,
            isPromotion = info.isPromotion,
            isCheck = info.isCheck,
            isMate = info.isMate,
        )
        val moves = g.moves + move
        val threefold = isThreefold(g.initialFen, moves.map { it.uci })
        val pos = ChessUtil.statusOf(info.fenAfter)
        val status = when {
            info.isMate || pos == PosStatus.CHECKMATE -> "checkmate"
            pos == PosStatus.STALEMATE -> "stalemate"
            threefold || pos == PosStatus.DRAW -> "draw"
            else -> "playing"
        }
        val winner = if (status == "checkmate") g.turn else null
        val label = when (status) {
            "checkmate" -> if (winner == "white") "Мат! Победа белых" else "Мат! Победа чёрных"
            "stalemate" -> "Пат — ничья"
            "draw" -> if (threefold) "Ничья: троекратное повторение" else "Ничья"
            else -> ""
        }
        val next = g.copy(
            fen = info.fenAfter,
            moves = moves,
            status = status,
            winner = winner,
            resultLabel = label,
            wtimeMs = w,
            btimeMs = b,
            clockSyncedAt = now,
            clockRunning = g.hasClock && status == "playing",
            engineThinking = false,
            engineDepth = 0,
            engineEval = "",
            engineError = null,
            checkSquare = ChessUtil.checkSquare(info.fenAfter),
        )
        clockSnaps.add(Triple(g.moves.size, g.wtimeMs, g.btimeMs))
        game.value = next
        persist(next)
        plugins.dispatch(
            "game.move",
            mapOf(
                "gameId" to next.id,
                "local" to true,
                "uci" to info.uci,
                "san" to info.san,
                "color" to g.turn,
                "byMe" to (next.mode != LocalMode.ENGINE || g.turn == next.humanColor),
                "captured" to (info.captured != null),
                "check" to info.isCheck,
                "mate" to info.isMate,
                "moveNumber" to (next.moves.size),
                "fen" to next.fen,
                "moves" to next.moves.map { it.uci },
            ),
        )
        if (next.finished) {
            onFinished(next)
        } else {
            maybeEngineMove()
        }
        return true
    }

    private fun finishTimeout(g: LocalGameUi, winner: String) {
        val label = if (winner == "white") "Время чёрных вышло — победа белых" else "Время белых вышло — победа чёрных"
        val next = g.copy(
            status = "timeout",
            winner = winner,
            resultLabel = label,
            clockRunning = false,
            engineThinking = false,
            wtimeMs = if (winner == "black") 0 else g.wtimeMs,
            btimeMs = if (winner == "white") 0 else g.btimeMs,
            clockSyncedAt = SystemClock.elapsedRealtime(),
        )
        cancelEngineWork()
        game.value = next
        persist(next)
        onFinished(next)
    }

    fun resign() {
        val g = game.value ?: return
        if (g.finished) return
        val resigning = if (g.mode == LocalMode.ENGINE) g.humanColor else g.turn
        val winner = if (resigning == "white") "black" else "white"
        val next = g.copy(
            status = "resign",
            winner = winner,
            resultLabel = if (resigning == "white") "Белые сдались — победа чёрных" else "Чёрные сдались — победа белых",
            clockRunning = false,
            engineThinking = false,
        )
        cancelEngineWork()
        game.value = next
        persist(next)
        onFinished(next)
    }

    private fun cancelEngineWork() {
        engineJob?.cancel()
        engineJob = null
        runCatching { engine.stop() }
    }

    fun undo() {
        val g = game.value ?: return
        if (g.moves.isEmpty()) return
        cancelEngineWork()
        var target = g.moves.size - 1
        if (g.mode == LocalMode.ENGINE) {
            // Возвращаем ход человеку: откатываем до позиции, где ходит его цвет.
            val remaining = g.moves.take(target)
            val fen2 = ChessUtil.applyMoveList(g.initialFen, remaining.map { it.uci })
            if (ChessUtil.sideToMove(fen2) != g.humanColor && target > 0) target -= 1
        }
        val remaining = g.moves.take(target)
        val fen = ChessUtil.applyMoveList(g.initialFen, remaining.map { it.uci })
        val snap = clockSnaps.lastOrNull { it.first == target }
        clockSnaps.removeAll { it.first >= target }
        val pos = ChessUtil.statusOf(fen)
        val status = when (pos) {
            PosStatus.CHECKMATE -> "checkmate"
            PosStatus.STALEMATE -> "stalemate"
            PosStatus.DRAW -> "draw"
            PosStatus.PLAYING -> "playing"
        }
        val now = SystemClock.elapsedRealtime()
        val next = g.copy(
            fen = fen,
            moves = remaining,
            status = status,
            winner = if (status == "checkmate") ChessUtil.sideToMove(fen).let { if (it == "white") "black" else "white" } else null,
            resultLabel = "",
            wtimeMs = snap?.second ?: g.wtimeMs,
            btimeMs = snap?.third ?: g.btimeMs,
            clockSyncedAt = now,
            clockRunning = g.hasClock && status == "playing",
            engineThinking = false,
            engineDepth = 0,
            engineEval = "",
            engineError = null,
            checkSquare = ChessUtil.checkSquare(fen),
            savedToHistory = false,
        )
        game.value = next
        persist(next)
        restartTicker()
    }

    private fun maybeEngineMove() {
        val g = game.value ?: return
        if (g.mode != LocalMode.ENGINE || g.finished || g.turn == g.humanColor) return
        val myGen = gen
        val skill = g.engineSkill
        engineJob?.cancel()
        engineJob = scope.launch {
            game.update { cur -> if (cur != null && cur.id == g.id) cur.copy(engineThinking = true, engineDepth = 0, engineEval = "", engineError = null) else cur }
            try {
                if (!engine.start()) {
                    game.update { cur -> if (cur != null && cur.id == g.id) cur.copy(engineThinking = false, engineError = "Stockfish недоступен в этой сборке") else cur }
                    return@launch
                }
                engine.configure(prefs.engineThreads.value, prefs.engineHash.value, skill)
                val movetime = prefs.engineMovetimeMs.value.toLong()
                val depth = if (movetime > 0) 0 else prefs.engineDepth.value
                val res = engine.search(
                    fen = g.initialFen,
                    moves = g.moves.map { it.uci },
                    depth = depth,
                    multiPv = 1,
                    movetimeMs = movetime,
                    skill = skill,
                    onLine = { line ->
                        if (gen == myGen) {
                            game.update { cur ->
                                if (cur != null && cur.id == g.id && cur.engineThinking) {
                                    cur.copy(engineDepth = line.depth, engineEval = line.scoreText)
                                } else cur
                            }
                        }
                    },
                )
                if (gen != myGen) return@launch
                val cur = game.value
                if (cur == null || cur.id != g.id || cur.finished) {
                    game.update { if (it != null && it.id == g.id) it.copy(engineThinking = false) else it }
                    return@launch
                }
                val best = res.bestMove
                if (best == null) {
                    game.update { it?.copy(engineThinking = false, engineError = res.error ?: "Движок не вернул ход") }
                    return@launch
                }
                game.update { it?.copy(engineThinking = false) }
                if (!applyUci(best)) {
                    game.update { it?.copy(engineError = "Движок предложил недопустимый ход: $best") }
                }
            } catch (e: CancellationException) {
                game.update { cur -> if (cur != null && cur.id == g.id) cur.copy(engineThinking = false) else cur }
                throw e
            } catch (e: Exception) {
                game.update { cur -> if (cur != null && cur.id == g.id) cur.copy(engineThinking = false, engineError = e.message ?: "Ошибка движка") else cur }
            }
        }
    }

    private fun restartTicker() {
        tickerJob?.cancel()
        tickerJob = scope.launch {
            while (isActive) {
                delay(250)
                val g = game.value ?: continue
                if (!g.active || g.finished || !g.hasClock || !g.clockRunning) continue
                val now = SystemClock.elapsedRealtime()
                val elapsed = (now - g.clockSyncedAt).coerceAtLeast(0)
                if (elapsed <= 0) continue
                val w = if (g.turn == "white") (g.wtimeMs - elapsed).coerceAtLeast(0) else g.wtimeMs
                val b = if (g.turn == "black") (g.btimeMs - elapsed).coerceAtLeast(0) else g.btimeMs
                if (w <= 0) {
                    finishTimeout(g, "black")
                } else if (b <= 0) {
                    finishTimeout(g, "white")
                } else {
                    game.value = g.copy(wtimeMs = w, btimeMs = b, clockSyncedAt = now)
                }
            }
        }
    }

    private fun isThreefold(initialFen: String, ucis: List<String>): Boolean {
        if (ucis.size < 4) return false
        val counts = HashMap<String, Int>()
        fun key(fen: String) = fen.split(' ').take(4).joinToString(" ")
        counts[key(ChessUtil.normalizeFen(initialFen))] = 1
        var fen = ChessUtil.normalizeFen(initialFen)
        for (u in ucis) {
            fen = ChessUtil.applyMove(fen, u) ?: return false
            val k = key(fen)
            val c = (counts[k] ?: 0) + 1
            counts[k] = c
            if (c >= 3) return true
        }
        return false
    }

    fun whiteName(g: LocalGameUi): String = when {
        g.mode == LocalMode.LOCAL -> "Белые"
        g.humanColor == "white" -> "Игрок"
        else -> "Stockfish (${engineLevelName(g.engineSkill)})"
    }

    fun blackName(g: LocalGameUi): String = when {
        g.mode == LocalMode.LOCAL -> "Чёрные"
        g.humanColor == "black" -> "Игрок"
        else -> "Stockfish (${engineLevelName(g.engineSkill)})"
    }

    fun resultPgn(g: LocalGameUi): String = when {
        g.status == "checkmate" || g.status == "timeout" || g.status == "resign" ->
            if (g.winner == "white") "1-0" else "0-1"
        g.finished -> "1/2-1/2"
        g.moves.lastOrNull()?.san?.endsWith("#") == true -> if (g.turn == "white") "0-1" else "1-0"
        else -> "*"
    }

    fun timeControlText(g: LocalGameUi): String =
        if (g.clockLimitSec > 0) "${g.clockLimitSec / 60}+${g.clockIncSec}" else "-"

    fun pgn(g: LocalGameUi): String = ChessUtil.pgn(
        initialFen = g.initialFen,
        ucis = g.moves.map { it.uci },
        white = whiteName(g),
        black = blackName(g),
        result = resultPgn(g),
        event = if (g.mode == LocalMode.ENGINE) "HighChess vs Stockfish" else "HighChess Local",
        timeControl = timeControlText(g),
    )

    private fun onFinished(g: LocalGameUi) {
        tickerJob?.cancel()
        tickerJob = null
        if (!g.savedToHistory) {
            val current = game.value
            val rec = GameRecord(
                pgn = pgn(g),
                white = whiteName(g),
                black = blackName(g),
                result = resultPgn(g),
                status = g.status,
                source = if (g.mode == LocalMode.ENGINE) "engine" else "local",
                moves = g.moves.map { it.uci },
                initialFen = g.initialFen,
                myColor = if (g.mode == LocalMode.ENGINE) g.humanColor else null,
                timeControl = timeControlText(g),
                engineLevel = if (g.mode == LocalMode.ENGINE) g.engineSkill else null,
            )
            history.add(rec)
            if (current != null && current.id == g.id) {
                game.value = current.copy(savedToHistory = true)
                persist(game.value!!)
            }
        }
        plugins.dispatch("game.end", snapshot(game.value ?: g))
        // движок больше не нужен до следующей партии — освобождаем память процесса
        scope.launch { runCatching { engine.quit() } }
    }

    fun snapshot(g: LocalGameUi): Map<String, Any?> = mapOf(
        "gameId" to g.id,
        "local" to true,
        "mode" to g.mode.name.lowercase(),
        "fen" to g.fen,
        "initialFen" to g.initialFen,
        "moves" to g.moves.map { it.uci },
        "lastMove" to g.lastMove,
        "turn" to g.turn,
        "myColor" to if (g.mode == LocalMode.ENGINE) g.humanColor else null,
        "myTurn" to (g.mode == LocalMode.ENGINE && g.turn == g.humanColor),
        "status" to g.status,
        "winner" to g.winner,
        "finished" to g.finished,
        "resultLabel" to g.resultLabel,
        "white" to mapOf("name" to whiteName(g), "title" to null, "rating" to 0),
        "black" to mapOf("name" to blackName(g), "title" to null, "rating" to 0),
        "wtime" to g.wtimeMs,
        "btime" to g.btimeMs,
        "rated" to false,
        "speed" to "local",
    )

    fun currentSnapshot(): Map<String, Any?>? = game.value?.let { snapshot(it) }

    // --- Сохранение и восстановление ---

    private fun persist(g: LocalGameUi) {
        try {
            val o = JSONObject()
            o.put("id", g.id)
            o.put("mode", g.mode.name)
            o.put("initialFen", g.initialFen)
            o.put("humanColor", g.humanColor)
            o.put("engineSkill", g.engineSkill)
            o.put("status", g.status)
            o.put("winner", g.winner ?: JSONObject.NULL)
            o.put("resultLabel", g.resultLabel)
            o.put("clockLimitSec", g.clockLimitSec)
            o.put("clockIncSec", g.clockIncSec)
            o.put("wtimeMs", g.wtimeMs)
            o.put("btimeMs", g.btimeMs)
            o.put("savedToHistory", g.savedToHistory)
            o.put("moves", JSONArray(g.moves.map { it.uci }))
            prefs.localGameJson = o.toString()
        } catch (e: Exception) {
            // игнорируем ошибку сохранения
        }
    }

    private fun restore() {
        val raw = prefs.localGameJson ?: return
        try {
            val o = JSONObject(raw)
            val mode = runCatching { LocalMode.valueOf(o.optString("mode", "LOCAL")) }.getOrDefault(LocalMode.LOCAL)
            val initialFen = o.optString("initialFen").ifBlank { ChessUtil.START_FEN }
            val arr = o.optJSONArray("moves") ?: JSONArray()
            val ucis = (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
            val moves = mutableListOf<LocalMove>()
            var fen = initialFen
            for (u in ucis) {
                val info = ChessUtil.moveInfo(fen, u) ?: break
                moves += LocalMove(
                    uci = info.uci, san = info.san, fenBefore = fen, fenAfter = info.fenAfter,
                    captured = info.captured != null, isCastle = info.isCastle,
                    isPromotion = info.isPromotion, isCheck = info.isCheck, isMate = info.isMate,
                )
                fen = info.fenAfter
            }
            val status = o.optString("status", "playing")
            val now = SystemClock.elapsedRealtime()
            val state = LocalGameUi(
                active = true,
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                mode = mode,
                initialFen = initialFen,
                fen = fen,
                moves = moves,
                humanColor = o.optString("humanColor", "white"),
                engineSkill = o.optInt("engineSkill", 5),
                status = status,
                winner = if (o.isNull("winner")) null else o.optString("winner").takeIf { it.isNotBlank() },
                resultLabel = o.optString("resultLabel"),
                clockLimitSec = o.optInt("clockLimitSec", 0),
                clockIncSec = o.optInt("clockIncSec", 0),
                wtimeMs = o.optLong("wtimeMs", 0),
                btimeMs = o.optLong("btimeMs", 0),
                clockSyncedAt = now,
                clockRunning = o.optInt("clockLimitSec", 0) > 0 && status == "playing",
                checkSquare = ChessUtil.checkSquare(fen),
                savedToHistory = o.optBoolean("savedToHistory", status != "playing"),
            )
            game.value = state
            if (status == "playing") restartTicker()
        } catch (e: Exception) {
            prefs.localGameJson = null
        }
    }
}

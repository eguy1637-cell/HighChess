package com.zetro.highchess.analysis

import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.PosStatus
import com.zetro.highchess.core.Prefs
import com.zetro.highchess.engine.ChessEngine
import com.zetro.highchess.engine.EngineLine
import com.zetro.highchess.game.LocalMove
import com.zetro.highchess.history.GameRecord
import com.zetro.highchess.history.HistoryStore
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class MoveAnalysis(
    val ply: Int,
    val uci: String,
    val san: String,
    val cls: MoveClass,
    val cpLoss: Int?,
    val whiteBefore: Int?,
    val whiteAfter: Int?,
    val bestUci: String?,
    val bestSan: String?,
    val depth: Int,
    val lines: List<EngineLine>,
    val customLabel: String? = null,
)

data class AnalysisUi(
    val active: Boolean = false,
    val recordId: String? = null,
    val title: String = "",
    val white: String = "",
    val black: String = "",
    val result: String = "",
    val initialFen: String = ChessUtil.START_FEN,
    val moves: List<LocalMove> = emptyList(),
    val currentPly: Int = 0,
    val items: List<MoveAnalysis> = emptyList(),
    val evals: List<Int?> = emptyList(),
    val running: Boolean = false,
    val progress: Int = 0,
    val total: Int = 0,
    val depth: Int = 0,
    val engineError: String? = null,
    val hasEngine: Boolean = true,
    val analysisDepth: Int = 14,
) {
    val currentFen: String
        get() = moves.getOrNull(currentPly - 1)?.fenAfter ?: initialFen
    val lastMoveUci: String?
        get() = if (currentPly > 0) moves.getOrNull(currentPly - 1)?.uci else null
    val currentEval: Int?
        get() = evals.getOrNull(currentPly)
    val currentLines: List<EngineLine>
        get() = items.getOrNull(currentPly)?.lines ?: emptyList()
}

/** Анализ партий: движок Stockfish, оценка каждого хода, классификация, график. */
class AnalysisController(
    private val engine: ChessEngine,
    private val prefs: Prefs,
    private val history: HistoryStore,
    private val plugins: PluginManager,
    private val scope: CoroutineScope,
) {
    val ui = MutableStateFlow(AnalysisUi())
    private var job: Job? = null

    fun openRecord(rec: GameRecord, autoAnalyze: Boolean = true) {
        cancel()
        val moves = buildMoves(rec.initialFen, rec.moves)
        val total = moves.size
        ui.value = AnalysisUi(
            active = true,
            recordId = rec.id,
            title = "${rec.white.ifBlank { "Белые" }} — ${rec.black.ifBlank { "Чёрные" }}".trim(' ', '—'),
            white = rec.white,
            black = rec.black,
            result = rec.result,
            initialFen = rec.initialFen,
            moves = moves,
            currentPly = 0,
            evals = List(total + 1) { null },
            total = total,
            hasEngine = engine.available,
            analysisDepth = prefs.analysisDepth.value,
        )
        dispatchStart()
        if (autoAnalyze) startAnalysis()
    }

    fun openPgn(text: String) {
        val parsed = ChessUtil.parsePgn(text) ?: run {
            ui.update { it.copy(engineError = "Не удалось разобрать PGN") }
            return
        }
        openUcis(parsed.initialFen, parsed.moves, parsed.white.ifBlank { "Белые" }, parsed.black.ifBlank { "Чёрные" }, parsed.result)
    }

    fun openFen(fen: String, white: String = "Белые", black: String = "Чёрные") {
        val norm = ChessUtil.normalizeFen(fen)
        openUcis(norm, emptyList(), white, black, "*")
    }

    fun openUcis(initialFen: String, ucis: List<String>, white: String, black: String, result: String, autoAnalyze: Boolean = true) {
        cancel()
        val moves = buildMoves(initialFen, ucis)
        ui.value = AnalysisUi(
            active = true,
            recordId = null,
            title = "$white — $black".trim(' ', '—').ifBlank { "Анализ позиции" },
            white = white,
            black = black,
            result = result,
            initialFen = initialFen,
            moves = moves,
            currentPly = 0,
            evals = List(moves.size + 1) { null },
            total = moves.size,
            hasEngine = engine.available,
            analysisDepth = prefs.analysisDepth.value,
        )
        dispatchStart()
        if (autoAnalyze && moves.isNotEmpty()) startAnalysis()
    }

    fun startAnalysis() {
        val base = ui.value
        if (!base.active) return
        if (base.moves.isEmpty()) {
            ui.update { it.copy(engineError = "В партии нет ходов для анализа. Импортируйте PGN или откройте сыгранную партию.") }
            return
        }
        if (!engine.available) {
            ui.update { it.copy(engineError = "Движок Stockfish не встроен в эту сборку — анализ недоступен.") }
            return
        }
        job?.cancel()
        val total = base.moves.size
        val depth = prefs.analysisDepth.value.coerceIn(4, 30)
        val multiPv = prefs.analysisMultiPv.value.coerceIn(1, 5)
        val ucis = base.moves.map { it.uci }
        ui.update {
            it.copy(
                running = true, progress = 0, total = total, engineError = null,
                items = emptyList(), evals = List(total + 1) { null }, depth = 0,
                hasEngine = true, analysisDepth = depth,
            )
        }
        job = scope.launch {
            try {
                if (!engine.start()) {
                    ui.update { it.copy(running = false, engineError = "Не удалось запустить Stockfish") }
                    return@launch
                }
                engine.configure(prefs.engineThreads.value, prefs.engineHash.value, 20)
                engine.newGame()
                val linesAt = arrayOfNulls<List<EngineLine>>(total + 1)
                val evals = arrayOfNulls<Int>(total + 1)
                for (p in 0..total) {
                    currentCoroutineContext().ensureActive()
                    val fenP = ChessUtil.applyMoveList(base.initialFen, ucis.take(p))
                    val status = ChessUtil.statusOf(fenP)
                    if (status != PosStatus.PLAYING) {
                        val side = ChessUtil.sideToMove(fenP)
                        evals[p] = when (status) {
                            PosStatus.CHECKMATE -> if (side == "white") -100_000 else 100_000
                            else -> 0
                        }
                        linesAt[p] = emptyList()
                    } else {
                        val res = engine.search(
                            fen = base.initialFen,
                            moves = ucis.take(p),
                            depth = depth,
                            multiPv = multiPv,
                            movetimeMs = 0,
                            skill = null,
                            onLine = { line ->
                                if (line.multipv == 1) {
                                    ui.update { cur ->
                                        if (cur.running) cur.copy(depth = maxOf(cur.depth, line.depth)) else cur
                                    }
                                }
                            },
                        )
                        linesAt[p] = res.lines
                        evals[p] = whiteScoreOf(res.lines.minByOrNull { it.multipv }, ChessUtil.sideToMove(fenP))
                    }
                    ui.update { cur ->
                        if (!cur.running) cur else cur.copy(progress = p + 1, evals = evals.toList())
                    }
                }
                currentCoroutineContext().ensureActive()
                val thresholds = ClassifyThresholds(
                    prefs.analysisInacc.value,
                    prefs.analysisMistake.value,
                    prefs.analysisBlunder.value,
                )
                val custom = plugins.classRules.value
                val items = ArrayList<MoveAnalysis>(total)
                for (p in 0 until total) {
                    currentCoroutineContext().ensureActive()
                    val mv = base.moves[p]
                    val linesP = linesAt[p] ?: emptyList()
                    val bestUci = linesP.minByOrNull { it.multipv }?.pv?.firstOrNull()
                    val bestSan = bestUci?.let { u -> runCatching { ChessUtil.sanAt(mv.fenBefore, u) }.getOrNull() }
                    val book = OpeningBook.isBook(base.initialFen, ucis.take(p), mv.uci)
                    var matchedRule: CustomClassRule? = null
                    val cls = MoveClassifier.classify(
                        ply = p,
                        uci = mv.uci,
                        san = mv.san,
                        fenBefore = mv.fenBefore,
                        fenAfter = mv.fenAfter,
                        linesBefore = linesP,
                        whiteBefore = evals[p],
                        whiteAfter = evals[p + 1],
                        thresholds = thresholds,
                        isBook = book,
                        customRules = custom,
                        onRuleMatch = { matchedRule = it },
                    )
                    val loss = if (evals[p] != null && evals[p + 1] != null) {
                        val sign = if (ChessUtil.sideToMove(mv.fenBefore) == "white") 1 else -1
                        ((evals[p]!! - evals[p + 1]!!) * sign).coerceAtLeast(0)
                    } else null
                    val item = MoveAnalysis(
                        ply = p, uci = mv.uci, san = mv.san, cls = cls, cpLoss = loss,
                        whiteBefore = evals[p], whiteAfter = evals[p + 1],
                        bestUci = bestUci, bestSan = bestSan,
                        depth = linesP.maxOfOrNull { it.depth } ?: 0,
                        lines = linesP.sortedBy { it.multipv },
                        customLabel = matchedRule?.label,
                    )
                    items += item
                    val snapshot = items.toList()
                    ui.update { cur -> if (!cur.running) cur else cur.copy(items = snapshot) }
                    plugins.dispatch(
                        "analysis.move",
                        mapOf(
                            "ply" to p, "uci" to mv.uci, "san" to mv.san,
                            "class" to cls.name.lowercase(), "cpLoss" to loss,
                            "eval" to evals[p + 1],
                        ),
                    )
                }
                if (plugins.hasNotation()) {
                    val withNotation = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        items.mapIndexed { idx, item ->
                            val mover = ChessUtil.sideToMove(base.moves[idx].fenBefore)
                            item.copy(san = plugins.formatNotation(item.san, item.uci, mover))
                        }
                    }
                    ui.update { it.copy(items = withNotation, running = false, progress = total + 1, depth = depth) }
                } else {
                    ui.update { it.copy(running = false, progress = total + 1, depth = depth) }
                }
                plugins.dispatch(
                    "analysis.complete",
                    mapOf(
                        "gameId" to base.recordId,
                        "moves" to items.map {
                            mapOf("ply" to it.ply, "uci" to it.uci, "san" to it.san, "class" to it.cls.name.lowercase(), "cpLoss" to it.cpLoss)
                        },
                        "evals" to evals.toList(),
                    ),
                )
            } catch (e: CancellationException) {
                ui.update { it.copy(running = false) }
                throw e
            } catch (e: Exception) {
                ui.update { it.copy(running = false, engineError = e.message ?: "Ошибка анализа") }
            }
        }
    }

    fun cancel() {
        job?.cancel()
        job = null
        runCatching { engine.stop() }
        ui.update { it.copy(running = false) }
        scope.launch { runCatching { engine.quit() } }
    }

    fun setPly(ply: Int) {
        val cur = ui.value
        if (!cur.active) return
        val p = ply.coerceIn(0, cur.moves.size)
        if (p == cur.currentPly) return
        ui.update { it.copy(currentPly = p) }
        plugins.dispatch("analysis.navigate", mapOf("ply" to p, "fen" to ui.value.currentFen))
    }

    fun clear() {
        cancel()
        ui.value = AnalysisUi()
    }

    fun saveAnalysisToHistory() {
        val cur = ui.value
        if (!cur.active || cur.moves.isEmpty() || cur.running) return
        val pgn = ChessUtil.pgn(
            initialFen = cur.initialFen,
            ucis = cur.moves.map { it.uci },
            white = cur.white.ifBlank { "Белые" },
            black = cur.black.ifBlank { "Чёрные" },
            result = cur.result.ifBlank { "*" },
            event = "Анализ HighChess",
        )
        val rec = GameRecord(
            id = cur.recordId ?: java.util.UUID.randomUUID().toString(),
            pgn = pgn,
            white = cur.white.ifBlank { "Белые" },
            black = cur.black.ifBlank { "Чёрные" },
            result = cur.result.ifBlank { "*" },
            status = "analysis",
            source = "analysis",
            moves = cur.moves.map { it.uci },
            initialFen = cur.initialFen,
        )
        history.add(rec)
        ui.update { it.copy(recordId = rec.id) }
    }

    fun isSaved(): Boolean = ui.value.recordId?.let { history.byId(it) != null } ?: false

    private fun dispatchStart() {
        val cur = ui.value
        plugins.dispatch(
            "analysis.start",
            mapOf("gameId" to cur.recordId, "moves" to cur.moves.map { it.uci }, "initialFen" to cur.initialFen),
        )
    }

    private fun buildMoves(initialFen: String, ucis: List<String>): List<LocalMove> {
        val out = ArrayList<LocalMove>(ucis.size)
        var fen = ChessUtil.normalizeFen(initialFen)
        for (u in ucis) {
            val info = ChessUtil.moveInfo(fen, u) ?: break
            out += LocalMove(
                uci = info.uci, san = info.san, fenBefore = fen, fenAfter = info.fenAfter,
                captured = info.captured != null, isCastle = info.isCastle,
                isPromotion = info.isPromotion, isCheck = info.isCheck, isMate = info.isMate,
            )
            fen = info.fenAfter
        }
        return out
    }
}

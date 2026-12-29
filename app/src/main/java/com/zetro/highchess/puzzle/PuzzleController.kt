package com.zetro.highchess.puzzle

import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.Prefs
import com.zetro.highchess.data.PuzzleData
import com.zetro.highchess.net.LichessApi
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject

data class PuzzleUi(
    val loading: Boolean = false,
    val puzzle: PuzzleData? = null,
    val fen: String = ChessUtil.START_FEN,
    val solutionIndex: Int = 0,
    val lastMove: String? = null,
    val status: String = "idle",
    val oriented: String = "white",
    val error: String? = null,
    val daily: Boolean = false,
    val tries: Int = 0,
    val difficulty: String = "normal",
    val theme: String? = null,
    val hintSquare: String? = null,
    val hintsUsed: Int = 0,
)

class PuzzleController(
    private val api: LichessApi,
    private val prefs: Prefs,
    private val plugins: PluginManager,
    private val scope: CoroutineScope,
) {
    val ui = MutableStateFlow(PuzzleUi())
    private var gen = 0

    fun loadNext(daily: Boolean = false, difficulty: String = prefs.puzzleDifficulty.value, theme: String? = null) {
        gen++
        val myGen = gen
        val cleanDifficulty = difficulty.takeIf { it in setOf("easiest", "easier", "normal", "harder", "hardest") } ?: "normal"
        val cleanTheme = theme?.trim()?.takeIf { it.isNotEmpty() }
        ui.value = PuzzleUi(loading = true, daily = daily, difficulty = cleanDifficulty, theme = cleanTheme)
        scope.launch {
            val path = if (daily) {
                "/api/puzzle/daily"
            } else {
                val q = buildString {
                    append("/api/puzzle/next?difficulty=").append(cleanDifficulty)
                    if (cleanTheme != null) append("&theme=").append(java.net.URLEncoder.encode(cleanTheme, "UTF-8"))
                }
                q
            }
            val res = withContext(Dispatchers.IO) {
                api.call("GET", path)
            }
            if (myGen != gen) return@launch
            if (!res.ok) {
                ui.value = ui.value.copy(loading = false, status = "error", error = "Не удалось загрузить задачу: ${res.message}")
                return@launch
            }
            try {
                val data = PuzzleData.parse(JSONObject(res.body))
                val fen = data.fen
                val orient = ChessUtil.sideToMove(fen)
                val state = PuzzleUi(
                    loading = false,
                    puzzle = data,
                    fen = fen,
                    solutionIndex = 0,
                    lastMove = data.lastMove.takeIf { it.isNotBlank() },
                    status = "playing",
                    oriented = orient,
                    daily = daily,
                    difficulty = cleanDifficulty,
                    theme = cleanTheme,
                )
                ui.value = state
                plugins.dispatch("puzzle.start", snapshot(state))
            } catch (e: Exception) {
                ui.value = ui.value.copy(loading = false, status = "error", error = "Ошибка задачи: ${e.message}")
            }
        }
    }

    fun retry() {
        val cur = ui.value
        val p = cur.puzzle ?: return
        gen++
        val reset = cur.copy(
            fen = p.fen,
            solutionIndex = 0,
            lastMove = p.lastMove.takeIf { it.isNotBlank() },
            status = "playing",
            tries = 0,
            hintSquare = null,
            hintsUsed = 0,
        )
        ui.value = reset
        plugins.dispatch("puzzle.start", snapshot(reset))
    }

    /** Подсказка: подсвечивает фигуру, которой нужно сделать следующий ход решения. */
    fun useHint(): String? {
        val cur = ui.value
        val p = cur.puzzle ?: return null
        if (cur.status != "playing") return null
        val expected = p.solution.getOrNull(cur.solutionIndex) ?: return null
        val from = expected.take(2).lowercase()
        val next = cur.copy(hintSquare = from, hintsUsed = cur.hintsUsed + 1)
        ui.value = next
        prefs.incPuzzleHint()
        return from
    }

    /** Описание текущего шага решения для подсказки (фигура и клетка). */
    fun hintPieceName(): String? {
        val cur = ui.value
        val sq = cur.hintSquare ?: return null
        val piece = ChessUtil.pieceAt(cur.fen, sq) ?: return null
        val color = if (piece.isUpperCase()) "белая" else "чёрная"
        val name = when (piece.uppercaseChar()) {
            'K' -> "король"
            'Q' -> "ферзь"
            'R' -> "ладья"
            'B' -> "слон"
            'N' -> "конь"
            else -> "пешка"
        }
        return "$color $name с клетки ${sq.uppercase()}"
    }

    fun tryMove(uci: String) {
        val cur = ui.value
        val p = cur.puzzle ?: return
        if (cur.status != "playing") return
        val expected = p.solution.getOrNull(cur.solutionIndex) ?: return
        if (!uci.equals(expected, true)) {
            val wrongFen = ChessUtil.applyMove(cur.fen, uci)
            val failed = cur.copy(
                fen = wrongFen ?: cur.fen,
                lastMove = uci,
                status = "wrong",
                tries = cur.tries + 1,
                hintSquare = null,
            )
            ui.value = failed
            prefs.incPuzzleFailed()
            prefs.recordPuzzleResult(p.id, false, p.themes.firstOrNull())
            plugins.dispatch("puzzle.failed", snapshot(failed) + mapOf("played" to uci))
            return
        }
        val nextFen = ChessUtil.applyMove(cur.fen, uci) ?: return
        var idx = cur.solutionIndex + 1
        if (idx >= p.solution.size) {
            val solved = cur.copy(fen = nextFen, lastMove = uci, solutionIndex = idx, status = "solved", hintSquare = null)
            ui.value = solved
            prefs.incPuzzleSolved()
            prefs.recordPuzzleResult(p.id, true, p.themes.firstOrNull())
            plugins.dispatch("puzzle.solved", snapshot(solved))
            return
        }
        val myGen = gen
        ui.value = cur.copy(fen = nextFen, lastMove = uci, solutionIndex = idx, status = "opponent", hintSquare = null)
        val reply = p.solution[idx]
        scope.launch {
            delay(350)
            if (myGen != gen) return@launch
            val after = ui.value
            val replyFen = ChessUtil.applyMove(after.fen, reply) ?: after.fen
            idx = after.solutionIndex + 1
            val solved = idx >= p.solution.size
            val next = after.copy(
                fen = replyFen,
                lastMove = reply,
                solutionIndex = idx,
                status = if (solved) "solved" else "playing",
            )
            ui.value = next
            if (solved) {
                prefs.incPuzzleSolved()
                prefs.recordPuzzleResult(p.id, true, p.themes.firstOrNull())
                plugins.dispatch("puzzle.solved", snapshot(next))
            }
        }
    }

    private fun snapshot(s: PuzzleUi): Map<String, Any?> {
        val p = s.puzzle
        return mapOf(
            "id" to (p?.id ?: ""),
            "fen" to s.fen,
            "sideToMove" to ChessUtil.sideToMove(s.fen),
            "lastMove" to s.lastMove,
            "status" to s.status,
            "solutionIndex" to s.solutionIndex,
            "solutionLength" to (p?.solution?.size ?: 0),
            "solution" to (p?.solution ?: emptyList<String>()),
            "rating" to (p?.rating ?: 0),
            "themes" to (p?.themes ?: emptyList<String>()),
            "daily" to s.daily,
            "oriented" to s.oriented,
            "difficulty" to s.difficulty,
            "theme" to s.theme,
            "hintsUsed" to s.hintsUsed,
        )
    }

    fun statusTextForSolve(): String = "Решено"

    fun currentSnapshot(): Map<String, Any?>? {
        val s = ui.value
        if (s.puzzle == null) return null
        return snapshot(s)
    }
}

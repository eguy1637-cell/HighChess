package com.zetro.highchess.engine

import kotlinx.coroutines.flow.StateFlow

/** Одна линия оценки от движка (UCI `info ... pv ...`). */
data class EngineLine(
    val multipv: Int = 1,
    val depth: Int = 0,
    val seldepth: Int = 0,
    val scoreCp: Int? = null,
    val scoreMate: Int? = null,
    val bound: Boolean = false,
    val nodes: Long = 0,
    val nps: Long = 0,
    val timeMs: Long = 0,
    val pv: List<String> = emptyList(),
) {
    /** Оценка в сантипешках с точки зрения стороны, которая ходит (для сортировки). */
    val sortScore: Int
        get() = when {
            scoreMate != null -> if (scoreMate > 0) 1_000_000 - scoreMate * 1000 else -1_000_000 - scoreMate * 1000
            scoreCp != null -> scoreCp
            else -> -2_000_000
        }

    val scoreText: String
        get() = when {
            scoreMate != null -> if (scoreMate > 0) "M$scoreMate" else "-M${-scoreMate}"
            scoreCp != null -> {
                val v = scoreCp / 100.0
                String.format(java.util.Locale.US, "%+.2f", v)
            }
            else -> "…"
        }
}

data class EngineSearchResult(
    val bestMove: String?,
    val ponder: String? = null,
    val lines: List<EngineLine> = emptyList(),
    val depth: Int = 0,
    val error: String? = null,
)

/**
 * Единый интерфейс шахматного движка. Реализация по умолчанию — Stockfish (UCI).
 * Плагины и будущие движки работают через этот же контракт.
 */
interface ChessEngine {
    val id: String
    val displayName: String
    val available: Boolean
    val status: StateFlow<String>

    /** Запуск процесса и UCI-рукопожатие. true — движок готов. */
    suspend fun start(): Boolean

    suspend fun configure(threads: Int, hashMb: Int, skill: Int)

    suspend fun newGame()

    /**
     * Поиск лучшего хода / анализа позиции.
     * @param fen начальная позиция
     * @param moves ходы UCI от начальной позиции
     * @param depth ограничение глубины (0 — без ограничения)
     * @param multiPv число линий (1..5)
     * @param movetimeMs ограничение времени на поиск (0 — без ограничения)
     * @param skill Skill Level 0..20 (null — не менять)
     */
    suspend fun search(
        fen: String,
        moves: List<String> = emptyList(),
        depth: Int = 0,
        multiPv: Int = 1,
        movetimeMs: Long = 0,
        skill: Int? = null,
        onLine: (EngineLine) -> Unit = {},
    ): EngineSearchResult

    /** Немедленно остановить текущий поиск (движок вернёт bestmove). */
    fun stop()

    /** Завершить процесс движка. */
    suspend fun quit()
}

package com.zetro.highchess.analysis

import com.zetro.highchess.core.ChessUtil

/**
 * Компактный встроенный дебютный справочник (начальная позиция).
 * Позиция считается теоретической, если её префикс есть в книге и сыгранный ход входит в список рекомендованных.
 */
object OpeningBook {
    private val book: Map<String, Set<String>> = mapOf(
        "" to setOf("e2e4", "d2d4", "g1f3", "c2c4", "b2b3", "f2f4", "g2g3"),
        "e2e4" to setOf("e7e5", "c7c5", "e7e6", "c7c6", "d7d5", "g8f6", "d7d6", "g7g6", "b8c6"),
        "e2e4 e7e5" to setOf("g1f3", "f1c4", "b1c3", "f2f4", "d2d3", "d2d4", "c2c3"),
        "e2e4 e7e5 g1f3" to setOf("b8c6", "g8f6", "d7d6"),
        "e2e4 e7e5 g1f3 b8c6" to setOf("f1b5", "f1c4", "d2d4", "b1c3", "d2d3"),
        "e2e4 e7e5 g1f3 b8c6 f1b5" to setOf("a7a6", "g8f6", "f8c5", "f8b4", "d7d6", "g8e7", "f7f5"),
        "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6" to setOf("b5a4", "b5c6"),
        "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4" to setOf("g8f6", "f8c5", "d7d6", "f7f5", "b7b5", "g8e7"),
        "e2e4 e7e5 g1f3 b8c6 f1b5 a7a6 b5a4 g8f6" to setOf("e1g1", "d2d3", "d2d4", "b1c3"),
        "e2e4 e7e5 g1f3 b8c6 f1b5 g8f6" to setOf("e1g1", "d2d3", "d2d4", "b1c3"),
        "e2e4 e7e5 g1f3 b8c6 f1c4" to setOf("f8c5", "g8f6", "d7d6"),
        "e2e4 e7e5 g1f3 b8c6 f1c4 f8c5" to setOf("c2c3", "d2d3", "b2b4", "b1c3", "d2d4"),
        "e2e4 e7e5 g1f3 b8c6 d2d4" to setOf("e5d4"),
        "e2e4 e7e5 g1f3 b8c6 d2d4 e5d4" to setOf("f3d4", "f1c4", "c2c3"),
        "e2e4 e7e5 g1f3 g8f6" to setOf("f3e5", "b1c3", "f1c4", "d2d4"),
        "e2e4 e7e5 g1f3 g8f6 f3e5" to setOf("d7d6", "d7d5", "b8c6"),
        "e2e4 e7e5 f1c4" to setOf("g8f6", "b8c6", "f8c5", "d7d6"),
        "e2e4 e7e5 b1c3" to setOf("g8f6", "b8c6", "f8b4", "f8c5", "d7d6"),
        "e2e4 e7e5 d2d4" to setOf("e5d4"),
        "e2e4 e7e5 f2f4" to setOf("e5f4", "d7d5", "f8c5"),
        "e2e4 c7c5" to setOf("g1f3", "b1c3", "c2c3", "d2d4", "g2g3", "c2c4", "d2d3"),
        "e2e4 c7c5 g1f3" to setOf("d7d6", "b8c6", "e7e6", "g8f6"),
        "e2e4 c7c5 g1f3 d7d6" to setOf("d2d4", "f1b5", "c2c3", "f1c4", "b1c3", "g1..."),
        "e2e4 c7c5 g1f3 d7d6 d2d4" to setOf("c5d4"),
        "e2e4 c7c5 g1f3 d7d6 d2d4 c5d4" to setOf("f3d4"),
        "e2e4 c7c5 g1f3 b8c6" to setOf("d2d4", "f1b5", "c2c3", "b1c3", "d2d3"),
        "e2e4 c7c5 g1f3 b8c6 d2d4" to setOf("c5d4"),
        "e2e4 c7c5 g1f3 b8c6 d2d4 c5d4" to setOf("f3d4"),
        "e2e4 c7c5 g1f3 e7e6" to setOf("d2d4", "c2c3", "b1c3", "d2d3"),
        "e2e4 c7c5 g1f3 e7e6 d2d4" to setOf("c5d4"),
        "e2e4 c7c5 g1f3 e7e6 d2d4 c5d4" to setOf("f3d4"),
        "e2e4 c7c5 b1c3" to setOf("b8c6", "d7d6", "e7e5", "g8f6", "e7e6"),
        "e2e4 c7c5 c2c3" to setOf("d7d5", "g8f6", "d7d6"),
        "e2e4 e7e6" to setOf("d2d4", "d2d3", "b1c3"),
        "e2e4 e7e6 d2d4" to setOf("d7d5", "g8f6"),
        "e2e4 e7e6 d2d4 d7d5" to setOf("b1c3", "b1d2", "e4e5", "e4d5"),
        "e2e4 c7c6" to setOf("d2d4", "b1c3", "g1f3"),
        "e2e4 c7c6 d2d4" to setOf("d7d5"),
        "e2e4 c7c6 d2d4 d7d5" to setOf("b1c3", "e4e5", "e4d5", "g1f3"),
        "e2e4 g8f6" to setOf("e4e5", "b1c3", "d2d3"),
        "e2e4 d7d5" to setOf("e4d5"),
        "e2e4 d7d6" to setOf("d2d4", "g1f3", "b1c3"),
        "e2e4 g7g6" to setOf("d2d4", "g1f3", "b1c3"),
        "e2e4 b8c6" to setOf("d2d4", "g1f3", "b1c3", "f1b5"),
        "d2d4" to setOf("g8f6", "d7d5", "e7e6", "f7f5", "c7c5", "d7d6", "g7g6"),
        "d2d4 d7d5" to setOf("c2c4", "g1f3", "c1f4", "e2e3", "c1g5", "b1c3"),
        "d2d4 d7d5 c2c4" to setOf("e7e6", "c7c6", "d5c4", "g8f6"),
        "d2d4 d7d5 c2c4 e7e6" to setOf("b1c3", "g1f3", "c4d5"),
        "d2d4 d7d5 c2c4 c7c6" to setOf("g1f3", "b1c3", "c4d5"),
        "d2d4 d7d5 c2c4 d5c4" to setOf("g1f3", "e2e4", "e2e3", "b1c3"),
        "d2d4 d7d5 c2c4 e7e6 b1c3" to setOf("g8f6", "f8e7", "c4d5"),
        "d2d4 d7d5 c2c4 e7e6 b1c3 g8f6" to setOf("c1g5", "g1f3", "e2e3", "c4d5"),
        "d2d4 d7d5 c2c4 e7e6 g1f3" to setOf("g8f6", "c7c6", "d5c4"),
        "d2d4 d7d5 g1f3" to setOf("g8f6", "e7e6", "c7c6", "c1f4", "c1g5"),
        "d2d4 d7d5 c1f4" to setOf("g8f6", "e7e6", "c7c5", "c7c6"),
        "d2d4 d7d5 c1g5" to setOf("g8f6", "e7e6", "c7c6"),
        "d2d4 d7d5 b1c3" to setOf("g8f6", "e7e6", "c7c6"),
        "d2d4 d7d5 e2e3" to setOf("g8f6", "e7e6", "c7c6"),
        "d2d4 g8f6" to setOf("c2c4", "g1f3", "c1g5", "c1f4", "g2g3"),
        "d2d4 g8f6 c2c4" to setOf("e7e6", "g7g6", "c7c5"),
        "d2d4 g8f6 c2c4 e7e6" to setOf("b1c3", "g1f3", "g2g3"),
        "d2d4 g8f6 c2c4 e7e6 b1c3" to setOf("f8b4", "d7d5", "c7c5", "f8e7"),
        "d2d4 g8f6 c2c4 e7e6 b1c3 f8b4" to setOf("e2e3", "d1c2", "g1f3", "c1g5"),
        "d2d4 g8f6 c2c4 e7e6 g1f3" to setOf("f8b4", "d7d5", "b7b6", "f8e7"),
        "d2d4 g8f6 c2c4 g7g6" to setOf("b1c3", "g1f3", "g2g3"),
        "d2d4 g8f6 c2c4 g7g6 b1c3" to setOf("f8g7", "d7d5", "c7c5"),
        "d2d4 g8f6 c2c4 g7g6 b1c3 f8g7" to setOf("e2e4", "g1f3", "g2g3"),
        "d2d4 g8f6 g1f3" to setOf("g7g6", "e7e6", "d7d5", "c7c5", "c1f4", "c1g5"),
        "d2d4 g8f6 c1g5" to setOf("e7e6", "c7c5", "g7g6", "d7d5"),
        "d2d4 g8f6 c1f4" to setOf("e7e6", "g7g6", "d7d5", "c7c5"),
        "d2d4 e7e6" to setOf("c2c4", "g1f3", "c1f4"),
        "d2d4 e7e6 c2c4" to setOf("f7f5", "g8f6", "d7d5"),
        "d2d4 e7e6 c2c4 g8f6" to setOf("b1c3", "g1f3", "g2g3"),
        "d2d4 f7f5" to setOf("g1f3", "c2c4", "c1g5", "b1c3", "g2g3"),
        "d2d4 c7c5" to setOf("d4d5", "g1f3", "e2e3", "c2c4"),
        "d2d4 c7c5 d4d5" to setOf("g8f6", "e7e5", "b7b5", "f7f5", "d7d6"),
        "d2d4 c7c5 g1f3" to setOf("c5d4", "d7d5", "e7e6", "b8c6", "g8f6"),
        "d2d4 c7c5 e2e3" to setOf("g8f6", "e7e6", "d7d5", "c5d4"),
        "d2d4 g7g6" to setOf("c2c4", "e2e4", "g1f3", "b1c3"),
        "d2d4 d7d6" to setOf("e2e4", "c2c4", "g1f3"),
        "d2d4 b8c6" to setOf("d4d5", "g1f3", "e2e4", "c2c4"),
        "c2c4" to setOf("e7e5", "c7c5", "g8f6", "e7e6", "c7c6", "g7g6", "b7b6", "f7f5"),
        "c2c4 e7e5" to setOf("b1c3", "g2g3", "g1f3", "d2d3"),
        "c2c4 g8f6" to setOf("b1c3", "g2g3", "g1f3", "d2d4", "b2b3"),
        "c2c4 c7c5" to setOf("b1c3", "g1f3", "g2g3", "d2d4", "e2e3"),
        "c2c4 e7e6" to setOf("d2d4", "g1f3", "b1c3", "g2g3", "b2b3"),
        "c2c4 c7c6" to setOf("d2d4", "g1f3", "b1c3"),
        "c2c4 g7g6" to setOf("d2d4", "b1c3", "g2g3", "g1f3"),
        "c2c4 b7b6" to setOf("d2d4", "b1c3", "g1f3", "g2g3"),
        "c2c4 f7f5" to setOf("g2g3", "b1c3", "g1f3", "d2d4"),
        "g1f3" to setOf("g8f6", "d7d5", "c7c5", "d7d6", "b8c6", "f7f5"),
        "g1f3 g8f6" to setOf("c2c4", "d2d4", "g2g3", "b2b3", "b1c3"),
        "g1f3 d7d5" to setOf("d2d4", "c2c4", "g2g3", "b2b3", "d2d3"),
        "g1f3 c7c5" to setOf("c2c4", "e2e4", "d2d4", "g2g3", "b2b3"),
        "g1f3 d7d6" to setOf("d2d4", "e2e4", "c2c4", "g2g3"),
        "g1f3 b8c6" to setOf("d2d4", "e2e4", "c2c4", "g2g3"),
        "g1f3 f7f5" to setOf("d2d3", "g2g3", "c2c4"),
        "b2b3" to setOf("d7d5", "g8f6", "e7e5", "c7c5"),
        "g2g3" to setOf("d7d5", "g8f6", "e7e5", "c7c5"),
        "f2f4" to setOf("d7d5", "g8f6"),
    )

    /** Является ли ход теоретическим для данной позиции (только для партий из начальной расстановки). */
    fun isBook(initialFen: String, movesBefore: List<String>, uci: String): Boolean {
        if (ChessUtil.normalizeFen(initialFen) != ChessUtil.START_FEN) return false
        if (movesBefore.size > 16) return false
        val prefix = movesBefore.joinToString(" ").lowercase()
        val allowed = book[prefix] ?: return false
        return uci.lowercase() in allowed
    }

    /** Все теоретические ходы для позиции (пусто, если позиции нет в книге). */
    fun movesFor(movesBefore: List<String>): Set<String> = book[movesBefore.joinToString(" ").lowercase()] ?: emptySet()
}

package com.zetro.highchess.game

import com.zetro.highchess.core.ChessUtil

/** Узел условного плана Multi-Premove: мой ход и ветви по ответу соперника (UCI или "*"). */
data class PremoveNode(
    val myMove: String,
    val branches: Map<String, PremoveNode> = emptyMap(),
)

/** Результат проверки первого премува при наступлении моего хода. */
sealed interface PremoveResolution {
    /** Пременов не задан или сейчас не мой ход — ничего не делаем. */
    data object Idle : PremoveResolution

    /** Первый премув легален; нужно сыграть [uci] (с превращением в ферзя при необходимости). */
    data class Play(val uci: String, val remaining: List<String>, val conditional: Map<String, PremoveNode> = emptyMap()) : PremoveResolution

    /** Первый премув невозможен в новой позиции — очередь сбрасывается. */
    data class Cancelled(val reason: String) : PremoveResolution
}

/**
 * Планировщик премувов (Premove и Multi-Premove).
 *
 * Пременов — ход, заранее составленный на ход соперника. Очередь хранит мои ходы;
 * при каждом обновлении позиции первый ход очереди проверяется на легальность по новой
 * позиции (ревалидация). Если он легален — играется автоматически, остальные остаются
 * в очереди. Если нет — вся очередь снимается с уведомлением пользователя.
 *
 * Условные планы ([PremoveNode]) позволяют задать разные очереди под разные ответы
 * соперника: ветвь выбирается по его сыгранному ходу, иначе используется ветвь "*".
 */
object PremovePlanner {
    const val MAX_QUEUE = 12
    const val ANY_REPLY = "*"

    /** Проверяет, что ход-пременов составлен из корректных полей и ходит своей фигурой. */
    fun canQueue(fen: String, myColor: String?, uci: String): Boolean {
        if (myColor == null) return false
        val clean = uci.trim().lowercase()
        if (!Regex("^[a-h][1-8][a-h][1-8][qrbn]?$").matches(clean)) return false
        val from = clean.substring(0, 2)
        val to = clean.substring(2, 4)
        if (from == to) return false
        val piece = ChessUtil.pieceAt(fen, from) ?: return false
        val mine = (myColor == "white") == piece.isUpperCase()
        if (!mine) return false
        val target = ChessUtil.pieceAt(fen, to)
        if (target != null && ((myColor == "white") == target.isUpperCase())) return false
        return true
    }

    fun queue(fen: String, myColor: String?, existing: List<String>, uci: String): List<String> {
        if (existing.size >= MAX_QUEUE) return existing
        if (!canQueue(fen, myColor, uci)) return existing
        val clean = uci.trim().lowercase()
        if (existing.lastOrNull() == clean) return existing
        return existing + clean
    }

    /**
     * Ревалидирует очередь при новой позиции.
     * @param fen текущая позиция с сервера
     * @param myColor цвет игрока
     * @param queue очередь моих премувов
     * @param myTurn мой ли ход сейчас
     */
    fun resolve(
        fen: String,
        myColor: String?,
        queue: List<String>,
        myTurn: Boolean,
    ): PremoveResolution {
        if (myColor == null || queue.isEmpty() || !myTurn) return PremoveResolution.Idle
        if (ChessUtil.sideToMove(fen) != myColor) return PremoveResolution.Idle
        val first = queue.first()
        val legal = ChessUtil.legalMoves(fen)
        val match = when {
            first in legal -> first
            // Превращение пешки: премув без фигуры превращения становится ферзём.
            first.length == 4 -> legal.firstOrNull { it.startsWith(first) && it.length == 5 && it.endsWith("q") }
            else -> null
        } ?: return PremoveResolution.Cancelled("Пременов $first невозможен в новой позиции — очередь снята")
        return PremoveResolution.Play(match, queue.drop(1))
    }

    /** Выбирает ветвь условного плана по сыгранному ходу соперника. */
    fun selectBranch(branches: Map<String, PremoveNode>, opponentMove: String?): PremoveNode? {
        if (branches.isEmpty()) return null
        val move = opponentMove?.trim()?.lowercase()
        if (move != null) branches[move]?.let { return it }
        branches.entries.firstOrNull { it.key == ANY_REPLY }?.let { return it.value }
        return null
    }

    /**
     * Строит условный план из шагов: пары (ожидаемый ход соперника или null для «любого», мой ход).
     * Возвращает корневой узел-держатель ветвей: выбор ветви по ответу соперника даёт узел
     * с моим премувом, а его [PremoveNode.branches] используются для следующего ответа.
     */
    fun buildPlan(steps: List<Pair<String?, String>>): PremoveNode? {
        if (steps.isEmpty()) return null
        if (steps.any { it.second.isBlank() }) return null
        fun chain(list: List<Pair<String?, String>>): PremoveNode {
            val (_, move) = list.first()
            if (list.size == 1) return PremoveNode(move.lowercase())
            val next = list[1]
            val key = next.first?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: ANY_REPLY
            return PremoveNode(move.lowercase(), mapOf(key to chain(list.drop(1))))
        }
        val firstKey = steps.first().first?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: ANY_REPLY
        return PremoveNode("", mapOf(firstKey to chain(steps)))
    }

    /**
     * Применяет условный план к текущей позиции на моём ходу: возвращает ход для игры
     * и остаточное дерево. Если ход нелегален — Cancelled.
     */
    fun resolveNode(
        fen: String,
        myColor: String?,
        node: PremoveNode?,
        myTurn: Boolean,
    ): PremoveResolution {
        if (node == null || node.myMove.isBlank() || myColor == null || !myTurn) return PremoveResolution.Idle
        return when (val r = resolve(fen, myColor, listOf(node.myMove), true)) {
            is PremoveResolution.Play -> PremoveResolution.Play(r.uci, emptyList(), node.branches)
            is PremoveResolution.Cancelled -> r
            PremoveResolution.Idle -> PremoveResolution.Idle
        }
    }
}

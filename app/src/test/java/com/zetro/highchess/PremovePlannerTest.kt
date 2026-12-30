package com.zetro.highchess

import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.game.PremoveNode
import com.zetro.highchess.game.PremovePlanner
import com.zetro.highchess.game.PremoveResolution
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PremovePlannerTest {
    private val start = ChessUtil.START_FEN
    // После 1.e4 e5 — ход белых.
    private val afterE4E5 = ChessUtil.applyMoves(start, "e2e4 e7e5")

    @Test
    fun queueValidatesOwnPieceAndDestination() {
        // Ходит белый: после e2e4 ход чёрных.
        val afterE4 = ChessUtil.applyMove(start, "e2e4")!!
        assertTrue(PremovePlanner.canQueue(afterE4, "white", "g1f3"))
        assertTrue(PremovePlanner.canQueue(afterE4, "white", "f1c4"))
        // Нельзя премувить чужую фигуру, свою клетку, кривой формат.
        assertFalse(PremovePlanner.canQueue(afterE4, "white", "g8f6"))
        assertFalse(PremovePlanner.canQueue(afterE4, "white", "d2d3"))
        assertFalse(PremovePlanner.canQueue(afterE4, "white", "e4e5x"))
        assertFalse(PremovePlanner.canQueue(afterE4, "white", "g1g1"))
        assertFalse(PremovePlanner.canQueue(afterE4, null, "g1f3"))

        val q1 = PremovePlanner.queue(afterE4, "white", emptyList(), "g1f3")
        assertEquals(listOf("g1f3"), q1)
        // Повтор подряд не дублируется.
        assertEquals(q1, PremovePlanner.queue(afterE4, "white", q1, "g1f3"))
        // Очередь ограничена.
        val full = List(PremovePlanner.MAX_QUEUE) { "g1f3" }
        assertEquals(full, PremovePlanner.queue(afterE4, "white", full, "f1c4"))
    }

    @Test
    fun resolvePlaysLegalPremoveAndKeepsQueue() {
        val res = PremovePlanner.resolve(afterE4E5, "white", listOf("g1f3", "f1c4", "e1g1"), true)
        assertTrue(res is PremoveResolution.Play)
        res as PremoveResolution.Play
        assertEquals("g1f3", res.uci)
        assertEquals(listOf("f1c4", "e1g1"), res.remaining)
    }

    @Test
    fun resolveCancelsWhenPremoveBecameIllegal() {
        // Белый премувит d2d4, но после e5 ход d2d4 легален; возьмём заведомо нелегальный f1f3.
        val res = PremovePlanner.resolve(afterE4E5, "white", listOf("f1f3", "g1f3"), true)
        assertTrue(res is PremoveResolution.Cancelled)
        res as PremoveResolution.Cancelled
        assertTrue(res.reason.contains("f1f3"))
        // Пока не мой ход или очередь пуста — ничего не делаем.
        assertEquals(PremoveResolution.Idle, PremovePlanner.resolve(afterE4, "white", listOf("g1f3"), false))
        assertEquals(PremoveResolution.Idle, PremovePlanner.resolve(afterE4E5, "white", emptyList(), true))
        assertEquals(PremoveResolution.Idle, PremovePlanner.resolve(afterE4E5, "black", listOf("g8f6"), false))
    }

    @Test
    fun resolveAutoPromotesToQueen() {
        // Белая пешка b7 может превратиться; премув b7b8 без фигуры -> b7b8q.
        val fen = "7k/1P6/8/8/8/8/8/K7 w - - 0 1"
        val res = PremovePlanner.resolve(fen, "white", listOf("b7b8"), true)
        assertTrue(res is PremoveResolution.Play)
        assertEquals("b7b8q", (res as PremoveResolution.Play).uci)
    }

    @Test
    fun resolveCancelsBlockedPremove() {
        // После 1.e4 d5 2.e5 f5 у белого конь g1 не может пойти на f3? Может.
        // Возьмём позицию, где поле e2 занято: премув e2e4 невозможен (пешки нет на e2).
        val fen = "rnbqkbnr/pppp1ppp/8/4p3/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"
        val res = PremovePlanner.resolve(fen, "white", listOf("e2e4"), true)
        assertTrue(res is PremoveResolution.Cancelled)
    }

    @Test
    fun conditionalPlanSelectsBranchByOpponentReply() {
        // После 1.e4 e5: если соперник сыграет Nc6 — играем Bb5, иначе (любой ответ) — Nf3.
        val root = PremoveNode(
            "",
            mapOf(
                "b8c6" to PremoveNode("f1b5"),
                PremovePlanner.ANY_REPLY to PremoveNode("g1f3"),
            ),
        )
        val node = PremovePlanner.selectBranch(root.branches, "b8c6")
        assertNotNull(node)
        assertEquals("f1b5", node!!.myMove)
        // Неизвестный ответ -> ветвь "*".
        val fallback = PremovePlanner.selectBranch(root.branches, "g8f6")
        assertNotNull(fallback)
        assertEquals("g1f3", fallback!!.myMove)
        // Ветвь выбрана — проверяем легальность в актуальной позиции.
        val fen = ChessUtil.applyMoves(start, "e2e4 e7e5 g1f3 b8c6")
        val res = PremovePlanner.resolveNode(fen, "white", node, true)
        assertTrue(res is PremoveResolution.Play)
        res as PremoveResolution.Play
        assertEquals("f1b5", res.uci)
        assertNull(PremovePlanner.selectBranch(emptyMap(), "b8c6"))
        assertNull(PremovePlanner.buildPlan(emptyList()))
        // Узел-держатель без собственного хода не играется.
        assertEquals(PremoveResolution.Idle, PremovePlanner.resolveNode(fen, "white", root, true))
    }

    @Test
    fun multiStepConditionalPlanUsesNextBranches() {
        // Если после 1.e4 соперник сыграет e5 — играем Nf3; затем если Nc6 — играем Bb5.
        val two = PremovePlanner.buildPlan(
            listOf(
                "e7e5" to "g1f3",
                "b8c6" to "f1b5",
            ),
        )!!
        val afterE5 = PremovePlanner.selectBranch(two.branches, "e7e5")!!
        assertEquals("g1f3", afterE5.myMove)
        // Пока ходит соперник (после e2e4), план ещё не применяется.
        assertEquals(PremoveResolution.Idle, PremovePlanner.resolveNode(ChessUtil.applyMove(start, "e2e4")!!, "white", afterE5, false))
        val play1 = PremovePlanner.resolveNode(afterE4E5, "white", afterE5, true) as PremoveResolution.Play
        assertEquals("g1f3", play1.uci)
        val nextNode = PremovePlanner.selectBranch(play1.conditional, "b8c6")
        assertNotNull(nextNode)
        assertEquals("f1b5", nextNode!!.myMove)
        // Если соперник сыграл не Nc6 — ветви нет, продолжение не задано.
        assertNull(PremovePlanner.selectBranch(play1.conditional, "d7d6"))
        val fenAfter = ChessUtil.applyMoves(start, "e2e4 e7e5 g1f3 b8c6")
        val play2 = PremovePlanner.resolveNode(fenAfter, "white", nextNode, true) as PremoveResolution.Play
        assertEquals("f1b5", play2.uci)
        // Нелегальный в новой позиции условный ход отменяет план.
        val blocked = PremoveNode("e2e4")
        assertTrue(PremovePlanner.resolveNode(afterE4E5, "white", blocked, true) is PremoveResolution.Cancelled)
    }
}

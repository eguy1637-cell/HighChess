package com.zetro.highchess

import com.zetro.highchess.analysis.ClassifyThresholds
import com.zetro.highchess.analysis.CustomClassRule
import com.zetro.highchess.data.PuzzleData
import com.zetro.highchess.data.parseAccount
import org.json.JSONObject
import com.zetro.highchess.analysis.MoveClass
import com.zetro.highchess.analysis.MoveClassifier
import com.zetro.highchess.analysis.OpeningBook
import com.zetro.highchess.analysis.whiteScoreOf
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.PosStatus
import com.zetro.highchess.engine.EngineLine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoreLogicTest {
    private val start = ChessUtil.START_FEN

    @Test
    fun startPositionHasTwentyLegalMoves() {
        assertEquals(20, ChessUtil.legalMoves(start).size)
        assertTrue(ChessUtil.legalMoves(start).contains("e2e4"))
        assertTrue(ChessUtil.legalMoves(start).contains("g1f3"))
    }

    @Test
    fun applyMoveUpdatesFenAndTurn() {
        val fen = ChessUtil.applyMove(start, "e2e4")
        assertNotNull(fen)
        assertEquals("black", ChessUtil.sideToMove(fen!!))
        assertNull(ChessUtil.applyMove(start, "e2e5"))
    }

    @Test
    fun illegalMoveIsRejected() {
        assertNull(ChessUtil.applyMove(start, "e2e5"))
        assertNull(ChessUtil.applyMove(start, "a1a8"))
    }

    @Test
    fun promotionIsGenerated() {
        val fen = "7k/P7/8/8/8/8/8/K7 w - - 0 1"
        val uci = ChessUtil.findLegalUci(fen, "a7", "a8", "q")
        assertEquals("a7a8q", uci)
        val after = ChessUtil.applyMove(fen, "a7a8q")
        assertNotNull(after)
        assertEquals('Q', ChessUtil.pieceAt(after!!, "a8"))
    }

    @Test
    fun sanIsCorrect() {
        assertEquals("Nf3", ChessUtil.sanAt(start, "g1f3"))
        assertEquals("e4", ChessUtil.sanAt(start, "e2e4"))
        val sans = ChessUtil.sanList(start, listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5"))
        assertEquals(listOf("e4", "e5", "Nf3", "Nc6", "Bb5"), sans)
    }

    @Test
    fun mateAndStalemateDetection() {
        val mate = "rnb1kbnr/pppp1ppp/8/4p3/6Pq/5P2/PPPPP2P/RNBQKBNR w KQkq - 1 3"
        assertEquals(PosStatus.CHECKMATE, ChessUtil.statusOf(mate))
        assertTrue(ChessUtil.isMated(mate))
        val stalemate = "k7/8/1Q6/8/8/8/8/K7 b - - 0 1"
        assertEquals(PosStatus.STALEMATE, ChessUtil.statusOf(stalemate))
        assertTrue(ChessUtil.isStalemate(stalemate))
    }

    @Test
    fun moveListReturnsStartingBoard() {
        val moves = listOf("g1f3", "g8f6", "f3g1", "f6g8")
        val fen = ChessUtil.applyMoveList(start, moves)
        assertTrue(fen.startsWith("rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 4 3"))
    }

    @Test
    fun pgnRoundTrip() {
        val ucis = listOf("e2e4", "e7e5", "g1f3", "b8c6", "f1b5", "a7a6")
        val pgn = ChessUtil.pgn(start, ucis, "White", "Black", "1-0", timeControl = "300+0")
        assertTrue(pgn.contains("[White \"White\"]"))
        assertTrue(pgn.contains("1. e4 e5 2. Nf3 Nc6 3. Bb5 a6 1-0"))
        val parsed = ChessUtil.parsePgn(pgn)
        assertNotNull(parsed)
        assertEquals(ucis, parsed!!.moves)
        assertEquals("1-0", parsed.result)
        assertEquals("White", parsed.white)
        assertEquals("Black", parsed.black)
    }

    @Test
    fun pgnWithFenAndComments() {
        val text = """
            [Event "Test"]
            [FEN "7k/P7/8/8/8/8/8/K7 w - - 0 1"]
            [SetUp "1"]
            [White "A"]
            [Black "B"]

            1. a8=Q+ {превращение} Kh7 2. Qg8+ Kh6 1/2-1/2
        """.trimIndent()
        val parsed = ChessUtil.parsePgn(text)
        assertNotNull(parsed)
        assertEquals("7k/P7/8/8/8/8/8/K7 w - - 0 1", parsed!!.initialFen)
        assertEquals(listOf("a7a8q", "h8h7", "a8g8", "h7h6"), parsed.moves)
        assertEquals("1/2-1/2", parsed.result)
    }

    @Test
    fun parseInvalidPgnReturnsNull() {
        assertNull(ChessUtil.parsePgn("hello world"))
        assertNull(ChessUtil.parsePgn(""))
    }

    @Test
    fun bookMovesDetected() {
        assertTrue(OpeningBook.isBook(start, emptyList(), "e2e4"))
        assertTrue(OpeningBook.isBook(start, listOf("e2e4"), "e7e5"))
        assertFalse(OpeningBook.isBook(start, listOf("e2e4"), "a7a5"))
        assertFalse(OpeningBook.isBook(start, listOf("a2a3"), "a7a6"))
        // С нестандартной позиции книга не применяется
        assertFalse(OpeningBook.isBook("7k/P7/8/8/8/8/8/K7 w - - 0 1", emptyList(), "a7a8q"))
    }

    private fun line(cp: Int? = null, mate: Int? = null, pv: List<String> = listOf("e2e4"), multipv: Int = 1) =
        EngineLine(multipv = multipv, depth = 12, scoreCp = cp, scoreMate = mate, pv = pv)

    @Test
    fun whiteScorePerspective() {
        assertEquals(50, whiteScoreOf(line(cp = 50), "white"))
        assertEquals(-50, whiteScoreOf(line(cp = 50), "black"))
        assertTrue(whiteScoreOf(line(mate = 3), "white")!! > 90_000)
        assertTrue(whiteScoreOf(line(mate = 3), "black")!! < -90_000)
    }

    @Test
    fun classifierBestAndBlunder() {
        val fenBefore = start
        val fenAfter = ChessUtil.applyMove(start, "e2e4")!!
        val best = MoveClassifier.classify(
            ply = 0, uci = "e2e4", san = "e4", fenBefore = fenBefore, fenAfter = fenAfter,
            linesBefore = listOf(line(cp = 20, pv = listOf("e2e4"))),
            whiteBefore = 20, whiteAfter = 20,
        )
        assertEquals(MoveClass.BEST, best)

        val blunder = MoveClassifier.classify(
            ply = 0, uci = "e2e4", san = "e4", fenBefore = fenBefore, fenAfter = fenAfter,
            linesBefore = listOf(line(cp = 20, pv = listOf("d2d4"))),
            whiteBefore = 20, whiteAfter = -400,
        )
        assertEquals(MoveClass.BLUNDER, blunder)
    }

    @Test
    fun classifierThresholdsAndBook() {
        val fenBefore = start
        val fenAfter = ChessUtil.applyMove(start, "e2e4")!!
        fun cls(lossBefore: Int, lossAfter: Int, book: Boolean = false, bestPv: String = "d2d4", uci: String = "e2e4") =
            MoveClassifier.classify(
                ply = 0, uci = uci, san = "e4", fenBefore = fenBefore, fenAfter = fenAfter,
                linesBefore = listOf(line(cp = 20, pv = listOf(bestPv))),
                whiteBefore = lossBefore, whiteAfter = lossAfter,
                thresholds = ClassifyThresholds(50, 100, 250),
                isBook = book,
            )
        assertEquals(MoveClass.BOOK, cls(20, 20, book = true, bestPv = "e2e4"))
        assertEquals(MoveClass.EXCELLENT, cls(20, 15))
        assertEquals(MoveClass.GOOD, cls(20, -20))
        assertEquals(MoveClass.INACCURACY, cls(20, -40))
        assertEquals(MoveClass.MISTAKE, cls(20, -150))
        assertEquals(MoveClass.BLUNDER, cls(20, -400))
    }

    @Test
    fun classifierForcedMove() {
        val fen = "7k/8/5K2/8/8/8/8/6Q1 b - - 0 1"
        val legal = ChessUtil.legalMoves(fen)
        assertEquals(listOf("h8h7"), legal)
        val after = ChessUtil.applyMove(fen, "h8h7")!!
        val res = MoveClassifier.classify(
            ply = 30, uci = "h8h7", san = "Kh7", fenBefore = fen, fenAfter = after,
            linesBefore = listOf(line(cp = -500, pv = listOf("h8h7"))),
            whiteBefore = 500, whiteAfter = 500,
        )
        assertEquals(MoveClass.FORCED, res)
    }

    @Test
    fun classifierOnlyMoveAndBrilliant() {
        val fenBefore = start
        val fenAfter = ChessUtil.applyMove(start, "e2e4")!!
        // Единственный ход: лучший ход сильно отрывается от второго, но не мат и не жертва.
        val only = MoveClassifier.classify(
            ply = 10, uci = "e2e4", san = "e4", fenBefore = fenBefore, fenAfter = fenAfter,
            linesBefore = listOf(
                line(cp = 40, pv = listOf("e2e4"), multipv = 1),
                line(cp = -250, pv = listOf("d2d4"), multipv = 2),
            ),
            whiteBefore = 40, whiteAfter = 40,
        )
        assertEquals(MoveClass.ONLY, only)

        // Жертва ферзя: Qh5 атакован конём f6 и ничем не защищён.
        val sacrificeFen = "rnbqkb1r/pppppp1p/5n2/6p1/4P3/8/PPPP1PPP/RNBQKBNR w KQkq - 0 1"
        val afterSac = ChessUtil.applyMove(sacrificeFen, "d1h5")
        assertNotNull(afterSac)
        val brilliant = MoveClassifier.classify(
            ply = 6, uci = "d1h5", san = "Qh5", fenBefore = sacrificeFen, fenAfter = afterSac!!,
            linesBefore = listOf(line(cp = 30, pv = listOf("d1h5"))),
            whiteBefore = 30, whiteAfter = 30,
        )
        assertEquals(MoveClass.BRILLIANT, brilliant)
    }

    @Test
    fun materialAndAttackerHelpers() {
        assertEquals(0, ChessUtil.materialScore(start))
        assertEquals(1, ChessUtil.materialScore("rnbqkbnr/ppppppp1/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"))
        assertEquals(0, ChessUtil.materialScore("rnbqkbnr/pppppppp/8/8/4P3/8/PPPP1PPP/RNBQKBNR b KQkq - 0 1"))
        // В начальной позиции поле e4 атакуется белыми (пешка d? нет) — d2d4? e4 атакуется пешкой d3/f3? Нет.
        assertEquals(0, ChessUtil.minAttackerValue(start, "e4", "white"))
        // Поле d4 в начальной позиции не атаковано; поле e5 атаковано белым конём f3? Нет, коня ещё нет.
        // В позиции после 1. e4 пешка e4 атакует d5 и f5.
        val afterE4 = ChessUtil.applyMove(start, "e2e4")!!
        assertEquals(1, ChessUtil.minAttackerValue(afterE4, "d5", "white"))
        assertEquals(1, ChessUtil.minAttackerValue(afterE4, "d5", "white"))
    }

    @Test
    fun customClassifierRuleWinsOverBuiltinAndReportsMatch() {
        val rule = CustomClassRule(
            id = "my_blunder",
            label = "Зевок по-своему",
            result = MoveClass.BLUNDER,
        ) { _, _, _, _, _, _, cpLoss -> (cpLoss ?: 0) >= 100 }
        var matched: CustomClassRule? = null
        val result = MoveClassifier.classify(
            ply = 1, uci = "e2e4", san = "e4", fenBefore = start,
            fenAfter = ChessUtil.applyMove(start, "e2e4")!!,
            linesBefore = listOf(line(cp = 0)),
            whiteBefore = 0, whiteAfter = -400,
            customRules = listOf(rule),
            onRuleMatch = { matched = it },
        )
        assertEquals(MoveClass.BLUNDER, result)
        assertEquals("my_blunder", matched?.id)
        assertEquals("Зевок по-своему", matched?.label)
    }

    @Test
    fun fallingCustomRuleIsIgnored() {
        val bad = CustomClassRule(id = "broken", label = "Сломанное", result = MoveClass.BRILLIANT) { _, _, _, _, _, _, _ ->
            throw IllegalStateException("boom")
        }
        val result = MoveClassifier.classify(
            ply = 1, uci = "e2e4", san = "e4", fenBefore = start,
            fenAfter = ChessUtil.applyMove(start, "e2e4")!!,
            linesBefore = listOf(line(cp = 0, pv = listOf("e2e4"))),
            whiteBefore = 0, whiteAfter = 0,
            customRules = listOf(bad),
        )
        assertEquals(MoveClass.BEST, result)
    }

    @Test
    fun accountParsingReadsNamesRatingsAndFlags() {
        val json = JSONObject(
            """{"id":"test","username":"TestUser","title":"IM","perfs":{"bullet":{"rating":2500,"games":10},"blitz":{"rating":2300},"rapid":{"rating":2400}},"patron":true,"provisional":true,"createdAt":1600000000000,"seenAt":1600000001000,"playTime":3600,"count":{"game":42,"rated":30,"win":20}}"""
        )
        val acc = parseAccount(json)
        assertEquals("test", acc.id)
        assertEquals("TestUser", acc.username)
        assertEquals("IM TestUser", acc.displayName)
        assertEquals(2500, acc.ratings["bullet"])
        assertEquals(2300, acc.ratings["blitz"])
        assertEquals(2400, acc.ratings["rapid"])
        assertEquals(42, acc.gamesCount)
        assertEquals(60L, acc.playTimeMinutes)
    }

    @Test
    fun puzzleParsingReadsSolutionThemesAndPlayers() {
        val json = JSONObject(
            """{"game":{"id":"g","players":[{"color":"white","name":"A","rating":1500},{"color":"black","name":"B","rating":1600}]},"puzzle":{"id":"abcd1","rating":1200,"plays":500,"fen":"r1bqkbnr/pppp1ppp/2n5/4p3/2B1P3/5Q2/PPPP1PPP/RNB1K1NR w KQkq - 4 4","lastMove":"g8f6","solution":["f3f7","e8f7","c4f7"],"themes":["mateIn1","fork"]}}"""
        )
        val p = PuzzleData.parse(json)
        assertEquals("abcd1", p.id)
        assertEquals(1200, p.rating)
        assertEquals(listOf("f3f7", "e8f7", "c4f7"), p.solution)
        assertEquals(listOf("mateIn1", "fork"), p.themes)
        assertEquals("A", p.whiteName)
        assertEquals("B", p.blackName)
    }

    private fun perft(fen: String, depth: Int): Long {
        if (depth == 0) return 1L
        var total = 0L
        for (uci in ChessUtil.legalMoves(fen)) {
            val next = ChessUtil.applyMove(fen, uci) ?: continue
            total += perft(next, depth - 1)
        }
        return total
    }

    @Test
    fun perftMatchesKnownValues() {
        assertEquals(20L, perft(start, 1))
        assertEquals(400L, perft(start, 2))
        assertEquals(8902L, perft(start, 3))
        val kiwipete = "r3k2r/p1ppqpb1/bn2pnp1/3PN3/1p2P3/2N2Q1p/PPPBBPPP/R3K2R w KQkq - 0 1"
        assertEquals(48L, perft(kiwipete, 1))
        assertEquals(2039L, perft(kiwipete, 2))
    }
}

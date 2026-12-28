package com.zetro.highchess.core

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.move.Move
import com.github.bhlangonijr.chesslib.move.MoveList
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

enum class PosStatus { PLAYING, CHECKMATE, STALEMATE, DRAW }

/** Разобранный ход партии. */
data class ParsedMove(
    val uci: String,
    val san: String,
    val fenBefore: String,
    val fenAfter: String,
    val piece: Char? = null,
    val captured: String? = null,
    val isCastle: Boolean = false,
    val isPromotion: Boolean = false,
    val isCheck: Boolean = false,
    val isMate: Boolean = false,
    val isEnPassant: Boolean = false,
)

data class ParsedPgn(
    val initialFen: String = ChessUtil.START_FEN,
    val moves: List<String> = emptyList(),
    val white: String = "",
    val black: String = "",
    val result: String = "*",
    val event: String = "",
    val date: String = "",
    val timeControl: String = "",
    val headers: Map<String, String> = emptyMap(),
)

object ChessUtil {
    const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

    fun normalizeFen(fen: String): String = if (fen.isBlank() || fen == "startpos") START_FEN else fen.trim()

    fun legalMoves(fen: String): List<String> = try {
        val b = Board()
        b.loadFromFen(fen)
        b.legalMoves().map { it.toString().lowercase() }
    } catch (e: Exception) {
        emptyList()
    }

    fun applyMove(fen: String, uci: String): String? {
        try {
            val b = Board()
            b.loadFromFen(fen)
            val clean = uci.trim().lowercase()
            // Строгая проверка: ход обязан совпадать с одним из легальных ходов позиции.
            // (chesslib doMove проверяет только шах королю и очередь хода, но не геометрию хода.)
            val mv = b.legalMoves().firstOrNull { it.toString().lowercase() == clean } ?: return null
            return if (b.doMove(mv)) b.fen else null
        } catch (e: Exception) {
            return null
        }
    }

    fun applyMoves(initialFen: String, moves: String): String {
        var fen = normalizeFen(initialFen)
        for (m in moves.split(' ').map { it.trim() }.filter { it.isNotBlank() }) {
            val next = applyMove(fen, m) ?: return fen
            fen = next
        }
        return fen
    }

    fun applyMoveList(initialFen: String, moves: List<String>): String {
        var fen = normalizeFen(initialFen)
        for (m in moves) {
            val next = applyMove(fen, m) ?: return fen
            fen = next
        }
        return fen
    }

    fun sideToMove(fen: String): String = if (fen.split(' ').getOrNull(1) == "b") "black" else "white"

    fun checkSquare(fen: String): String? = try {
        val b = Board()
        b.loadFromFen(fen)
        if (b.isKingAttacked) b.getKingSquare(b.sideToMove).toString().lowercase() else null
    } catch (e: Exception) {
        null
    }

    fun inCheck(fen: String): Boolean = try {
        val b = Board()
        b.loadFromFen(fen)
        b.isKingAttacked
    } catch (e: Exception) {
        false
    }

    fun isMated(fen: String): Boolean = try {
        val b = Board()
        b.loadFromFen(fen)
        b.isMated
    } catch (e: Exception) {
        false
    }

    fun isStalemate(fen: String): Boolean = try {
        val b = Board()
        b.loadFromFen(fen)
        b.isStaleMate
    } catch (e: Exception) {
        false
    }

    fun slowMate(fen: String): Boolean = try {
        val b = Board()
        b.loadFromFen(fen)
        b.isMated || b.isStaleMate
    } catch (e: Exception) {
        true
    }

    /** Статус позиции: идёт игра, мат, пат или ничья (материал / 50 ходов). */
    fun statusOf(fen: String): PosStatus = try {
        val b = Board()
        b.loadFromFen(fen)
        val noMoves = b.legalMoves().isEmpty()
        val half = fen.split(' ').getOrNull(4)?.toIntOrNull() ?: 0
        when {
            noMoves && b.isKingAttacked -> PosStatus.CHECKMATE
            noMoves -> PosStatus.STALEMATE
            b.isInsufficientMaterial -> PosStatus.DRAW
            half >= 100 -> PosStatus.DRAW
            else -> PosStatus.PLAYING
        }
    } catch (e: Exception) {
        PosStatus.PLAYING
    }

    /** Легальный ход по клеткам (с учётом превращения). */
    fun findLegalUci(fen: String, from: String, to: String, promotion: String? = null): String? {
        val f = from.lowercase()
        val t = to.lowercase()
        val matches = legalMoves(fen).filter { it.length >= 4 && it.substring(0, 2) == f && it.substring(2, 4) == t }
        if (matches.isEmpty()) return null
        if (promotion != null) {
            return matches.firstOrNull { it.length == 5 && it[4] == promotion.lowercase().first() }
                ?: matches.firstOrNull()
        }
        return matches.first()
    }

    fun sanList(initialFen: String, ucis: List<String>): List<String> {
        if (ucis.isEmpty()) return emptyList()
        return try {
            val fen = normalizeFen(initialFen)
            val ml = MoveList(fen)
            var side = sideOf(sideToMove(fen))
            for (u in ucis) {
                ml.add(Move(u, side))
                side = side.flip()
            }
            ml.toSanArray().toList()
        } catch (e: Exception) {
            ucis
        }
    }

    fun sanAt(fenBefore: String, uci: String): String = try {
        val side = sideOf(sideToMove(fenBefore))
        val ml = MoveList(normalizeFen(fenBefore))
        ml.add(Move(uci, side))
        ml.toSanArray().firstOrNull() ?: uci
    } catch (e: Exception) {
        uci
    }

    /** Полная информация о ходе (для звуков, классификации, разбора). Null — ход нелегален. */
    fun moveInfo(fenBefore: String, uci: String): ParsedMove? {
        val clean = uci.trim().lowercase()
        val legal = legalMoves(fenBefore)
        val matched = legal.firstOrNull { it == clean } ?: return null
        val next = applyMove(fenBefore, matched) ?: return null
        val from = matched.substring(0, 2)
        val to = matched.substring(2, 4)
        val piece = pieceAt(fenBefore, from)
        val target = pieceAt(fenBefore, to)
        val isEnPassant = target == null && piece?.lowercaseChar() == 'p' && from[0] != to[0]
        val captured = target?.lowercase()?.toString() ?: if (isEnPassant) "p" else null
        val isCastle = piece?.lowercaseChar() == 'k' && kotlin.math.abs(from[0] - to[0]) == 2
        val status = statusOf(next)
        return ParsedMove(
            uci = matched,
            san = sanAt(fenBefore, matched),
            fenBefore = fenBefore,
            fenAfter = next,
            piece = piece,
            captured = captured,
            isCastle = isCastle,
            isPromotion = matched.length == 5,
            isCheck = inCheck(next),
            isMate = status == PosStatus.CHECKMATE,
            isEnPassant = isEnPassant,
        )
    }

    fun sanForMoves(initialFen: String, ucis: List<String>): List<String> = runCatching {
        sanList(initialFen, ucis)
    }.getOrElse { ucis }

    fun moveText(moves: List<String>, max: Int = 6): String {
        if (moves.isEmpty()) return ""
        val start = (moves.size - max).coerceAtLeast(0)
        val sb = StringBuilder()
        for (i in start until moves.size) {
            if (i % 2 == 0) sb.append(i / 2 + 1).append(". ")
            sb.append(moves[i]).append(' ')
        }
        return sb.toString().trim()
    }

    fun sideOf(side: String): Side = if (side == "black") Side.BLACK else Side.WHITE

    fun pieceAt(fen: String, square: String): Char? {
        if (square.length < 2) return null
        val file = square[0] - 'a'
        val rank = square[1] - '1'
        if (file !in 0..7 || rank !in 0..7) return null
        val rows = fen.substringBefore(' ').split('/')
        val row = rows.getOrNull(7 - rank) ?: return null
        var f = 0
        for (ch in row) {
            if (ch.isDigit()) {
                f += ch.digitToInt()
            } else {
                if (f == file) return ch
                f++
            }
        }
        return null
    }

    fun promoUci(from: String, to: String, piece: String): String = "$from$to${piece.lowercase()}"


    /** Ценность фигуры по её FEN-символу (пешки). */
    fun pieceCharValue(ch: Char?): Int = when (ch?.lowercaseChar()) {
        'p' -> 1; 'n' -> 3; 'b' -> 3; 'r' -> 5; 'q' -> 9; else -> 0
    }

    /**
     * Минимальная ценность фигуры стороны [bySide], которая атакует поле [square] в позиции [fen].
     * 0 — поле не атакуется этой стороной.
     */
    fun minAttackerValue(fen: String, square: String, bySide: String): Int {
        if (square.length < 2) return 0
        return try {
            val b = Board()
            b.loadFromFen(fen)
            val sq = com.github.bhlangonijr.chesslib.Square.valueOf(square.uppercase())
            val bb = b.squareAttackedBy(sq, sideOf(bySide))
            var min = 0
            for (s in com.github.bhlangonijr.chesslib.Square.values()) {
                if ((bb and s.bitboard) != 0L) {
                    val p = b.getPiece(s)
                    if (p != null && p !== com.github.bhlangonijr.chesslib.Piece.NONE) {
                        val v = pieceCharValue(p.fenSymbol.firstOrNull())
                        if (v > 0 && (min == 0 || v < min)) min = v
                    }
                }
            }
            min
        } catch (e: Exception) {
            0
        }
    }

    /** Ценность фигур (пешки) для оценки материала. */
    fun materialScore(fen: String): Int {
        var score = 0
        for (ch in fen.substringBefore(' ')) {
            val v = when (ch.lowercaseChar()) {
                'p' -> 1; 'n' -> 3; 'b' -> 3; 'r' -> 5; 'q' -> 9
                else -> 0
            }
            if (v > 0) score += if (ch.isUpperCase()) v else -v
        }
        return score
    }

    /** Количество фигур (кроме королей) у стороны — для детекции разменов/жертв. */
    fun pieceCount(fen: String, side: String): Int {
        val upper = side == "white"
        return fen.substringBefore(' ').count { ch ->
            if (upper) ch.isUpperCase() && ch.lowercaseChar() != 'k' else ch.isLowerCase() && ch != 'k'
        }
    }

    /** Текстовое представление хода в SAN для заданной последовательности. */
    fun sanAtPly(initialFen: String, ucis: List<String>, ply: Int): String =
        sanList(initialFen, ucis).getOrNull(ply) ?: ucis.getOrNull(ply) ?: ""

    fun pgn(
        initialFen: String,
        ucis: List<String>,
        white: String,
        black: String,
        result: String,
        event: String = "HighChess",
        timeControl: String = "-",
        dateMs: Long = System.currentTimeMillis(),
    ): String {
        val date = SimpleDateFormat("yyyy.MM.dd", Locale.US).format(Date(dateMs))
        val sans = sanList(initialFen, ucis)
        val fen = normalizeFen(initialFen)
        val sb = StringBuilder()
        sb.append("[Event \"").append(event.replace("\"", "'")).append("\"]\n")
        sb.append("[Site \"HighChess\"]\n")
        sb.append("[Date \"").append(date).append("\"]\n")
        sb.append("[White \"").append(white.replace("\"", "'")).append("\"]\n")
        sb.append("[Black \"").append(black.replace("\"", "'")).append("\"]\n")
        sb.append("[Result \"").append(result).append("\"]\n")
        sb.append("[TimeControl \"").append(timeControl).append("\"]\n")
        if (fen != START_FEN) {
            sb.append("[SetUp \"1\"]\n")
            sb.append("[FEN \"").append(fen).append("\"]\n")
        }
        sb.append("\n")
        var startPly = 0
        val fenParts = fen.split(' ')
        val startSide = if (fenParts.getOrNull(1) == "b") "b" else "w"
        val startFull = fenParts.getOrNull(5)?.toIntOrNull() ?: 1
        val line = StringBuilder()
        for (i in sans.indices) {
            val whiteToMove = if (startSide == "w") i % 2 == 0 else i % 2 == 1
            if (whiteToMove) {
                val num = startFull + (i + if (startSide == "b") 1 else 0) / 2
                line.append(num).append(". ")
            } else if (i == 0) {
                line.append(startFull).append("... ")
            }
            line.append(sans[i]).append(' ')
        }
        if (line.isNotEmpty()) sb.append(line.toString().trim()).append(' ')
        sb.append(result).append('\n')
        return sb.toString()
    }

    /** Разбор PGN (заголовки + SAN ходы, с поддержкой FEN). */
    fun parsePgn(text: String): ParsedPgn? {
        val headers = linkedMapOf<String, String>()
        val bodyLines = StringBuilder()
        for (raw in text.lines()) {
            val t = raw.trim()
            if (t.startsWith("[") && t.endsWith("]")) {
                val sp = t.indexOf(' ')
                if (sp > 1) {
                    val k = t.substring(1, sp).uppercase(Locale.US)
                    val v = t.substring(sp + 1, t.length - 1).trim().trim('"')
                    headers[k] = v
                }
            } else if (t.isNotEmpty() && !t.startsWith("%")) {
                bodyLines.append(t).append(' ')
            }
        }
        if (bodyLines.isBlank()) return null
        var body = bodyLines.toString()
        // убираем комментарии и вложенные варианты
        body = body.replace(Regex("\\{[^}]*\\}"), " ")
        var prev: String
        do {
            prev = body
            body = body.replace(Regex("\\([^()]*\\)"), " ")
        } while (body != prev)
        body = body.replace(Regex("\\$\\d+"), " ")
        val resultTokens = setOf("1-0", "0-1", "1/2-1/2", "*")
        val initialFen = normalizeFen(headers["FEN"] ?: START_FEN)
        val ml = MoveList(initialFen)
        var parsedAny = false
        for (rawTok in body.split(Regex("\\s+"))) {
            var tok = rawTok.trim()
            if (tok.isEmpty()) continue
            if (tok in resultTokens) break
            // "1.e4" или "1...e5" в одном токене
            val dotIdx = tok.lastIndexOf('.')
            if (dotIdx >= 0) tok = tok.substring(dotIdx + 1)
            if (tok.isEmpty() || tok in resultTokens) continue
            val variants = linkedSetOf(
                tok,
                tok.trimEnd('!', '?'),
                tok.replace("0-0-0", "O-O-O").replace("0-0", "O-O").trimEnd('!', '?'),
            )
            var ok = false
            for (v in variants) {
                if (v.isEmpty()) continue
                try {
                    ml.addSanMove(v, true, true)
                    ok = true
                    break
                } catch (e: Exception) {
                    // пробуем следующий вариант
                }
            }
            if (ok) {
                parsedAny = true
            } else {
                // пропускаем непонятный токен (например номер хода) и продолжаем
                break
            }
        }
        if (!parsedAny) return null
        val ucis = ml.map { it.toString().lowercase() }
        return ParsedPgn(
            initialFen = initialFen,
            moves = ucis,
            white = headers["WHITE"] ?: "",
            black = headers["BLACK"] ?: "",
            result = headers["RESULT"] ?: body.split(Regex("\\s+")).firstOrNull { it in resultTokens } ?: "*",
            event = headers["EVENT"] ?: "",
            date = headers["DATE"] ?: "",
            timeControl = headers["TIMECONTROL"] ?: "",
            headers = headers,
        )
    }
}

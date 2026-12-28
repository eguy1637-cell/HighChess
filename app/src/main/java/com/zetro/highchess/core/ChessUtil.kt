package com.zetro.highchess.core

import com.github.bhlangonijr.chesslib.Board
import com.github.bhlangonijr.chesslib.Side
import com.github.bhlangonijr.chesslib.move.Move

object ChessUtil {
    const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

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
            val legal = b.legalMoves()
            val mv = legal.firstOrNull { it.toString().lowercase() == clean }
                ?: Move(clean, b.sideToMove)
            return if (b.doMove(mv)) b.fen else null
        } catch (e: Exception) {
            return null
        }
    }

    fun applyMoves(initialFen: String, moves: String): String {
        var fen = if (initialFen.isBlank() || initialFen == "startpos") START_FEN else initialFen
        for (m in moves.split(' ').map { it.trim() }.filter { it.isNotBlank() }) {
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
}

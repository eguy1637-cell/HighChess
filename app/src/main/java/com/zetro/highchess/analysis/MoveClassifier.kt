package com.zetro.highchess.analysis

import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.engine.EngineLine

/** Классификация ходов (аналог современных шахматных платформ). */
enum class MoveClass(val label: String, val short: String) {
    BRILLIANT("Блестящий", "!!"),
    GREAT("Отличный", "!"),
    BEST("Лучший", "★"),
    EXCELLENT("Превосходный", "✓"),
    GOOD("Хороший", "✓"),
    BOOK("Теория", "📖"),
    INACCURACY("Неточность", "?!"),
    MISTAKE("Ошибка", "?"),
    BLUNDER("Зияние", "??"),
    FORCED("Вынужденный", "→"),
    ONLY("Единственный", "!"),
}

data class ClassifyThresholds(
    val inaccuracy: Int = 50,
    val mistake: Int = 100,
    val blunder: Int = 250,
)

/** Оценка позиции с точки зрения белых в сантипешках (мат — большое число). */
fun whiteScoreOf(line: EngineLine?, sideToMove: String): Int? {
    if (line == null) return null
    val raw: Int = when {
        line.scoreMate != null -> {
            val m = line.scoreMate
            val abs = if (m > 0) 100_000 - kotlin.math.abs(m) * 100 else -(100_000 - kotlin.math.abs(m) * 100)
            abs
        }
        line.scoreCp != null -> line.scoreCp
        else -> return null
    }
    return if (sideToMove == "white") raw else -raw
}

fun isMateScore(cp: Int?): Boolean = cp != null && kotlin.math.abs(cp) >= 90_000

fun evalToText(whiteCp: Int?): String {
    if (whiteCp == null) return "…"
    if (isMateScore(whiteCp)) {
        val plies = (100_000 - kotlin.math.abs(whiteCp)) / 100
        return (if (whiteCp > 0) "M$plies" else "-M$plies")
    }
    return String.format(java.util.Locale.US, "%+.2f", whiteCp / 100.0)
}

/** Оценка для графика в пешках (ограничена). */
fun evalToPawns(whiteCp: Int?): Float {
    if (whiteCp == null) return 0f
    if (isMateScore(whiteCp)) return if (whiteCp > 0) 10f else -10f
    return (whiteCp / 100f).coerceIn(-10f, 10f)
}

object MoveClassifier {
    private fun moverMaterial(fen: String, mover: String): Int {
        val m = ChessUtil.materialScore(fen)
        return if (mover == "white") m else -m
    }

    /**
     * Классифицирует ход по оценкам до и после, лучшей линии движка и признакам позиции.
     * Все решения детерминированы и основаны на оценках (никакой случайности).
     */
    fun classify(
        ply: Int,
        uci: String,
        san: String,
        fenBefore: String,
        fenAfter: String,
        linesBefore: List<EngineLine>,
        whiteBefore: Int?,
        whiteAfter: Int?,
        thresholds: ClassifyThresholds = ClassifyThresholds(),
        isBook: Boolean = false,
        customRules: List<CustomClassRule> = emptyList(),
        onRuleMatch: ((CustomClassRule) -> Unit)? = null,
    ): MoveClass {
        val legalCount = ChessUtil.legalMoves(fenBefore).size
        val mover = ChessUtil.sideToMove(fenBefore)
        val bestLine = linesBefore.minByOrNull { it.multipv }
        val bestUci = bestLine?.pv?.firstOrNull()?.lowercase()
        val sign = if (mover == "white") 1 else -1
        val before = whiteBefore?.let { it * sign }
        val after = whiteAfter?.let { it * sign }
        val cpLoss: Int? = if (before != null && after != null) {
            if (isMateScore(before) && !isMateScore(after)) 2000
            else if (isMateScore(before) && isMateScore(after)) maxOf(0, after - before)
            else if (!isMateScore(before) && isMateScore(after)) 2000
            else (before - after).coerceAtLeast(0)
        } else null

        // Пользовательские правила из плагинов (высший приоритет).
        for (rule in customRules) {
            val matched = runCatching {
                rule.test(uci, san, mover, ply, before ?: 0, after ?: 0, cpLoss)
            }.getOrDefault(false)
            if (matched) {
                onRuleMatch?.invoke(rule)
                return rule.result
            }
        }

        if (isBook) return MoveClass.BOOK
        if (legalCount == 1) return MoveClass.FORCED

        val isBest = bestUci != null && bestUci == uci.lowercase()
        // Жертва: после хода фигуру может взять более дешёвая фигура соперника,
        // а размен/выигрыш материала этого не оправдывает.
        val sacrifice = run {
            val fromSq = uci.substring(0, 2)
            val toSq = uci.substring(2, 4)
            val movedVal = ChessUtil.pieceCharValue(ChessUtil.pieceAt(fenBefore, fromSq))
            val gainedVal = ChessUtil.pieceCharValue(ChessUtil.pieceAt(fenBefore, toSq))
            if (movedVal < 2) return@run false
            val opponent = if (mover == "white") "black" else "white"
            val attackerVal = ChessUtil.minAttackerValue(fenAfter, toSq, opponent)
            if (attackerVal <= 0 || attackerVal >= movedVal) return@run false
            val defenderVal = ChessUtil.minAttackerValue(fenAfter, toSq, mover)
            val losesPiece = defenderVal == 0 || attackerVal < defenderVal
            losesPiece && movedVal - gainedVal >= 2
        }

        // Запас между лучшей и второй линией (для «Единственного хода»).
        val sortedLines = linesBefore.sortedBy { it.multipv }
        val gapToSecond: Int? = if (sortedLines.size >= 2) {
            val l1 = sortedLines[0]
            val l2 = sortedLines[1]
            val s1 = if (l1.scoreMate != null) (if (l1.scoreMate > 0) 2000 else -2000) else l1.scoreCp
            val s2 = if (l2.scoreMate != null) (if (l2.scoreMate > 0) 2000 else -2000) else l2.scoreCp
            if (s1 != null && s2 != null) s1 - s2 else null
        } else null

        // Мат в N: если до хода был мат и после — мат, ход сохраняет.
        if (before != null && isMateScore(before)) {
            if (cpLoss != null && cpLoss <= 20) return if (isBest) MoveClass.BEST else MoveClass.EXCELLENT
        }

        // Позиция уже выиграна/проиграна — не наказываем за незначительные колебания.
        if (before != null && after != null) {
            if (before >= 700 && after >= 500) return if (isBest) MoveClass.BEST else MoveClass.EXCELLENT
            if (before <= -700 && after <= -500) return if (isBest) MoveClass.BEST else MoveClass.GOOD
        }

        if (isBest) {
            if (sacrifice && after != null && after >= -50 && ply >= 4) return MoveClass.BRILLIANT
            if (gapToSecond != null && gapToSecond >= 200 && after != null && kotlin.math.abs(after) <= 800 && legalCount > 2) {
                return MoveClass.ONLY
            }
            return MoveClass.BEST
        }

        val loss = cpLoss ?: return MoveClass.GOOD
        return when {
            loss <= 15 && (sacrifice || san.contains('#') || san.contains('+') || san.contains('x')) && (after ?: 0) >= 100 -> MoveClass.GREAT
            loss <= 25 -> MoveClass.EXCELLENT
            loss <= thresholds.inaccuracy -> MoveClass.GOOD
            loss <= thresholds.mistake -> MoveClass.INACCURACY
            loss <= thresholds.blunder -> MoveClass.MISTAKE
            else -> MoveClass.BLUNDER
        }
    }
}

/** Правило классификации от плагина. */
data class CustomClassRule(
    val id: String,
    val label: String,
    val result: MoveClass = MoveClass.BEST,
    val test: (uci: String, san: String, mover: String, ply: Int, before: Int, after: Int, cpLoss: Int?) -> Boolean,
)

/** Встроенные настройки анализа (пороги). */
data class AnalysisConfig(
    val depth: Int = 14,
    val multiPv: Int = 3,
    val thresholds: ClassifyThresholds = ClassifyThresholds(),
)

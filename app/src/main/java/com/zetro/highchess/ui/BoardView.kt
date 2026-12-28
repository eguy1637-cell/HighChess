package com.zetro.highchess.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.zetro.highchess.core.BoardPalette
import com.zetro.highchess.core.LocalBoardPalette

private fun squareName(file: Int, rank: Int): String = "${('a' + file)}${rank + 1}"

private fun parseBoard(fen: String): Map<String, Char> {
    val out = linkedMapOf<String, Char>()
    val board = fen.substringBefore(' ')
    val rows = board.split('/')
    for (row in 0 until minOf(rows.size, 8)) {
        var file = 0
        for (ch in rows[row]) {
            if (ch.isDigit()) {
                file += ch.digitToInt()
            } else {
                if (file in 0..7) out[squareName(file, 7 - row)] = ch
                file++
            }
        }
    }
    return out
}

private fun glyphFor(ch: Char): String = when (ch.lowercaseChar()) {
    'k' -> "\u265A"
    'q' -> "\u265B"
    'r' -> "\u265C"
    'b' -> "\u265D"
    'n' -> "\u265E"
    'p' -> "\u265F"
    else -> ""
}

@Composable
fun ChessBoard(
    fen: String,
    modifier: Modifier = Modifier,
    orientation: String = "white",
    lastMove: String? = null,
    selected: String? = null,
    legalTargets: Set<String> = emptySet(),
    checkSquare: String? = null,
    showCoords: Boolean = true,
    interactive: Boolean = true,
    palette: BoardPalette = LocalBoardPalette.current,
    onSquareTap: (String) -> Unit = {},
) {
    val pieces = remember(fen) { parseBoard(fen) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    val lastSquares = remember(lastMove) {
        if (lastMove != null && lastMove.length >= 4) setOf(lastMove.substring(0, 2), lastMove.substring(2, 4)) else emptySet()
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(2.dp))
            .background(palette.dark)
            .onSizeChanged { size = it }
            .pointerInput(interactive, orientation, size) {
                if (!interactive) return@pointerInput
                detectTapGestures { offset ->
                    if (size.width <= 0) return@detectTapGestures
                    val cell = size.width / 8f
                    val col = (offset.x / cell).toInt().coerceIn(0, 7)
                    val row = (offset.y / cell).toInt().coerceIn(0, 7)
                    val file = if (orientation == "white") col else 7 - col
                    val rank = if (orientation == "white") 7 - row else row
                    onSquareTap(squareName(file, rank))
                }
            },
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val sq = this.size.width / 8f
            val boardTop = 0f
            val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = Typeface.create("sans-serif", Typeface.NORMAL)
                textAlign = Paint.Align.CENTER
            }

            for (row in 0..7) {
                for (col in 0..7) {
                    val file = if (orientation == "white") col else 7 - col
                    val rank = if (orientation == "white") 7 - row else row
                    val name = squareName(file, rank)
                    val light = (file + rank) % 2 == 1
                    val topLeft = Offset(col * sq, boardTop + row * sq)
                    drawRect(
                        color = if (light) palette.light else palette.dark,
                        topLeft = topLeft,
                        size = Size(sq, sq),
                    )
                    if (name in lastSquares) {
                        drawRect(color = palette.lastMove, topLeft = topLeft, size = Size(sq, sq))
                    }
                    if (selected == name) {
                        drawRect(color = palette.selected, topLeft = topLeft, size = Size(sq, sq))
                    }
                    if (checkSquare == name) {
                        drawRect(color = palette.check, topLeft = topLeft, size = Size(sq, sq))
                    }
                }
            }

            for (target in legalTargets) {
                val file = target[0] - 'a'
                val rank = target[1] - '1'
                if (file !in 0..7 || rank !in 0..7) continue
                val col = if (orientation == "white") file else 7 - file
                val row = if (orientation == "white") 7 - rank else rank
                val center = Offset(col * sq + sq / 2f, boardTop + row * sq + sq / 2f)
                if (pieces.containsKey(target)) {
                    drawCircle(
                        color = palette.legalDot,
                        radius = sq * 0.44f,
                        center = center,
                        style = Stroke(width = sq * 0.07f),
                    )
                } else {
                    drawCircle(color = palette.legalDot, radius = sq * 0.16f, center = center)
                }
            }

            if (showCoords) {
                textPaint.textSize = sq * 0.17f
                for (col in 0..7) {
                    val file = if (orientation == "white") col else 7 - col
                    val label = ('a' + file).toString()
                    val row = 7
                    val rank = if (orientation == "white") 7 - row else row
                    val light = (file + rank) % 2 == 1
                    textPaint.color = (if (light) palette.coordOnLight else palette.coordOnDark).toArgb()
                    val x = col * sq + sq - sq * 0.13f
                    val y = boardTop + row * sq + sq - sq * 0.09f
                    drawIntoCanvas { c -> c.nativeCanvas.drawText(label, x, y, textPaint) }
                }
                for (row in 0..7) {
                    val rank = if (orientation == "white") 7 - row else row
                    val label = (rank + 1).toString()
                    val col = 0
                    val file = if (orientation == "white") col else 7 - col
                    val light = (file + rank) % 2 == 1
                    textPaint.color = (if (light) palette.coordOnLight else palette.coordOnDark).toArgb()
                    val x = col * sq + sq * 0.13f
                    val y = boardTop + row * sq + sq * 0.24f
                    drawIntoCanvas { c -> c.nativeCanvas.drawText(label, x, y, textPaint) }
                }
            }

            textPaint.textSize = sq * 0.80f
            val fm = textPaint.fontMetrics
            for (row in 0..7) {
                for (col in 0..7) {
                    val file = if (orientation == "white") col else 7 - col
                    val rank = if (orientation == "white") 7 - row else row
                    val ch = pieces[squareName(file, rank)] ?: continue
                    val glyph = glyphFor(ch)
                    val white = ch.isUpperCase()
                    val cx = col * sq + sq / 2f
                    val cy = boardTop + row * sq + sq / 2f - (fm.ascent + fm.descent) / 2f
                    if (white) {
                        textPaint.style = Paint.Style.FILL
                        textPaint.color = palette.lightPiece.toArgb()
                        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, cy, textPaint) }
                        textPaint.style = Paint.Style.STROKE
                        textPaint.strokeWidth = sq * 0.035f
                        textPaint.strokeJoin = Paint.Join.ROUND
                        textPaint.color = palette.pieceOutline.toArgb()
                        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, cy, textPaint) }
                    } else {
                        textPaint.style = Paint.Style.FILL
                        textPaint.color = palette.darkPiece.toArgb()
                        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, cy, textPaint) }
                        textPaint.style = Paint.Style.STROKE
                        textPaint.strokeWidth = sq * 0.025f
                        textPaint.strokeJoin = Paint.Join.ROUND
                        textPaint.color = palette.lightPiece.copy(alpha = 0.55f).toArgb()
                        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, cy, textPaint) }
                    }
                }
            }
        }
    }
}

private fun Color.toArgb(): Int = android.graphics.Color.argb(
    (alpha * 255f + 0.5f).toInt(),
    (red * 255f + 0.5f).toInt(),
    (green * 255f + 0.5f).toInt(),
    (blue * 255f + 0.5f).toInt(),
)

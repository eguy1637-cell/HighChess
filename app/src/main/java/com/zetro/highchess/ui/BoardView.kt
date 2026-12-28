package com.zetro.highchess.ui

import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.zetro.highchess.core.BoardPalette
import com.zetro.highchess.core.LocalBoardPalette
import kotlin.math.hypot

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
    pieceSet: String = "classic",
    canDrag: (String) -> Boolean = { false },
    onSquareTap: (String) -> Unit = {},
) {
    val pieces = remember(fen) { parseBoard(fen) }
    var size by remember { mutableStateOf(IntSize.Zero) }
    var dragFrom by remember { mutableStateOf<String?>(null) }
    var dragPos by remember { mutableStateOf(Offset.Zero) }
    val lastSquares = remember(lastMove) {
        if (lastMove != null && lastMove.length >= 4) setOf(lastMove.substring(0, 2), lastMove.substring(2, 4)) else emptySet()
    }
    val currentSelected by rememberUpdatedState(selected)
    val currentCanDrag by rememberUpdatedState(canDrag)
    val currentOrientation by rememberUpdatedState(orientation)
    val currentTap by rememberUpdatedState(onSquareTap)

    fun squareAt(pos: Offset, width: Int): String? {
        if (width <= 0) return null
        val cell = width / 8f
        val col = (pos.x / cell).toInt().coerceIn(0, 7)
        val row = (pos.y / cell).toInt().coerceIn(0, 7)
        val file = if (currentOrientation == "white") col else 7 - col
        val rank = if (currentOrientation == "white") 7 - row else row
        return squareName(file, rank)
    }

    Box(
        modifier = modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(2.dp))
            .background(palette.dark)
            .onSizeChanged { size = it }
            .pointerInput(interactive, orientation) {
                if (!interactive) return@pointerInput
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    val from = squareAt(down.position, size.width) ?: return@awaitEachGesture
                    if (!currentCanDrag(from)) {
                        // Простой тап: ждём отпускания пальца.
                        var up: Offset? = null
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            if (!ch.pressed) {
                                up = ch.position
                                ch.consume()
                                break
                            }
                        }
                        if (up != null) currentTap(from)
                        return@awaitEachGesture
                    }
                    var dragging = false
                    while (true) {
                        val ev = awaitPointerEvent()
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        if (!ch.pressed) {
                            val to = squareAt(ch.position, size.width)
                            if (dragging && to != null && to != from) {
                                if (from != currentSelected) currentTap(from)
                                currentTap(to)
                            } else {
                                currentTap(from)
                            }
                            dragFrom = null
                            ch.consume()
                            break
                        }
                        if (!dragging) {
                            val slop = viewConfiguration.touchSlop
                            if (hypot((ch.position - down.position).x, (ch.position - down.position).y) > slop) {
                                dragging = true
                                dragFrom = from
                                dragPos = ch.position
                            }
                        } else {
                            dragPos = ch.position
                        }
                        if (dragging) ch.consume()
                    }
                    dragFrom = null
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
                if (target.length < 2) continue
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

            val dragging = dragFrom
            for (row in 0..7) {
                for (col in 0..7) {
                    val file = if (orientation == "white") col else 7 - col
                    val rank = if (orientation == "white") 7 - row else row
                    val name = squareName(file, rank)
                    if (name == dragging) continue
                    val ch = pieces[name] ?: continue
                    val cx = col * sq + sq / 2f
                    val cy = boardTop + row * sq + sq / 2f
                    drawPieceGlyph(textPaint, ch, cx, cy, sq, palette, pieceSet)
                }
            }

            if (dragging != null) {
                val ch = pieces[dragging]
                if (ch != null) {
                    val cx = dragPos.x.coerceIn(sq * 0.3f, this.size.width - sq * 0.3f)
                    val cy = dragPos.y.coerceIn(sq * 0.3f, this.size.height - sq * 0.3f) - sq * 0.18f
                    // лёгкая тень под перетаскиваемой фигурой
                    drawCircle(
                        color = Color(0x44000000),
                        radius = sq * 0.34f,
                        center = Offset(cx, cy + sq * 0.30f),
                    )
                    drawPieceGlyph(textPaint, ch, cx, cy, sq * 1.12f, palette, pieceSet)
                }
            }
        }
    }
}

private fun DrawScope.drawPieceGlyph(
    paint: Paint,
    ch: Char,
    cx: Float,
    cy: Float,
    sq: Float,
    palette: BoardPalette,
    pieceSet: String,
    alpha: Float = 1f,
) {
    val glyph = glyphFor(ch)
    if (glyph.isEmpty()) return
    val white = ch.isUpperCase()
    paint.textSize = sq * 0.80f
    val fm = paint.fontMetrics
    val baseline = cy - (fm.ascent + fm.descent) / 2f
    paint.strokeJoin = Paint.Join.ROUND
    paint.strokeCap = Paint.Cap.ROUND
    if (pieceSet == "outline") {
        paint.style = Paint.Style.FILL
        paint.color = if (white) palette.lightPiece.copy(alpha = 0.32f * alpha).toArgb()
        else palette.darkPiece.copy(alpha = 0.34f * alpha).toArgb()
        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, baseline, paint) }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = sq * 0.075f
        paint.color = if (white) palette.pieceOutline.copy(alpha = alpha).toArgb()
        else palette.lightPiece.copy(alpha = 0.62f * alpha).toArgb()
        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, baseline, paint) }
        paint.strokeWidth = sq * 0.032f
        paint.color = if (white) palette.lightPiece.copy(alpha = alpha).toArgb()
        else palette.darkPiece.copy(alpha = alpha).toArgb()
        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, baseline, paint) }
        return
    }
    if (white) {
        paint.style = Paint.Style.FILL
        paint.color = palette.lightPiece.copy(alpha = alpha).toArgb()
        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, baseline, paint) }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = sq * 0.035f
        paint.color = palette.pieceOutline.copy(alpha = alpha).toArgb()
        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, baseline, paint) }
    } else {
        paint.style = Paint.Style.FILL
        paint.color = palette.darkPiece.copy(alpha = alpha).toArgb()
        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, baseline, paint) }
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = sq * 0.025f
        paint.color = palette.lightPiece.copy(alpha = 0.55f * alpha).toArgb()
        drawIntoCanvas { c -> c.nativeCanvas.drawText(glyph, cx, baseline, paint) }
    }
}

private fun Color.toArgb(): Int = android.graphics.Color.argb(
    (alpha * 255f + 0.5f).toInt(),
    (red * 255f + 0.5f).toInt(),
    (green * 255f + 0.5f).toInt(),
    (blue * 255f + 0.5f).toInt(),
)

package com.zetro.highchess.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.ChevronLeft
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.FirstPage
import androidx.compose.material.icons.filled.LastPage
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import android.widget.Toast
import com.zetro.highchess.App
import com.zetro.highchess.analysis.AnalysisUi
import com.zetro.highchess.analysis.MoveAnalysis
import com.zetro.highchess.analysis.MoveClass
import com.zetro.highchess.analysis.evalToPawns
import com.zetro.highchess.analysis.evalToText
import com.zetro.highchess.analysis.isMateScore
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.core.boardPalette
import com.zetro.highchess.engine.EngineLine
import com.zetro.highchess.game.LocalMove

fun moveClassColor(cls: MoveClass): Color = when (cls) {
    MoveClass.BRILLIANT -> Color(0xFF1FAE9B)
    MoveClass.GREAT -> Color(0xFF5C8BB0)
    MoveClass.BEST -> Color(0xFF7FB356)
    MoveClass.EXCELLENT -> Color(0xFF8FBF5A)
    MoveClass.GOOD -> Color(0xFF9BB05A)
    MoveClass.BOOK -> Color(0xFFB08C64)
    MoveClass.INACCURACY -> Color(0xFFF5C33B)
    MoveClass.MISTAKE -> Color(0xFFF59B45)
    MoveClass.BLUNDER -> Color(0xFFE5483B)
    MoveClass.FORCED -> Color(0xFF9A9691)
    MoveClass.ONLY -> Color(0xFF5C9BC4)
}

/** Отображает ход в виде бейджа классификации. */
@Composable
fun ClassBadge(cls: MoveClass, modifier: Modifier = Modifier, label: String? = null) {
    val c = moveClassColor(cls)
    Box(
        modifier = modifier
            .background(c.copy(alpha = 0.18f), RoundedCornerShape(6.dp))
            .border(1.dp, c.copy(alpha = 0.55f), RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 2.dp),
    ) {
        Text(label ?: cls.label, color = c, fontSize = 10.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

fun pvToSan(fen: String, pv: List<String>, maxPlies: Int = 10): String {
    if (pv.isEmpty()) return ""
    return try {
        val sans = ChessUtil.sanList(fen, pv.take(maxPlies))
        val sb = StringBuilder()
        for (i in sans.indices) {
            if (i % 2 == 0) sb.append(i / 2 + 1).append(". ")
            sb.append(sans[i]).append(' ')
        }
        sb.toString().trim()
    } catch (e: Exception) {
        pv.take(maxPlies).joinToString(" ")
    }
}

@Composable
fun AnalysisScreen(
    app: App,
    onBack: () -> Unit,
    onPickHistory: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val ui by app.analysis.ui.collectAsState()
    val boardTheme by app.prefs.boardTheme.collectAsState()
    val overrides by app.plugins.themeOverrides.collectAsState()
    val showCoords by app.prefs.showCoords.collectAsState()
    val pieceSet by app.prefs.pieceSet.collectAsState()
    val palette = remember(boardTheme, overrides) { boardPalette(boardTheme, overrides) }

    var flipped by remember { mutableStateOf(false) }
    var showImport by remember { mutableStateOf(false) }
    var pgnText by remember { mutableStateOf("") }

    DisposableEffect(Unit) {
        onDispose { app.analysis.cancel() }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Назад", tint = HighChessColors.Text)
            }
            Text(
                "Анализ партии",
                color = HighChessColors.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            Text(
                "Из истории",
                color = HighChessColors.Primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clickable(onClick = onPickHistory)
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            )
            Text(
                "PGN",
                color = HighChessColors.Primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clickable { pgnText = ""; showImport = true }
                    .padding(horizontal = 8.dp, vertical = 8.dp),
            )
        }

        if (!ui.active) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Нет партии для анализа", color = HighChessColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(8.dp))
                Text(
                    "Откройте партию из истории или вставьте PGN. Движок Stockfish оценит каждый ход, найдёт ошибки и построит график.",
                    color = HighChessColors.Muted,
                    fontSize = 13.sp,
                    lineHeight = 18.sp,
                )
                Spacer(Modifier.height(16.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Из истории", onClick = onPickHistory, kind = PillKind.Primary)
                    PillButton("Вставить PGN", onClick = { pgnText = ""; showImport = true }, kind = PillKind.Surface)
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Также можно вставить FEN позиции для оценки.",
                    color = HighChessColors.Muted, fontSize = 12.sp,
                )
            }
        } else {
            AnalysisContent(app, ui, onFlip = { flipped = !flipped }, flipped = flipped)
        }
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            title = { Text("Вставить PGN или FEN") },
            text = {
                Column {
                    OutlinedTextField(
                        value = pgnText,
                        onValueChange = { pgnText = it },
                        placeholder = { Text("[Event ...] 1. e4 e5 2. Nf3 ...", color = HighChessColors.Muted, fontSize = 13.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(color = HighChessColors.Text, fontSize = 13.sp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 110.dp, max = 200.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Вставьте текст PGN или строку FEN (только позиция).",
                        color = HighChessColors.Muted, fontSize = 12.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val raw = pgnText.trim()
                    if (raw.isEmpty()) return@TextButton
                    showImport = false
                    val looksFen = raw.split(Regex("\\s+")).size >= 4 && raw.count { it == '/' } >= 2 && !raw.contains("[Event")
                    if (looksFen) app.analysis.openFen(raw) else app.analysis.openPgn(raw)
                }) {
                    Text("Анализировать", color = HighChessColors.Primary, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    val paste = clipboard.getText()?.text ?: ""
                    pgnText = paste
                }) { Text("Вставить из буфера", color = HighChessColors.Muted) }
            },
        )
    }
}

@Composable
private fun AnalysisContent(app: App, ui: AnalysisUi, flipped: Boolean, onFlip: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val boardTheme by app.prefs.boardTheme.collectAsState()
    val overrides by app.plugins.themeOverrides.collectAsState()
    val showCoords by app.prefs.showCoords.collectAsState()
    val pieceSet by app.prefs.pieceSet.collectAsState()
    val boardTexture by app.prefs.boardTexture.collectAsState()
    val palette = remember(boardTheme, overrides) { boardPalette(boardTheme, overrides) }
    val orientation = if (flipped) "black" else "white"
    val moves = ui.moves
    val cur = ui.currentPly
    val lastItem: MoveAnalysis? = if (cur > 0) ui.items.getOrNull(cur - 1) else null
    val nextItem: MoveAnalysis? = ui.items.getOrNull(cur)
    val lastMove: String? = when {
        cur > 0 -> moves.getOrNull(cur - 1)?.uci
        else -> null
    }
    val linesForPos: List<EngineLine> = nextItem?.lines ?: emptyList()
    val fenNow = ui.currentFen

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
    ) {
        // Заголовок партии и прогресс
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.weight(1f)) {
                Text(ui.title.ifBlank { "Позиция" }, color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(
                    "Глубина ${if (ui.running) ui.depth else ui.analysisDepth} · MultiPV ${app.prefs.analysisMultiPv.value} · ${ui.moves.size} ходов",
                    color = HighChessColors.Muted, fontSize = 11.sp,
                )
            }
            if (ui.running) {
                Text(
                    "Стоп",
                    color = HighChessColors.Error,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable { app.analysis.cancel() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            } else {
                Text(
                    "Заново",
                    color = HighChessColors.Primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable { app.analysis.startAnalysis() }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Text(
                "Сохранить",
                color = if (app.analysis.isSaved()) HighChessColors.Muted else HighChessColors.Primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier
                    .clickable {
                        if (!ui.running && !app.analysis.isSaved()) {
                            app.analysis.saveAnalysisToHistory()
                            Toast.makeText(context, "Партия сохранена в историю", Toast.LENGTH_SHORT).show()
                        }
                    }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
            )
        }
        if (ui.running) {
            Spacer(Modifier.height(6.dp))
            val fraction = if (ui.total + 1 > 0) ui.progress.toFloat() / (ui.total + 1).toFloat() else 0f
            LinearProgressIndicator(
                progress = { fraction.coerceIn(0f, 1f) },
                color = HighChessColors.Primary,
                trackColor = HighChessColors.SurfaceHigh,
                modifier = Modifier.fillMaxWidth().height(4.dp),
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Анализ: позиция ${ui.progress} из ${ui.total + 1}",
                color = HighChessColors.Muted, fontSize = 11.sp,
            )
        }
        if (ui.engineError != null) {
            Spacer(Modifier.height(6.dp))
            Surface(color = HighChessColors.Surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.fillMaxWidth()) {
                Text(ui.engineError, color = HighChessColors.Error, fontSize = 12.sp, modifier = Modifier.padding(10.dp))
            }
        }

        Spacer(Modifier.height(8.dp))

        // Доска с оценкой
        Row(modifier = Modifier.fillMaxWidth()) {
            EvalBar(
                whiteCp = ui.currentEval,
                modifier = Modifier
                    .width(14.dp)
                    .height(300.dp)
                    .padding(end = 4.dp),
            )
            Box(modifier = Modifier.weight(1f)) {
                ChessBoard(
                    fen = fenNow,
                    modifier = Modifier.fillMaxWidth(),
                    orientation = orientation,
                    lastMove = lastMove,
                    checkSquare = remember(fenNow) { ChessUtil.checkSquare(fenNow) },
                    showCoords = showCoords,
                    interactive = false,
                    palette = palette,
                    pieceSet = pieceSet,
                    texture = boardTexture,
                )
            }
        }

        Spacer(Modifier.height(8.dp))

        // Навигация и оценка
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            IconButton(onClick = { app.analysis.setPly(0) }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.FirstPage, contentDescription = "В начало", tint = HighChessColors.Muted)
            }
            IconButton(onClick = { app.analysis.setPly(cur - 1) }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.ChevronLeft, contentDescription = "Назад", tint = HighChessColors.Text)
            }
            IconButton(onClick = { app.analysis.setPly(cur + 1) }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.ChevronRight, contentDescription = "Вперёд", tint = HighChessColors.Text)
            }
            IconButton(onClick = { app.analysis.setPly(moves.size) }, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.LastPage, contentDescription = "В конец", tint = HighChessColors.Muted)
            }
            IconButton(onClick = onFlip, modifier = Modifier.size(38.dp)) {
                Icon(Icons.Filled.SwapVert, contentDescription = "Перевернуть", tint = HighChessColors.Muted)
            }
            Spacer(Modifier.weight(1f))
            val ev = ui.currentEval
            Text(
                evalToText(ev).let { if (ev != null && !isMateScore(ev)) "Оценка $it" else it },
                color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Bold,
            )
        }

        // График оценки
        if (moves.isNotEmpty()) {
            Spacer(Modifier.height(4.dp))
            Surface(color = HighChessColors.Surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(8.dp)) {
                    EvalGraph(
                        evals = ui.evals,
                        currentPly = cur,
                        onSeek = { p -> app.analysis.setPly(p) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(84.dp),
                    )
                    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        Text("+10", color = HighChessColors.Muted, fontSize = 9.sp)
                        Text("График оценки (белые сверху)", color = HighChessColors.Muted, fontSize = 10.sp)
                        Text("−10", color = HighChessColors.Muted, fontSize = 9.sp)
                    }
                }
            }
        }

        // Разбор сыгранного хода и линии движка для текущей позиции
        if (lastItem != null || linesForPos.isNotEmpty()) {
            Spacer(Modifier.height(8.dp))
            Surface(color = HighChessColors.Surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(12.dp)) {
                    if (lastItem != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                "Ход ${cur / 2 + 1}${if (cur % 2 == 0) "." else "..."} ${lastItem.san}",
                                color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            )
                            Spacer(Modifier.width(8.dp))
                            ClassBadge(lastItem.cls, label = lastItem.customLabel)
                            Spacer(Modifier.weight(1f))
                            if (lastItem.cpLoss != null && lastItem.cpLoss > 0) {
                                Text(
                                    "−" + String.format(java.util.Locale.US, "%.2f", lastItem.cpLoss / 100.0),
                                    color = HighChessColors.Muted, fontSize = 12.sp,
                                )
                            }
                        }
                        if (lastItem.bestUci != null && lastItem.bestUci != lastItem.uci) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Лучше: ${lastItem.bestSan ?: lastItem.bestUci}",
                                color = HighChessColors.Primary, fontSize = 13.sp,
                            )
                        }
                    }
                    if (linesForPos.isNotEmpty()) {
                        Spacer(Modifier.height(6.dp))
                        Text("Лучшие продолжения", color = HighChessColors.Muted, fontSize = 11.sp)
                        Spacer(Modifier.height(2.dp))
                        for (line in linesForPos.take(3)) {
                            val pv = pvToSan(fenNow, line.pv, 8)
                            Row(modifier = Modifier.padding(vertical = 1.dp)) {
                                Text(
                                    "${line.multipv}. ${line.scoreText}  ",
                                    color = HighChessColors.Text, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                                )
                                Text(pv, color = HighChessColors.Muted, fontSize = 12.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                            }
                        }
                    }
                }
            }
        }

        // Список ходов
        if (moves.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            Surface(color = HighChessColors.Surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                Column(modifier = Modifier.padding(8.dp)) {
                    val items = ui.items
                    val pairs = (moves.indices).chunked(2)
                    for (pair in pairs) {
                        Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
                            Text(
                                "${pair.first() / 2 + 1}.",
                                color = HighChessColors.Muted, fontSize = 13.sp,
                                modifier = Modifier.width(30.dp).padding(top = 4.dp),
                            )
                            for (ply in pair) {
                                val mv = moves[ply]
                                val an = items.getOrNull(ply)
                                val selected = cur == ply + 1
                                val c = an?.let { moveClassColor(it.cls) } ?: HighChessColors.Text
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier
                                        .weight(1f)
                                        .background(
                                            if (selected) HighChessColors.SurfaceHigh else Color.Transparent,
                                            RoundedCornerShape(8.dp),
                                        )
                                        .clickable { app.analysis.setPly(ply + 1) }
                                        .padding(horizontal = 6.dp, vertical = 5.dp),
                                ) {
                                    Text(
                                        mv.san,
                                        color = if (selected) HighChessColors.Text else c,
                                        fontSize = 13.sp,
                                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
                                        modifier = Modifier.weight(1f),
                                        maxLines = 1,
                                    )
                                    if (an != null) {
                                        Box(
                                            modifier = Modifier
                                                .size(18.dp)
                                                .background(c.copy(alpha = 0.22f), RoundedCornerShape(5.dp)),
                                            contentAlignment = Alignment.Center,
                                        ) {
                                            Text(an.cls.short.take(1), color = c, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                                        }
                                    }
                                }
                            }
                            if (pair.size == 1) Spacer(Modifier.weight(1f))
                        }
                    }
                }
            }
            // Легенда
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                for (cls in listOf(
                    MoveClass.BRILLIANT, MoveClass.GREAT, MoveClass.BEST, MoveClass.EXCELLENT,
                    MoveClass.GOOD, MoveClass.BOOK, MoveClass.INACCURACY, MoveClass.MISTAKE,
                    MoveClass.BLUNDER, MoveClass.FORCED, MoveClass.ONLY,
                )) {
                    ClassBadge(cls)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun EvalBar(whiteCp: Int?, modifier: Modifier = Modifier) {
    val pawns = evalToPawns(whiteCp)
    val whiteFraction = ((pawns + 10f) / 20f).coerceIn(0.03f, 0.97f)
    Column(
        modifier = modifier
            .background(HighChessColors.SurfaceHigh, RoundedCornerShape(4.dp)),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(1f - whiteFraction)
                .background(Color(0xFF2A2724)),
        )
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .weight(whiteFraction)
                .background(Color(0xFFEDE7DC)),
        )
    }
}

@Composable
private fun EvalGraph(
    evals: List<Int?>,
    currentPly: Int,
    onSeek: (Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    val n = evals.size
    Canvas(
        modifier = modifier.pointerInput(n) {
            detectTapGestures { off ->
                if (n <= 1) return@detectTapGestures
                val idx = ((off.x / size.width) * (n - 1)).toInt().coerceIn(0, n - 1)
                onSeek(idx)
            }
        },
    ) {
        val w = size.width
        val h = size.height
        val mid = h / 2f
        drawRect(color = Color(0xFF1C1A18), topLeft = Offset(0f, 0f), size = size)
        // Нулевая линия
        drawLine(color = Color(0x55FFFFFF), start = Offset(0f, mid), end = Offset(w, mid), strokeWidth = 1.5f)
        if (n <= 1) return@Canvas
        val step = w / (n - 1).toFloat()
        fun yFor(cp: Int?): Float {
            val p = evalToPawns(cp)
            val frac = ((p + 10f) / 20f).coerceIn(0f, 1f)
            return h - frac * h
        }
        val fill = Path().apply {
            moveTo(0f, mid)
            for (i in 0 until n) {
                val x = i * step
                val y = yFor(evals[i])
                if (i == 0) lineTo(x, y) else lineTo(x, y)
            }
            lineTo((n - 1) * step, mid)
            close()
        }
        drawPath(fill, color = Color(0x33E6915C))
        val line = Path()
        for (i in 0 until n) {
            val x = i * step
            val y = yFor(evals[i])
            if (i == 0) line.moveTo(x, y) else line.lineTo(x, y)
        }
        drawPath(line, color = HighChessColors.Primary, style = Stroke(width = 2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        for (i in 0 until n) {
            val x = i * step
            val y = yFor(evals[i])
            val dotColor = if (evals[i] == null) Color(0x66FFFFFF) else HighChessColors.Primary
            drawCircle(color = dotColor, radius = if (i == currentPly) 4.5f else 2.2f, center = Offset(x, y))
        }
        val cx = currentPly.coerceIn(0, n - 1) * step
        drawLine(color = Color(0xAAFFFFFF), start = Offset(cx, 0f), end = Offset(cx, h), strokeWidth = 1.2f)
    }
}

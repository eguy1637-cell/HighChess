package com.zetro.highchess.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Today
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.core.LocalBoardPalette
import com.zetro.highchess.core.Sfx

@Composable
fun PuzzleScreen(app: App) {
    val context = LocalContext.current
    val ui by app.puzzle.ui.collectAsState()
    val solvedCount by app.prefs.puzzleSolved.collectAsState()
    val failedCount by app.prefs.puzzleFailed.collectAsState()
    val showCoords by app.prefs.showCoords.collectAsState()
    val pieceSet by app.prefs.pieceSet.collectAsState()
    val boardTexture by app.prefs.boardTexture.collectAsState()
    val animations by app.prefs.showAnimations.collectAsState()
    val palette = LocalBoardPalette.current

    var selected by remember { mutableStateOf<String?>(null) }
    var legal by remember { mutableStateOf<Set<String>>(emptySet()) }

    LaunchedEffect(Unit) {
        if (app.puzzle.ui.value.status == "idle") app.puzzle.loadNext(false)
    }

    LaunchedEffect(ui.fen, ui.status) {
        selected = null
        legal = emptySet()
        if (ui.status == "solved" && app.prefs.soundOn.value) {
            app.sounds.play(Sfx.End, app.prefs.soundVolume.value / 100f)
        }
    }

    val interactive = ui.status == "playing" && ui.puzzle != null
    val solverColor = ui.oriented
    val checkSq = remember(ui.fen) { ChessUtil.checkSquare(ui.fen) }

    fun selectSquare(sq: String) {
        val piece = ChessUtil.pieceAt(ui.fen, sq)
        val mine = piece != null && ((solverColor == "white") == piece.isUpperCase())
        if (mine) {
            selected = sq
            legal = ChessUtil.legalMoves(ui.fen)
                .filter { it.startsWith(sq) && it.length >= 4 }
                .map { it.substring(2, 4) }
                .toSet()
        } else {
            selected = null
            legal = emptySet()
        }
    }

    fun onSquareTap(sq: String) {
        if (!interactive) return
        val sel = selected
        if (sel == null) {
            selectSquare(sq)
            return
        }
        if (sq == sel) {
            selected = null
            legal = emptySet()
            return
        }
        val candidates = ChessUtil.legalMoves(ui.fen).filter { it.startsWith(sel) && it.substring(2, 4) == sq }
        if (candidates.isEmpty()) {
            selectSquare(sq)
            return
        }
        val chosen = candidates.firstOrNull { it.length >= 5 && it.endsWith("q") } ?: candidates.first()
        if (app.prefs.soundOn.value) app.sounds.play(Sfx.Move, app.prefs.soundVolume.value / 100f)
        app.puzzle.tryMove(chosen)
        selected = null
        legal = emptySet()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 4.dp, top = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Задачи", color = HighChessColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                Text(
                    "Решено: $solvedCount · Ошибок: $failedCount",
                    color = HighChessColors.Muted,
                    fontSize = 12.sp,
                )
            }
            IconButton(onClick = { app.puzzle.loadNext(true) }) {
                Icon(Icons.Filled.Today, contentDescription = "Задача дня", tint = HighChessColors.Primary)
            }
            IconButton(onClick = { app.puzzle.loadNext(false) }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Следующая задача", tint = HighChessColors.Muted)
            }
        }

        Column(modifier = Modifier.padding(horizontal = 10.dp)) {
            Spacer(Modifier.height(6.dp))
            val current = ui
            if (current.loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 100.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = HighChessColors.Primary)
                        Spacer(Modifier.height(12.dp))
                        Text("Загрузка задачи…", color = HighChessColors.Muted, fontSize = 14.sp)
                    }
                }
            } else if (current.status == "error") {
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(
                            current.error ?: "Не удалось загрузить задачу",
                            color = HighChessColors.Error,
                            fontSize = 14.sp,
                            textAlign = TextAlign.Center,
                        )
                        Spacer(Modifier.height(12.dp))
                        PillButton("Повторить", onClick = { app.puzzle.loadNext(current.daily) }, kind = PillKind.Primary)
                    }
                }
            } else if (current.puzzle != null) {
                val p = current.puzzle!!
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            if (current.daily) "Задача дня" else "Рейтинг ${p.rating}",
                            color = HighChessColors.Primary,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Ход ${if (solverColor == "white") "белых" else "чёрных"}",
                            color = HighChessColors.Text,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.weight(1f))
                        Text(
                            "${p.plays} решений",
                            color = HighChessColors.Muted,
                            fontSize = 12.sp,
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                ChessBoard(
                    fen = current.fen,
                    modifier = Modifier.fillMaxWidth(),
                    orientation = solverColor,
                    lastMove = current.lastMove,
                    selected = selected,
                    legalTargets = legal,
                    checkSquare = checkSq,
                    showCoords = showCoords,
                    interactive = interactive,
                    palette = palette,
                    pieceSet = pieceSet,
                    texture = boardTexture,
                    animate = animations,
                    onSquareTap = { onSquareTap(it) },
                )
                Spacer(Modifier.height(10.dp))

                if (p.themes.isNotEmpty()) {
                    Text(
                        p.themes.joinToString(" · "),
                        color = HighChessColors.Muted,
                        fontSize = 11.sp,
                        maxLines = 2,
                        modifier = Modifier.padding(horizontal = 4.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                }

                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        when (current.status) {
                            "playing" -> {
                                Text(
                                    "Ваш ход",
                                    color = HighChessColors.Primary,
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.SemiBold,
                                )
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Найдите лучший ход за ${if (solverColor == "white") "белых" else "чёрных"}.",
                                    color = HighChessColors.Muted,
                                    fontSize = 13.sp,
                                )
                            }
                            "opponent" -> {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    CircularProgressIndicator(color = HighChessColors.Primary, modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                                    Spacer(Modifier.width(10.dp))
                                    Text("Соперник отвечает…", color = HighChessColors.Muted, fontSize = 14.sp)
                                }
                            }
                            "wrong" -> {
                                Text("Неверно!", color = HighChessColors.Error, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    "Правильное решение: " + p.solution.drop(current.solutionIndex).joinToString(" "),
                                    color = HighChessColors.Muted,
                                    fontSize = 13.sp,
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PillButton(
                                        "Повторить",
                                        onClick = { app.puzzle.retry() },
                                        kind = PillKind.Primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    PillButton(
                                        "Следующая",
                                        onClick = { app.puzzle.loadNext(false) },
                                        kind = PillKind.Surface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                            "solved" -> {
                                Text("Решено!", color = HighChessColors.Success, fontSize = 18.sp, fontWeight = FontWeight.Bold)
                                Spacer(Modifier.height(2.dp))
                                Text(
                                    "Задача ${p.id} пройдена. Рейтинг задачи: ${p.rating}.",
                                    color = HighChessColors.Muted,
                                    fontSize = 13.sp,
                                )
                                Spacer(Modifier.height(10.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    PillButton(
                                        "Следующая задача",
                                        onClick = { app.puzzle.loadNext(false) },
                                        kind = PillKind.Primary,
                                        modifier = Modifier.weight(1f),
                                    )
                                    PillButton(
                                        "Повторить",
                                        onClick = { app.puzzle.retry() },
                                        kind = PillKind.Surface,
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            }
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

package com.zetro.highchess.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import org.json.JSONArray

private val PUZZLE_DIFFICULTIES = listOf(
    "easiest" to "Очень легко",
    "easier" to "Легко",
    "normal" to "Средне",
    "harder" to "Сложно",
    "hardest" to "Очень сложно",
)

private val PUZZLE_THEMES = listOf(
    null to "Любая тема",
    "fork" to "Вилка",
    "pin" to "Связка",
    "mate" to "Мат",
    "endgame" to "Эндшпиль",
    "sacrifice" to "Жертва",
    "opening" to "Дебют",
    "tactical" to "Тактика",
)

private val THEME_LABELS = mapOf(
    "fork" to "вилка", "pin" to "связка", "mate" to "мат", "endgame" to "эндшпиль",
    "sacrifice" to "жертва", "opening" to "дебют", "tactical" to "тактика",
    "middlegame" to "миттельшпиль", "advantage" to "перевес", "crushing" to "разгром",
    "defensiveMove" to "защита", "hangingPiece" to "висящая фигура", "promotion" to "превращение",
    "skewer" to "сквозной удар", "discoveredAttack" to "вскрытое нападение", "xRayAttack" to "рентген",
    "attraction" to "отвлечение", "deflection" to "отвлечение", "intermezzo" to "промежуточный ход",
    "quietMove" to "тихий ход", "backRankMate" to "мат по последней горизонтали",
)

private fun themeLabel(t: String): String = THEME_LABELS[t] ?: t

@Composable
private fun FilterRow(
    options: List<Pair<String?, String>>,
    selected: String?,
    onSelect: (String?) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState())
            .padding(horizontal = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        for ((key, label) in options) {
            val active = key == selected
            Surface(
                color = if (active) HighChessColors.Brown else HighChessColors.Surface,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.clickable { onSelect(key) },
            ) {
                Text(
                    label,
                    color = if (active) HighChessColors.Text else HighChessColors.Muted,
                    fontSize = 12.sp,
                    fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                )
            }
        }
    }
}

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
    val difficultyPref by app.prefs.puzzleDifficulty.collectAsState()
    val streak by app.prefs.puzzleStreak.collectAsState()
    val bestStreak by app.prefs.puzzleBestStreak.collectAsState()
    val hintsUsed by app.prefs.puzzleHintsUsed.collectAsState()
    val historyRaw by app.prefs.puzzleHistory.collectAsState()
    val palette = LocalBoardPalette.current

    var selected by remember { mutableStateOf<String?>(null) }
    var legal by remember { mutableStateOf<Set<String>>(emptySet()) }
    var difficulty by remember { mutableStateOf(difficultyPref) }
    var themeFilter by remember { mutableStateOf<String?>(null) }
    var showHistory by remember { mutableStateOf(false) }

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
                    "Решено: $solvedCount · Ошибок: $failedCount · Серия: $streak (рекорд $bestStreak)",
                    color = HighChessColors.Muted,
                    fontSize = 11.sp,
                )
            }
            IconButton(onClick = { app.puzzle.loadNext(true) }) {
                Icon(Icons.Filled.Today, contentDescription = "Задача дня", tint = HighChessColors.Primary)
            }
            IconButton(onClick = { app.puzzle.loadNext(false) }) {
                Icon(Icons.Filled.Refresh, contentDescription = "Следующая задача", tint = HighChessColors.Muted)
            }
        }

        Spacer(Modifier.height(6.dp))
        Text(
            "Сложность",
            color = HighChessColors.Muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
        FilterRow(PUZZLE_DIFFICULTIES.map { it.first as String? to it.second }, difficulty) { key ->
            val d = key ?: "normal"
            difficulty = d
            app.prefs.setPuzzleDifficulty(d)
            app.puzzle.loadNext(false, d, themeFilter)
        }
        Spacer(Modifier.height(6.dp))
        Text(
            "Тема",
            color = HighChessColors.Muted,
            fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 2.dp),
        )
        FilterRow(PUZZLE_THEMES, themeFilter) { key ->
            themeFilter = key
            app.puzzle.loadNext(false, difficulty, key)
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
                    selected = selected ?: current.hintSquare,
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
                                Spacer(Modifier.height(8.dp))
                                if (current.hintSquare != null) {
                                    val hintText = app.puzzle.hintPieceName() ?: current.hintSquare.uppercase()
                                    Text(
                                        "Подсказка: ${hintText.replaceFirstChar { it.uppercase() }}. Сделайте ход этой фигурой.",
                                        color = HighChessColors.Primary,
                                        fontSize = 13.sp,
                                    )
                                } else {
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        PillButton(
                                            "Подсказка",
                                            onClick = { app.puzzle.useHint() },
                                            kind = PillKind.Surface,
                                        )
                                        Spacer(Modifier.width(8.dp))
                                        Text(
                                            "Подсказок использовано: $hintsUsed",
                                            color = HighChessColors.Muted,
                                            fontSize = 11.sp,
                                        )
                                    }
                                }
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
                                    "Задача ${p.id} пройдена. Рейтинг задачи: ${p.rating}." +
                                        if (current.hintsUsed > 0) " Подсказок: ${current.hintsUsed}." else "",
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
                Spacer(Modifier.height(12.dp))
            }

            // Локальная история решений
            val history = remember(historyRaw) {
                runCatching {
                    val arr = JSONArray(historyRaw)
                    (0 until arr.length()).mapNotNull { i ->
                        val o = arr.optJSONObject(i) ?: return@mapNotNull null
                        Triple(o.optString("id"), o.optBoolean("solved"), o.optString("theme"))
                    }.reversed()
                }.getOrElse { emptyList() }
            }
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { showHistory = !showHistory },
            ) {
                Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "История решений (${history.size})",
                            color = HighChessColors.Text,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.weight(1f),
                        )
                        Text(
                            if (showHistory) "Скрыть" else "Показать",
                            color = HighChessColors.Primary,
                            fontSize = 12.sp,
                        )
                    }
                    if (showHistory) {
                        Spacer(Modifier.height(8.dp))
                        if (history.isEmpty()) {
                            Text("Пока нет решённых задач.", color = HighChessColors.Muted, fontSize = 12.sp)
                        } else {
                            for ((id, solved, theme) in history.take(15)) {
                                Row(
                                    modifier = Modifier.padding(vertical = 3.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        if (solved) "✓" else "✕",
                                        color = if (solved) HighChessColors.Success else HighChessColors.Error,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.Bold,
                                        modifier = Modifier.width(20.dp),
                                    )
                                    Text(
                                        "Задача $id" + if (theme.isNotBlank()) " · ${themeLabel(theme)}" else "",
                                        color = HighChessColors.Text,
                                        fontSize = 12.sp,
                                    )
                                }
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

package com.zetro.highchess.ui

import android.content.Intent
import android.widget.Toast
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.core.LocalMoveSound
import com.zetro.highchess.core.boardPalette
import com.zetro.highchess.game.ENGINE_LEVELS
import com.zetro.highchess.game.LocalGameUi
import com.zetro.highchess.game.LocalMode
import com.zetro.highchess.game.engineLevelName
import com.zetro.highchess.game.formatClock
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.SwapVert

private val LOCAL_TIME_CONTROLS = listOf(
    Triple(0, 0, "Без часов"),
    Triple(180, 2, "3+2"),
    Triple(300, 0, "5+0"),
    Triple(600, 0, "10+0"),
    Triple(900, 10, "15+10"),
)

@Composable
fun LocalGameScreen(
    app: App,
    engineMode: Boolean,
    onBack: () -> Unit,
) {
    val context = LocalContext.current
    val g by app.localGame.game.collectAsState()
    val notice by app.localGame.notice.collectAsState()

    LaunchedEffect(notice) {
        notice?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            app.localGame.notice.value = null
        }
    }

    DisposableEffect(Unit) {
        app.localGame.onScreenOpen()
        onDispose { app.localGame.onScreenClosed() }
    }

    val cur = g
    if (cur != null && cur.active) {
        ActiveLocalGame(app, cur, onBack)
    } else {
        LocalSetup(app, initialEngine = engineMode, onBack = onBack)
    }
}

// ---------------------------------------------------------------- Setup

@Composable
private fun ChoiceChip(text: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        color = if (selected) HighChessColors.Brown else HighChessColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Box(modifier = Modifier.padding(vertical = 11.dp, horizontal = 8.dp), contentAlignment = Alignment.Center) {
            Text(
                text,
                color = if (selected) HighChessColors.Text else HighChessColors.Muted,
                fontSize = 14.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
                maxLines = 1,
            )
        }
    }
}

@Composable
private fun LocalSetup(app: App, initialEngine: Boolean, onBack: () -> Unit) {
    var engineMode by remember { mutableStateOf(initialEngine) }
    var clockIndex by remember { mutableStateOf(2) }
    var humanColor by remember { mutableStateOf(app.prefs.localColor.value.ifBlank { "white" }) }
    val engineSkill by app.prefs.engineSkill.collectAsState()
    val engineDepth by app.prefs.engineDepth.collectAsState()
    val engineMovetime by app.prefs.engineMovetimeMs.collectAsState()
    val engineThreads by app.prefs.engineThreads.collectAsState()
    val engineHash by app.prefs.engineHash.collectAsState()
    var showAdvanced by remember { mutableStateOf(false) }
    val engineAvailable = app.engine.available

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader(if (engineMode) "Игра против Stockfish" else "Локальная игра", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                ChoiceChip("Два игрока", !engineMode, Modifier.weight(1f)) { engineMode = false }
                ChoiceChip("Против Stockfish", engineMode, Modifier.weight(1f)) { engineMode = true }
            }
            Spacer(Modifier.height(16.dp))

            if (engineMode) {
                if (!engineAvailable) {
                    Surface(color = HighChessColors.Surface, shape = RoundedCornerShape(14.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(
                            "Движок Stockfish не встроен в эту сборку APK. Он поставляется в официальной сборке для arm64 — тогда игра против компьютера станет доступна.",
                            color = HighChessColors.Error,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(14.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                }
                SectionTitle("Ваш цвет")
                Spacer(Modifier.height(8.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for ((key, label) in listOf("white" to "Белые", "black" to "Чёрные", "random" to "Случайно")) {
                        ChoiceChip(label, humanColor == key, Modifier.weight(1f)) {
                            humanColor = key
                            app.prefs.setLocalColor(key)
                        }
                    }
                }
                Spacer(Modifier.height(16.dp))

                SectionTitle("Уровень сложности")
                Spacer(Modifier.height(8.dp))
                for (row in ENGINE_LEVELS.chunked(4)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                        for ((skill, name) in row) {
                            ChoiceChip(name, engineSkill == skill, Modifier.weight(1f)) {
                                app.prefs.setEngineSkill(skill)
                            }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                }
                Text(
                    "Skill Level ${engineSkill} из 20 · ${engineLevelName(engineSkill)}",
                    color = HighChessColors.Muted,
                    fontSize = 12.sp,
                )
                Spacer(Modifier.height(16.dp))
            }

            SectionTitle("Контроль времени")
            Spacer(Modifier.height(8.dp))
            for (row in LOCAL_TIME_CONTROLS.chunked(3)) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                    for ((limit, inc, label) in row) {
                        val idx = LOCAL_TIME_CONTROLS.indexOfFirst { it.first == limit && it.second == inc }
                        ChoiceChip(label, clockIndex == idx, Modifier.weight(1f)) { clockIndex = idx }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }

            if (engineMode) {
                Text(
                    if (showAdvanced) "Скрыть настройки движка" else "Настройки движка (глубина, время, потоки)",
                    color = HighChessColors.Primary,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable { showAdvanced = !showAdvanced }
                        .padding(vertical = 6.dp),
                )
                if (showAdvanced) {
                    Surface(
                        color = HighChessColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(modifier = Modifier.padding(14.dp)) {
                            SliderRow("Глубина поиска: $engineDepth", engineDepth.toFloat(), 2f..24f, (engineDepth - 2).toInt()) {
                                app.prefs.setEngineDepth(it)
                            }
                            SliderRow(
                                "Лимит времени на ход: " + if (engineMovetime == 0) "по глубине" else "$engineMovetime мс",
                                engineMovetime.toFloat(), 0f..3000f, 29,
                            ) { app.prefs.setEngineMovetime(it) }
                            SliderRow("Потоки CPU: $engineThreads", engineThreads.toFloat(), 1f..8f, 6) {
                                app.prefs.setEngineThreads(it)
                            }
                            SliderRow("Хэш: $engineHash МБ", engineHash.toFloat(), 16f..256f, 14) {
                                app.prefs.setEngineHash((it / 16) * 16)
                            }
                            Text(
                                "Если задан лимит времени, он важнее глубины. Изменения применяются со следующей партии.",
                                color = HighChessColors.Muted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
            }

            val tc = LOCAL_TIME_CONTROLS[clockIndex]
            val colorToUse = if (engineMode) humanColor else "white"
            PillButton(
                text = if (engineMode) "Начать партию против Stockfish" else "Начать локальную партию",
                onClick = {
                    app.localGame.start(
                        mode = if (engineMode) LocalMode.ENGINE else LocalMode.LOCAL,
                        humanColor = colorToUse,
                        clockLimitSec = tc.first,
                        clockIncSec = tc.second,
                    )
                },
                enabled = !engineMode || engineAvailable,
                kind = PillKind.Primary,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(10.dp))
            Text(
                if (engineMode) {
                    "Партия идёт полностью на устройстве. Движок Stockfish (GPLv3) работает в отдельном процессе и считает в фоне."
                } else {
                    "Оба игрока ходят на одном устройстве. Партия сохраняется и продолжится после перезапуска приложения."
                },
                color = HighChessColors.Muted,
                fontSize = 12.sp,
                lineHeight = 16.sp,
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun SliderRow(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    steps: Int,
    onChange: (Int) -> Unit,
) {
    Column {
        Text(label, color = HighChessColors.Text, fontSize = 13.sp)
        Slider(
            value = value.coerceIn(range.start, range.endInclusive),
            onValueChange = { onChange(it.toInt()) },
            valueRange = range,
            steps = steps.coerceAtLeast(0),
            colors = SliderDefaults.colors(
                thumbColor = HighChessColors.Primary,
                activeTrackColor = HighChessColors.Brown,
                inactiveTrackColor = HighChessColors.SurfaceHigh,
            ),
        )
    }
}

// ---------------------------------------------------------------- Active game

@Composable
private fun ActiveLocalGame(app: App, g: LocalGameUi, onBack: () -> Unit) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val boardTheme by app.prefs.boardTheme.collectAsState()
    val overrides by app.plugins.themeOverrides.collectAsState()
    val pieceSet by app.prefs.pieceSet.collectAsState()
    val boardTexture by app.prefs.boardTexture.collectAsState()
    val showCoords by app.prefs.showCoords.collectAsState()
    val soundOn by app.prefs.soundOn.collectAsState()
    val volume by app.prefs.soundVolume.collectAsState()
    val palette = remember(boardTheme, overrides) { boardPalette(boardTheme, overrides) }

    var selected by remember(g.id) { mutableStateOf<String?>(null) }
    var promoFrom by remember { mutableStateOf<String?>(null) }
    var promoTo by remember { mutableStateOf<String?>(null) }
    var flipped by remember(g.id) { mutableStateOf(false) }
    var confirmResign by remember { mutableStateOf(false) }
    var confirmNew by remember { mutableStateOf(false) }

    LaunchedEffect(g.id, g.fen) { selected = null }

    // Звук на каждый новый ход
    var prevCount by remember(g.id) { mutableStateOf(-1) }
    LaunchedEffect(g.id, g.moves.size, g.finished) {
        val count = g.moves.size
        if (prevCount >= 0 && count > prevCount && soundOn) {
            val last = g.moves.lastOrNull()
            if (last != null) {
                app.sounds.forMove(
                    LocalMoveSound(
                        isCapture = last.captured,
                        isCastle = last.isCastle,
                        isPromotion = last.isPromotion,
                        isCheck = last.isCheck,
                        isEnd = g.finished,
                    ),
                    volume / 100f,
                )
            }
        }
        prevCount = count
    }

    val baseOrientation = if (g.mode == LocalMode.ENGINE) g.humanColor else "white"
    val orientation = if (flipped) (if (baseOrientation == "white") "black" else "white") else baseOrientation
    val interactive = app.localGame.canHumanInteract(g)
    val legalTargets: Set<String> = remember(g.fen, selected, interactive) {
        if (selected != null && interactive) app.localGame.legalTargets(g.fen, selected!!) else emptySet()
    }
    val canDrag: (String) -> Boolean = { sq ->
        if (!interactive) false else {
            val ch = ChessUtil.pieceAt(g.fen, sq)
            ch != null && ((g.turn == "white" && ch.isUpperCase()) || (g.turn == "black" && ch.isLowerCase()))
        }
    }
    val onSquareTap: (String) -> Unit = { square ->
        if (interactive) {
            val sel = selected
            if (sel == null) {
                val ch = ChessUtil.pieceAt(g.fen, square)
                if (ch != null && ((g.turn == "white" && ch.isUpperCase()) || (g.turn == "black" && ch.isLowerCase()))) {
                    selected = square
                }
            } else if (sel == square) {
                selected = null
            } else {
                val moving = ChessUtil.pieceAt(g.fen, sel)
                val target = ChessUtil.pieceAt(g.fen, square)
                if (target != null && moving != null && target.isUpperCase() == moving.isUpperCase()) {
                    selected = square
                } else if (square in legalTargets) {
                    if (app.localGame.needsPromotion(g.fen, sel, square)) {
                        promoFrom = sel
                        promoTo = square
                    } else {
                        app.localGame.playHuman(sel, square)
                        selected = null
                    }
                } else {
                    selected = null
                }
            }
        }
    }

    val topColor = if (orientation == "white") "black" else "white"
    val bottomColor = orientation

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
                if (g.mode == LocalMode.ENGINE) "Против Stockfish" else "Локальная партия",
                color = HighChessColors.Text,
                fontSize = 20.sp,
                fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f),
            )
            IconButton(onClick = { flipped = !flipped }) {
                Icon(Icons.Filled.SwapVert, contentDescription = "Перевернуть доску", tint = HighChessColors.Muted)
            }
            TextButton(onClick = { if (g.moves.isEmpty() || g.finished) app.localGame.newGame() else confirmNew = true }) {
                Text("Новая", color = HighChessColors.Primary, fontSize = 14.sp)
            }
        }

        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 12.dp),
        ) {
            PlayerBar(app, g, topColor)
            if (g.mode == LocalMode.ENGINE && g.engineThinking && topColor != g.humanColor) {
                EngineThinkingRow(g)
            }
            Spacer(Modifier.height(6.dp))
            ChessBoard(
                fen = g.fen,
                modifier = Modifier.fillMaxWidth(),
                orientation = orientation,
                lastMove = g.lastMove,
                selected = selected,
                legalTargets = legalTargets,
                checkSquare = g.checkSquare,
                showCoords = showCoords,
                interactive = interactive,
                palette = palette,
                pieceSet = pieceSet,
                texture = boardTexture,
                canDrag = canDrag,
                onSquareTap = onSquareTap,
            )
            Spacer(Modifier.height(6.dp))
            if (g.mode == LocalMode.ENGINE && g.engineThinking && topColor == g.humanColor) {
                EngineThinkingRow(g)
            }
            PlayerBar(app, g, bottomColor)

            if (g.engineError != null) {
                Spacer(Modifier.height(6.dp))
                Text(g.engineError, color = HighChessColors.Error, fontSize = 13.sp)
            }

            Spacer(Modifier.height(10.dp))
            Surface(
                color = if (g.finished) HighChessColors.Brown.copy(alpha = 0.35f) else HighChessColors.Surface,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(
                    text = when {
                        g.finished -> g.resultLabel.ifBlank { "Партия завершена" }
                        g.engineThinking -> "Stockfish думает…"
                        g.mode == LocalMode.ENGINE -> if (g.turn == g.humanColor) {
                            if (g.checkSquare != null) "Ваш ход · шах!" else "Ваш ход"
                        } else "Ход Stockfish"
                        else -> {
                            val side = if (g.turn == "white") "белых" else "чёрных"
                            if (g.checkSquare != null) "Ход $side · шах!" else "Ход $side"
                        }
                    },
                    color = if (g.finished) HighChessColors.Text else HighChessColors.Primary,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                )
            }

            if (g.moves.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                MoveList(g)
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton(
                    text = "Отменить ход",
                    onClick = { app.localGame.undo() },
                    enabled = g.moves.isNotEmpty() && !g.engineThinking,
                    kind = PillKind.Surface,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = "Сдаться",
                    onClick = { confirmResign = true },
                    enabled = !g.finished && !g.engineThinking,
                    kind = PillKind.Brown,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton(
                    text = "PGN",
                    onClick = {
                        clipboard.setText(AnnotatedString(app.localGame.pgn(g)))
                        Toast.makeText(context, "PGN скопирован", Toast.LENGTH_SHORT).show()
                    },
                    kind = PillKind.Surface,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = "FEN",
                    onClick = {
                        clipboard.setText(AnnotatedString(g.fen))
                        Toast.makeText(context, "FEN скопирован", Toast.LENGTH_SHORT).show()
                    },
                    kind = PillKind.Surface,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    text = "Поделиться",
                    onClick = {
                        try {
                            val send = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_SUBJECT, "Партия HighChess")
                                putExtra(Intent.EXTRA_TEXT, app.localGame.pgn(g))
                            }
                            context.startActivity(Intent.createChooser(send, "Поделиться PGN"))
                        } catch (e: Exception) {
                            Toast.makeText(context, "Не удалось открыть меню «Поделиться»", Toast.LENGTH_SHORT).show()
                        }
                    },
                    kind = PillKind.Surface,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    if (promoFrom != null && promoTo != null) {
        val from = promoFrom!!
        val to = promoTo!!
        AlertDialog(
            onDismissRequest = { promoFrom = null; promoTo = null },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            title = { Text("Превращение пешки") },
            text = {
                Column {
                    for ((piece, label) in listOf("q" to "Ферзь", "r" to "Ладья", "b" to "Слон", "n" to "Конь")) {
                        Text(
                            label,
                            color = HighChessColors.Text,
                            fontSize = 16.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    app.localGame.playHuman(from, to, piece)
                                    promoFrom = null
                                    promoTo = null
                                    selected = null
                                }
                                .padding(vertical = 12.dp),
                        )
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = { promoFrom = null; promoTo = null }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }

    if (confirmResign) {
        AlertDialog(
            onDismissRequest = { confirmResign = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Сдаться?") },
            text = {
                Text(
                    if (g.mode == LocalMode.ENGINE) "Партия будет засчитана как поражение."
                    else "Сдаётся ${if (g.turn == "white") "белый" else "чёрный"} игрок.",
                )
            },
            confirmButton = {
                TextButton(onClick = { confirmResign = false; app.localGame.resign() }) {
                    Text("Сдаться", color = HighChessColors.Error, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResign = false }) { Text("Отмена", color = HighChessColors.Muted) }
            },
        )
    }

    if (confirmNew) {
        AlertDialog(
            onDismissRequest = { confirmNew = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Начать новую партию?") },
            text = { Text("Текущая незавершённая партия будет закрыта без сохранения в историю.") },
            confirmButton = {
                TextButton(onClick = { confirmNew = false; app.localGame.newGame() }) {
                    Text("Начать", color = HighChessColors.Primary, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmNew = false }) { Text("Отмена", color = HighChessColors.Muted) }
            },
        )
    }
}

@Composable
private fun EngineThinkingRow(g: LocalGameUi) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
    ) {
        CircularProgressIndicator(color = HighChessColors.Primary, modifier = Modifier.size(14.dp), strokeWidth = 2.dp)
        Spacer(Modifier.width(8.dp))
        val txt = buildString {
            append("Stockfish считает")
            if (g.engineDepth > 0) append(" · глубина ${g.engineDepth}")
            if (g.engineEval.isNotBlank()) append(" · оценка ${g.engineEval}")
        }
        Text(txt, color = HighChessColors.Muted, fontSize = 12.sp)
    }
}

@Composable
private fun PlayerBar(app: App, g: LocalGameUi, color: String) {
    val name = if (color == "white") app.localGame.whiteName(g) else app.localGame.blackName(g)
    val active = !g.finished && g.turn == color
    val isEngineSide = g.mode == LocalMode.ENGINE && color != g.humanColor
    Surface(
        color = if (active) HighChessColors.SurfaceHigh else HighChessColors.Surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(10.dp)
                    .background(if (color == "white") Color(0xFFF2EFE9) else Color(0xFF1B1917), RoundedCornerShape(3.dp)),
            )
            Spacer(Modifier.width(8.dp))
            Text(
                name,
                color = HighChessColors.Text,
                fontSize = 14.sp,
                fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                modifier = Modifier.weight(1f),
            )
            if (isEngineSide) {
                Text("Skill ${g.engineSkill}", color = HighChessColors.Muted, fontSize = 11.sp)
                Spacer(Modifier.width(10.dp))
            }
            if (g.hasClock) {
                val ms = if (color == "white") g.wtimeMs else g.btimeMs
                Surface(
                    color = if (active) HighChessColors.Brown else HighChessColors.SurfaceHigh,
                    shape = RoundedCornerShape(8.dp),
                ) {
                    Text(
                        formatClock(ms),
                        color = if (active) HighChessColors.Text else HighChessColors.Muted,
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                    )
                }
            }
        }
    }
}

@Composable
private fun MoveList(g: LocalGameUi) {
    val listState = rememberLazyListState()
    val pairs = remember(g.moves) { g.moves.chunked(2) }
    LaunchedEffect(pairs.size) {
        if (pairs.isNotEmpty()) listState.scrollToItem(pairs.size - 1)
    }
    Surface(
        color = HighChessColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        LazyColumn(
            state = listState,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 44.dp, max = 150.dp)
                .padding(horizontal = 12.dp, vertical = 6.dp),
        ) {
            itemsIndexed(pairs) { idx, pair ->
                Row(modifier = Modifier.padding(vertical = 3.dp)) {
                    Text(
                        "${idx + 1}.",
                        color = HighChessColors.Muted,
                        fontSize = 13.sp,
                        modifier = Modifier.width(32.dp),
                    )
                    for (i in pair.indices) {
                        val move = pair[i]
                        val isLast = idx * 2 + i == g.moves.size - 1
                        Text(
                            move.san,
                            color = if (isLast) HighChessColors.Primary else HighChessColors.Text,
                            fontSize = 13.sp,
                            fontWeight = if (isLast) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.width(70.dp),
                        )
                    }
                }
            }
        }
    }
}

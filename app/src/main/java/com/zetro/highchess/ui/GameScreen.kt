package com.zetro.highchess.ui

import android.os.SystemClock
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.zetro.highchess.game.GameUi
import com.zetro.highchess.game.PlayerInfo
import kotlinx.coroutines.delay

fun formatClock(ms: Long): String {
    val total = if (ms <= 0) 0 else ((ms + 999) / 1000).toInt()
    val m = total / 60
    val s = total % 60
    return "%d:%02d".format(m, s)
}

@Composable
private fun PlayerBar(
    player: PlayerInfo,
    clockMs: Long,
    active: Boolean,
    isMe: Boolean,
    showClock: Boolean,
    hasClock: Boolean,
) {
    Surface(
        color = if (active) HighChessColors.SurfaceHigh else HighChessColors.Surface,
        shape = RoundedCornerShape(12.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(32.dp)
                    .background(HighChessColors.BrownDark, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    (player.name.ifBlank { "?" }).take(1).uppercase(),
                    color = HighChessColors.Text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Bold,
                )
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val name = player.displayName.ifBlank { "Ожидание…" }
                Text(
                    name + if (isMe) " (вы)" else "",
                    color = HighChessColors.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                if (player.rating > 0) {
                    Text("${player.rating}", color = HighChessColors.Muted, fontSize = 12.sp)
                }
            }
            if (showClock) {
                Surface(
                    color = if (active) HighChessColors.Primary else HighChessColors.SurfaceHigh,
                    shape = RoundedCornerShape(10.dp),
                ) {
                    Text(
                        if (hasClock) formatClock(clockMs) else "—",
                        color = if (active) HighChessColors.OnPrimary else HighChessColors.Text,
                        fontSize = 19.sp,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                    )
                }
            }
        }
    }
}

@Composable
fun GameScreen(
    app: App,
    g: GameUi,
    onNewGame: () -> Unit,
) {
    val context = LocalContext.current
    val showCoords by app.prefs.showCoords.collectAsState()
    val pieceSet by app.prefs.pieceSet.collectAsState()
    val boardTexture by app.prefs.boardTexture.collectAsState()
    val animations by app.prefs.showAnimations.collectAsState()
    val palette = LocalBoardPalette.current
    val premoveEnabled by app.prefs.premoveEnabled.collectAsState()

    var selected by remember(g.gameId) { mutableStateOf<String?>(null) }
    var legal by remember(g.gameId) { mutableStateOf<Set<String>>(emptySet()) }
    var flipped by remember(g.gameId) { mutableStateOf(false) }
    var promoFrom by remember { mutableStateOf<String?>(null) }
    var promoTo by remember { mutableStateOf<String?>(null) }
    var confirmResign by remember { mutableStateOf(false) }
    var confirmAbort by remember { mutableStateOf(false) }
    var now by remember { mutableStateOf(SystemClock.elapsedRealtime()) }

    val myColor = g.myColor ?: "white"
    val orientation = if (flipped) {
        if (myColor == "white") "black" else "white"
    } else {
        myColor
    }
    val myId = app.auth.account.value?.id ?: ""

    LaunchedEffect(g.finished, g.turn) {
        if (!g.finished) {
            while (true) {
                now = SystemClock.elapsedRealtime()
                delay(100)
            }
        }
    }

    LaunchedEffect(g.moves.size) {
        if (g.moves.isNotEmpty() && app.prefs.soundOn.value) {
            app.sounds.play(Sfx.Move, app.prefs.soundVolume.value / 100f)
        }
    }

    LaunchedEffect(g.fen) {
        selected = null
        legal = emptySet()
    }

    val turn = g.turn
    val hasClock = g.clockInitial > 0 || g.wtime > 0 || g.btime > 0
    fun remaining(base: Long, color: String): Long {
        if (g.finished) return base.coerceAtLeast(0)
        if (turn != color) return base.coerceAtLeast(0)
        return (base - (now - g.clockSyncedAt)).coerceAtLeast(0)
    }

    val whiteMs = remaining(g.wtime, "white")
    val blackMs = remaining(g.btime, "black")

    val topColor = if (orientation == "white") "black" else "white"
    val bottomColor = if (orientation == "white") "white" else "black"

    fun playerFor(color: String): PlayerInfo = if (color == "white") g.white else g.black

    val canPremove = premoveEnabled && !g.finished && !g.loading && g.connected && g.myColor != null && !g.myTurn && !g.movePending

    fun selectSquare(sq: String) {
        val piece = ChessUtil.pieceAt(g.fen, sq)
        val mine = piece != null && ((myColor == "white") == piece.isUpperCase())
        if (mine) {
            selected = sq
            legal = if (g.myTurn) {
                ChessUtil.legalMoves(g.fen)
                    .filter { it.startsWith(sq) && it.length >= 4 }
                    .map { it.substring(2, 4) }
                    .toSet()
            } else emptySet()
        } else {
            selected = null
            legal = emptySet()
        }
    }

    fun onSquareTap(sq: String) {
        if (g.finished || g.loading || !g.connected || g.movePending) return
        if (!g.myTurn) {
            // Пременов: пока ходит соперник, выбираем свою фигуру и клетку назначения.
            if (!canPremove) return
            val sel = selected
            if (sel == null) {
                selectSquare(sq)
                return
            }
            if (sq == sel) {
                selected = null
                return
            }
            val piece = ChessUtil.pieceAt(g.fen, sel)
            val mine = piece != null && ((myColor == "white") == piece.isUpperCase())
            if (!mine) {
                selectSquare(sq)
                return
            }
            if (app.game.addPremove(sel + sq)) {
                selected = null
                legal = emptySet()
            } else {
                selectSquare(sq)
            }
            return
        }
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
        val candidates = ChessUtil.legalMoves(g.fen).filter { it.startsWith(sel) && it.substring(2, 4) == sq }
        if (candidates.isEmpty()) {
            selectSquare(sq)
            return
        }
        val promo = candidates.firstOrNull { it.length >= 5 }
        if (promo != null) {
            promoFrom = sel
            promoTo = sq
            return
        }
        app.game.playUci(candidates.first())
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
                .padding(horizontal = 4.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                if (g.finished) app.game.closeFinished() else app.game.minimize()
            }) {
                Icon(Icons.Filled.ArrowBack, contentDescription = "Назад", tint = HighChessColors.Text)
            }
            Column(Modifier.weight(1f)) {
                Text("Партия", color = HighChessColors.Text, fontSize = 19.sp, fontWeight = FontWeight.Medium)
                val sub = listOfNotNull(
                    g.speed.takeIf { it.isNotBlank() },
                    if (g.rated) "рейтинговая" else "без рейтинга",
                ).joinToString(" · ")
                if (g.loading) {
                    Text("Подключение…", color=HighChessColors.Muted, fontSize = 12.sp)
                } else if (g.reconnecting) {
                    Text("Связь потеряна · переподключение…", color = HighChessColors.Error, fontSize = 12.sp)
                } else if (sub.isNotBlank()) {
                    Text(sub, color = HighChessColors.Muted, fontSize = 12.sp)
                }
            }
            IconButton(onClick = { flipped = !flipped }) {
                Icon(Icons.Filled.SwapVert, contentDescription = "Перевернуть доску", tint = HighChessColors.Muted)
            }
        }

        Column(modifier = Modifier.padding(horizontal = 10.dp)) {
            if (g.loading) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 80.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        CircularProgressIndicator(color = HighChessColors.Primary)
                        Spacer(Modifier.height(14.dp))
                        Text("Загрузка партии…", color = HighChessColors.Muted, fontSize = 14.sp)
                    }
                }
            } else {
                PlayerBar(
                    player = playerFor(topColor),
                    clockMs = if (topColor == "white") whiteMs else blackMs,
                    active = !g.finished && turn == topColor,
                    isMe = myId.isNotBlank() && playerFor(topColor).id == myId,
                    showClock = true,
                    hasClock = hasClock,
                )
                Spacer(Modifier.height(6.dp))
                ChessBoard(
                    fen = g.fen,
                    modifier = Modifier.fillMaxWidth(),
                    orientation = orientation,
                    lastMove = g.lastMove,
                    selected = selected ?: g.premoves.lastOrNull()?.take(2),
                    legalTargets = legal,
                    checkSquare = remember(g.fen) { ChessUtil.checkSquare(g.fen) },
                    showCoords = showCoords,
                    interactive = !g.finished && !g.loading && !g.movePending && g.connected && (g.myTurn || canPremove),
                    palette = palette,
                    pieceSet = pieceSet,
                    texture = boardTexture,
                    animate = animations,
                    canDrag = { sq ->
                        if (g.finished || g.loading || g.movePending || !g.connected) false
                        else if (!g.myTurn && !canPremove) false
                        else run {
                            val piece = ChessUtil.pieceAt(g.fen, sq)
                            piece != null && ((myColor == "white") == piece.isUpperCase())
                        }
                    },
                    onSquareTap = { onSquareTap(it) },
                )
                Spacer(Modifier.height(6.dp))
                PlayerBar(
                    player = playerFor(bottomColor),
                    clockMs = if (bottomColor == "white") whiteMs else blackMs,
                    active = !g.finished && turn == bottomColor,
                    isMe = myId.isNotBlank() && playerFor(bottomColor).id == myId,
                    showClock = true,
                    hasClock = hasClock,
                )

                if (premoveEnabled && (g.premoves.isNotEmpty() || canPremove)) {
                    Spacer(Modifier.height(8.dp))
                    Surface(
                        color = HighChessColors.Surface,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(Modifier.weight(1f)) {
                                if (g.premoves.isEmpty()) {
                                    Text("Пременов нет", color = HighChessColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        "Пока ходит соперник, выберите свою фигуру и клетку — ход выполнится автоматически, если останется легальным.",
                                        color = HighChessColors.Muted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                    )
                                } else {
                                    Text("Пременов: ${g.premoves.size}", color = HighChessColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                                    Text(
                                        g.premoves.joinToString("  ") { it.chunked(2).joinToString("–") },
                                        color = HighChessColors.Primary,
                                        fontSize = 13.sp,
                                        fontWeight = FontWeight.SemiBold,
                                    )
                                    Text(
                                        "Очередь проверяется по новой позиции; невозможный ход отменит оставшиеся премувы.",
                                        color = HighChessColors.Muted,
                                        fontSize = 11.sp,
                                        lineHeight = 15.sp,
                                    )
                                }
                            }
                            if (g.premoves.isNotEmpty()) {
                                TextButton(onClick = { app.game.clearPremoves() }) {
                                    Text("Очистить", color = HighChessColors.Primary, fontSize = 12.sp)
                                }
                            }
                        }
                    }
                }

                Spacer(Modifier.height(10.dp))

                if (g.finished) {
                    Surface(
                        color = HighChessColors.Surface,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                        ) {
                            val headline = when {
                                g.winner != null && g.myColor != null && g.winner == g.myColor -> "Вы победили!"
                                g.winner != null && g.myColor != null -> "Вы проиграли"
                                g.winner == null && g.status in listOf("stalemate", "draw", "timeout", "outoftime", "insufficientMaterialClaim") -> "Ничья"
                                g.status == "aborted" || g.status == "noStart" -> "Партия не состоялась"
                                else -> "Партия завершена"
                            }
                            Text(headline, color = HighChessColors.Text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                            Spacer(Modifier.height(4.dp))
                            Text(
                                app.game.resultText(g) + (g.winner?.let { w ->
                                    " · победа " + if (w == "white") "белых" else "чёрных"
                                } ?: ""),
                                color = HighChessColors.Muted,
                                fontSize = 13.sp,
                                textAlign = TextAlign.Center,
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
                        PillButton("Новая партия", onClick = onNewGame, kind = PillKind.Primary, modifier = Modifier.weight(1f))
                        PillButton("Закрыть", onClick = { app.game.closeFinished() }, kind = PillKind.Surface, modifier = Modifier.weight(1f))
                    }
                } else {
                    val statusText = when {
                        g.reconnecting -> "Переподключение к партии…"
                        !g.connected -> "Связь с партией потеряна"
                        g.myColor == null -> "Наблюдение за партией"
                        g.movePending -> "Ход отправлен…"
                        g.myTurn -> if (ChessUtil.checkSquare(g.fen) != null) "Ваш ход · шах!" else "Ваш ход"
                        else -> if (ChessUtil.checkSquare(g.fen) != null) "Ход соперника · шах!" else "Ход соперника"
                    }
                    Text(
                        statusText,
                        color = if (g.myTurn) HighChessColors.Primary else HighChessColors.Muted,
                        fontSize = 14.sp,
                        fontWeight = if (g.myTurn) FontWeight.SemiBold else FontWeight.Normal,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        textAlign = TextAlign.Center,
                    )

                    val drawOfferBy = g.drawOfferBy
                    if (drawOfferBy != null && g.myColor != null) {
                        Spacer(Modifier.height(4.dp))
                        if (drawOfferBy == g.myColor) {
                            Text(
                                "Вы предложили ничью",
                                color = HighChessColors.Muted,
                                fontSize = 13.sp,
                                modifier = Modifier.fillMaxWidth(),
                                textAlign = TextAlign.Center,
                            )
                        } else {
                            Surface(
                                color = HighChessColors.Surface,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text("Соперник предлагает ничью", color = HighChessColors.Text, fontSize = 14.sp)
                                    Spacer(Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        PillButton("Принять", onClick = { app.game.acceptDraw() }, kind = PillKind.Primary, modifier = Modifier.weight(1f))
                                        PillButton("Отклонить", onClick = { app.game.declineDraw() }, kind = PillKind.Surface, modifier = Modifier.weight(1f))
                                    }
                                }
                            }
                        }
                    }

                    if (g.myColor != null) {
                        Spacer(Modifier.height(10.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                            if (drawOfferBy == null) {
                                PillButton(
                                    "Ничья",
                                    onClick = { app.game.offerDraw() },
                                    kind = PillKind.Surface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            if (g.moves.size <= 1 && g.myColor != null) {
                                PillButton(
                                    "Прервать",
                                    onClick = { confirmAbort = true },
                                    kind = PillKind.Surface,
                                    modifier = Modifier.weight(1f),
                                )
                            }
                            PillButton(
                                "Сдаться",
                                onClick = { confirmResign = true },
                                kind = PillKind.Brown,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                }
            }

            if (g.moves.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Text("Ходы", color = HighChessColors.Muted, fontSize = 12.sp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            ChessUtil.moveText(g.moves, 20),
                            color = HighChessColors.Text,
                            fontSize = 14.sp,
                            lineHeight = 19.sp,
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }
    }

    if (promoFrom != null && promoTo != null) {
        AlertDialog(
            onDismissRequest = {
                promoFrom = null
                promoTo = null
            },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            title = { Text("Превращение пешки") },
            text = {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    val choices = listOf("q" to "Ферзь", "r" to "Ладья", "b" to "Слон", "n" to "Конь")
                    for ((code, label) in choices) {
                        Surface(
                            color = HighChessColors.SurfaceHigh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable {
                                    val from = promoFrom
                                    val to = promoTo
                                    promoFrom = null
                                    promoTo = null
                                    if (from != null && to != null) {
                                        app.game.playUci(ChessUtil.promoUci(from, to, code))
                                        selected = null
                                        legal = emptySet()
                                    }
                                },
                        ) {
                            Text(
                                label,
                                color = HighChessColors.Text,
                                fontSize = 14.sp,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.padding(vertical = 12.dp, horizontal = 2.dp),
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = {
                TextButton(onClick = {
                    promoFrom = null
                    promoTo = null
                }) {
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
            text = { Text("Партия будет завершена и засчитана как поражение.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmResign = false
                    app.game.resign()
                }) {
                    Text("Сдаться", color = HighChessColors.Error, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmResign = false }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }

    if (confirmAbort) {
        AlertDialog(
            onDismissRequest = { confirmAbort = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Прервать партию?") },
            text = { Text("Партия будет отменена без изменения рейтинга. Это возможно только в начале игры.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmAbort = false
                    app.game.abort()
                }) {
                    Text("Прервать", color = HighChessColors.Error, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmAbort = false }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }
}

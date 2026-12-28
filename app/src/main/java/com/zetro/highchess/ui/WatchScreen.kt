package com.zetro.highchess.ui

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
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.core.LocalBoardPalette
import com.zetro.highchess.watch.TV_CHANNELS
import com.zetro.highchess.watch.WatchPlayer
import com.zetro.highchess.watch.WatchUi

@Composable
private fun WatchPlayerBar(player: WatchPlayer, clockSeconds: Int, active: Boolean) {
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
                Text(
                    player.displayName.ifBlank { "Ожидание…" },
                    color = HighChessColors.Text,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                if (player.rating > 0) {
                    Text("${player.rating}", color = HighChessColors.Muted, fontSize = 12.sp)
                }
            }
            Surface(
                color = if (active) HighChessColors.Primary else HighChessColors.SurfaceHigh,
                shape = RoundedCornerShape(10.dp),
            ) {
                Text(
                    formatClock(clockSeconds * 1000L),
                    color = if (active) HighChessColors.OnPrimary else HighChessColors.Text,
                    fontSize = 18.sp,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                )
            }
        }
    }
}

@Composable
fun WatchScreen(app: App) {
    val ui by app.watch.ui.collectAsState()
    val showCoords by app.prefs.showCoords.collectAsState()
    val pieceSet by app.prefs.pieceSet.collectAsState()
    val boardTexture by app.prefs.boardTexture.collectAsState()
    val palette = LocalBoardPalette.current

    LaunchedEffect(Unit) {
        app.watch.connect(app.watch.ui.value.channel)
    }
    DisposableEffect(Unit) {
        onDispose { app.watch.disconnect() }
    }

    val s: WatchUi = ui
    val orientation = s.orientation
    val topColor = if (orientation == "white") "black" else "white"
    val bottomColor = if (orientation == "white") "white" else "black"
    val turn = ChessUtil.sideToMove(s.fen)

    fun player(color: String): WatchPlayer = if (color == "white") s.white else s.black
    fun clock(color: String): Int = if (color == "white") s.whiteClock else s.blackClock

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text("Lichess TV", color = HighChessColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Medium)
                Text("Лучшие партии в реальном времени", color = HighChessColors.Muted, fontSize = 12.sp)
            }
        }

        LazyRow(
            contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            items(TV_CHANNELS, key = { it.key }) { ch ->
                val selected = ch.key == s.channel
                Surface(
                    color = if (selected) HighChessColors.Brown else HighChessColors.Surface,
                    shape = RoundedCornerShape(20.dp),
                    modifier = Modifier.clickable { app.watch.connect(ch.key) },
                ) {
                    Text(
                        ch.label,
                        color = if (selected) HighChessColors.Text else HighChessColors.Muted,
                        fontSize = 13.sp,
                        fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                    )
                }
            }
        }

        Column(modifier = Modifier.padding(horizontal = 10.dp)) {
            Spacer(Modifier.height(10.dp))
            if (s.error != null && s.gameId.isBlank()) {
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(s.error, color = HighChessColors.Error, fontSize = 14.sp, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(12.dp))
                        PillButton("Повторить", onClick = { app.watch.connect(s.channel) }, kind = PillKind.Primary)
                    }
                }
            }

            WatchPlayerBar(
                player = player(topColor),
                clockSeconds = clock(topColor),
                active = !s.loading && turn == topColor,
            )
            Spacer(Modifier.height(6.dp))
            Box(contentAlignment = Alignment.Center) {
                ChessBoard(
                    fen = s.fen,
                    modifier = Modifier.fillMaxWidth(),
                    orientation = orientation,
                    lastMove = s.lastMove,
                    checkSquare = remember(s.fen) { ChessUtil.checkSquare(s.fen) },
                    showCoords = showCoords,
                    interactive = false,
                    palette = palette,
                    pieceSet = pieceSet,
                    texture = boardTexture,
                )
                if (s.loading) {
                    Box(
                        modifier = Modifier
                            .matchParentSize()
                            .background(Color(0x88161512)),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = HighChessColors.Primary)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            WatchPlayerBar(
                player = player(bottomColor),
                clockSeconds = clock(bottomColor),
                active = !s.loading && turn == bottomColor,
            )
            Spacer(Modifier.height(10.dp))
            if (s.error != null && s.gameId.isNotBlank()) {
                Text(
                    s.error,
                    color = HighChessColors.Error,
                    fontSize = 12.sp,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.fillMaxWidth(),
                )
                Spacer(Modifier.height(6.dp))
            }
            Text(
                "Трансляция идёт с серверов Lichess. Доска обновляется по мере ходов.",
                color = HighChessColors.Muted,
                fontSize = 12.sp,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
            Spacer(Modifier.height(16.dp))
        }
    }
}

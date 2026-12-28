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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.HighChessColors

private val TIME_PRESETS = listOf(
    1 to 0, 2 to 1, 3 to 0,
    3 to 2, 5 to 0, 5 to 3,
    10 to 0, 10 to 5, 15 to 10,
)

private fun presetLabel(t: Int, i: Int): String = "$t+$i"

@Composable
fun PlayScreen(
    app: App,
    onBack: () -> Unit,
    onOpenSettings: () -> Unit,
    onLogin: () -> Unit,
) {
    val account by app.auth.account.collectAsState()
    val busy by app.auth.busy.collectAsState()
    val seeking by app.lobby.seeking.collectAsState()
    val seekingLabel by app.lobby.seekingLabel.collectAsState()
    val seekError by app.lobby.seekError.collectAsState()
    val challengeMessage by app.lobby.challengeMessage.collectAsState()
    val rated by app.prefs.ratedDefault.collectAsState()

    var selectedIndex by remember { mutableStateOf(2) }
    var username by remember { mutableStateOf("") }
    val preset = TIME_PRESETS[selectedIndex]

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader("Играть онлайн", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            if (account == null) {
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Text(
                            "Нужен аккаунт Lichess",
                            color = HighChessColors.Text,
                            fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Войдите, чтобы искать партии и отправлять вызовы. Аккаунт создаётся на lichess.org.",
                            color = HighChessColors.Muted,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        if (busy) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(color = HighChessColors.Primary, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(10.dp))
                                Text("Вход…", color = HighChessColors.Muted, fontSize = 14.sp)
                            }
                        } else {
                            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                PillButton("Войти через Lichess", onClick = onLogin, kind = PillKind.Primary)
                                PillButton("Настройки", onClick = onOpenSettings, kind = PillKind.Surface)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(18.dp))
            }

            SectionTitle("Контроль времени")
            Spacer(Modifier.height(10.dp))
            for (row in TIME_PRESETS.chunked(3)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    for ((idx, p) in row.withIndex()) {
                        val realIndex = TIME_PRESETS.indexOf(p)
                        val selected = realIndex == selectedIndex
                        Surface(
                            color = if (selected) HighChessColors.Brown else HighChessColors.Surface,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .weight(1f)
                                .clickable(enabled = !seeking) { selectedIndex = realIndex },
                        ) {
                            Box(
                                modifier = Modifier.padding(vertical = 12.dp),
                                contentAlignment = Alignment.Center,
                            ) {
                                Text(
                                    presetLabel(p.first, p.second),
                                    color = if (selected) HighChessColors.Text else HighChessColors.Muted,
                                    fontSize = 16.sp,
                                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                )
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
            }
            Spacer(Modifier.height(4.dp))

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Column(Modifier.weight(1f)) {
                    Text("Рейтинговая партия", color = HighChessColors.Text, fontSize = 15.sp)
                    Text("Влияет на ваш рейтинг Lichess", color = HighChessColors.Muted, fontSize = 12.sp)
                }
                Switch(
                    checked = rated,
                    onCheckedChange = { app.prefs.setRatedDefault(it) },
                    enabled = !seeking,
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = HighChessColors.Text,
                        checkedTrackColor = HighChessColors.Brown,
                        uncheckedThumbColor = HighChessColors.Muted,
                        uncheckedTrackColor = HighChessColors.SurfaceHigh,
                    ),
                )
            }

            Spacer(Modifier.height(14.dp))
            seekError?.let { err ->
                Text(err, color = HighChessColors.Error, fontSize = 13.sp)
                Spacer(Modifier.height(8.dp))
            }
            if (seeking) {
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        CircularProgressIndicator(color = HighChessColors.Primary, modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
                        Spacer(Modifier.height(10.dp))
                        Text("Поиск соперника · $seekingLabel", color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            if (rated) "Рейтинговая партия" else "Без рейтинга",
                            color = HighChessColors.Muted,
                            fontSize = 13.sp,
                        )
                        Spacer(Modifier.height(12.dp))
                        PillButton(
                            text = "Отменить поиск",
                            onClick = { app.lobby.cancelSeek() },
                            kind = PillKind.Brown,
                        )
                    }
                }
            } else {
                PillButton(
                    text = "Искать игру ${presetLabel(preset.first, preset.second)}",
                    onClick = { app.lobby.startSeek(preset.first, preset.second, rated) },
                    kind = PillKind.Primary,
                    modifier = Modifier.fillMaxWidth(),
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                "Поиск идёт на сервере Lichess. Когда соперник найдётся, партия откроется автоматически.",
                color = HighChessColors.Muted,
                fontSize = 12.sp,
            )

            Spacer(Modifier.height(22.dp))
            SectionTitle("Вызвать игрока")
            Spacer(Modifier.height(10.dp))
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp)) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        label = { Text("Имя игрока на Lichess") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Партия ${presetLabel(preset.first, preset.second)} · ${if (rated) "рейтинговая" else "без рейтинга"} · цвет случайный",
                        color = HighChessColors.Muted,
                        fontSize = 12.sp,
                    )
                    Spacer(Modifier.height(10.dp))
                    PillButton(
                        text = "Отправить вызов",
                        onClick = {
                            app.lobby.createChallenge(
                                username = username,
                                timeSeconds = preset.first * 60,
                                incrementSeconds = preset.second,
                                rated = rated,
                                color = "random",
                            )
                        },
                        kind = PillKind.Brown,
                    )
                    challengeMessage?.let { msg ->
                        Spacer(Modifier.height(8.dp))
                        Text(msg, color = HighChessColors.Muted, fontSize = 13.sp)
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

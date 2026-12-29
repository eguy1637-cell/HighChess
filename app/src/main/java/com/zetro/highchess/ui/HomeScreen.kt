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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.AppInfo
import com.zetro.highchess.core.HighChessColors

@Composable
fun HomeScreen(
    app: App,
    onPlay: () -> Unit,
    onOpen: (String) -> Unit,
    onTab: (String) -> Unit,
    onLogin: () -> Unit,
    onQuickSeek: (Int, Int) -> Unit,
    onDaily: () -> Unit,
) {
    val account by app.auth.account.collectAsState()
    val busy by app.auth.busy.collectAsState()
    val seeking by app.lobby.seeking.collectAsState()
    val seekingLabel by app.lobby.seekingLabel.collectAsState()
    val pluginInfos by app.plugins.infos.collectAsState()
    val pluginMaster by app.prefs.pluginMaster.collectAsState()
    val scroll = rememberScrollState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    "HighChess",
                    color = HighChessColors.Text,
                    fontSize = 28.sp,
                    fontWeight = FontWeight.Bold,
                )
                Text(
                    "Шахматы на Lichess",
                    color = HighChessColors.Primary,
                    fontSize = 13.sp,
                )
            }
            IconButton(onClick = { onOpen("settings") }) {
                Icon(Icons.Filled.Settings, contentDescription = "Настройки", tint = HighChessColors.Muted)
            }
        }

        Spacer(Modifier.height(12.dp))

        Surface(
            color = HighChessColors.Surface,
            shape = RoundedCornerShape(20.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            if (account != null) {
                val acc = account!!
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(52.dp)
                            .background(HighChessColors.Brown, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            acc.username.take(1).uppercase(),
                            color = HighChessColors.Text,
                            fontSize = 22.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(14.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            acc.displayName,
                            color = HighChessColors.Text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                        )
                        val parts = listOf("bullet" to "Пуля", "blitz" to "Блиц", "rapid" to "Рапид", "classical" to "Классика")
                            .mapNotNull { (k, label) -> acc.ratings[k]?.let { "$label $it" } }
                        Text(
                            if (parts.isEmpty()) "Аккаунт Lichess" else parts.joinToString(" · "),
                            color = HighChessColors.Muted,
                            fontSize = 12.sp,
                            maxLines = 2,
                        )
                    }
                }
            } else {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text(
                        "Войдите в аккаунт Lichess",
                        color = HighChessColors.Text,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.SemiBold,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Рейтинговые партии, задачи, вызовы и TV — всё на серверах Lichess.",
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
                        PillButton("Войти через Lichess", onClick = onLogin, kind = PillKind.Primary)
                    }
                }
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("Быстрая игра")
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            QuickPlayCard("1+0", "Пуля", Modifier.weight(1f)) { onQuickSeek(1, 0) }
            QuickPlayCard("3+2", "Блиц", Modifier.weight(1f)) { onQuickSeek(3, 2) }
            QuickPlayCard("5+0", "Блиц", Modifier.weight(1f)) { onQuickSeek(5, 0) }
            QuickPlayCard("10+0", "Рапид", Modifier.weight(1f)) { onQuickSeek(10, 0) }
        }

        if (seeking) {
            Spacer(Modifier.height(10.dp))
            Surface(
                color = HighChessColors.SurfaceHigh,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onPlay),
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator(color = HighChessColors.Primary, modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Поиск соперника · $seekingLabel", color = HighChessColors.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Text("Нажмите, чтобы открыть экран поиска", color = HighChessColors.Muted, fontSize = 12.sp)
                    }
                }
            }
        }

        val widgets = if (pluginMaster) {
            pluginInfos.filter { it.enabled }.flatMap { info -> info.widgets.map { Triple(info.id, info.name, it) } }
        } else emptyList()
        if (widgets.isNotEmpty()) {
            Spacer(Modifier.height(20.dp))
            SectionTitle("Виджеты плагинов")
            Spacer(Modifier.height(8.dp))
            for ((pid, pname, title) in widgets) {
                PluginWidgetCard(app, pid, pname, title)
                Spacer(Modifier.height(10.dp))
            }
        }

        Spacer(Modifier.height(20.dp))
        SectionTitle("Разделы")
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureCard(
                title = "Онлайн-игра",
                subtitle = "Быстрый поиск и вызовы",
                icon = Icons.Filled.PlayArrow,
                modifier = Modifier.weight(1f),
                onClick = onPlay,
            )
            FeatureCard(
                title = "Задача дня",
                subtitle = "Ежедневная задача Lichess",
                icon = Icons.Filled.Extension,
                modifier = Modifier.weight(1f),
                onClick = onDaily,
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureCard(
                title = "Lichess TV",
                subtitle = "Смотрите лучшие партии",
                icon = Icons.Filled.Tv,
                modifier = Modifier.weight(1f),
                onClick = { onTab("watch") },
            )
            FeatureCard(
                title = "Обучение",
                subtitle = "Правила и тактика",
                icon = Icons.Filled.School,
                modifier = Modifier.weight(1f),
                onClick = { onTab("learn") },
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureCard(
                title = "Локальная игра",
                subtitle = "Два игрока офлайн",
                icon = Icons.Filled.People,
                modifier = Modifier.weight(1f),
                onClick = { onOpen("local") },
            )
            FeatureCard(
                title = "Против Stockfish",
                subtitle = "Движок и уровни силы",
                icon = Icons.Filled.Computer,
                modifier = Modifier.weight(1f),
                onClick = { onOpen("engine") },
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureCard(
                title = "История партий",
                subtitle = "PGN, избранное, поиск",
                icon = Icons.Filled.History,
                modifier = Modifier.weight(1f),
                onClick = { onOpen("history") },
            )
            FeatureCard(
                title = "Анализ партии",
                subtitle = "Оценка каждого хода",
                icon = Icons.Filled.Insights,
                modifier = Modifier.weight(1f),
                onClick = { onOpen("analysis") },
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), modifier = Modifier.fillMaxWidth()) {
            FeatureCard(
                title = "Плагины",
                subtitle = "Lua-расширения",
                icon = Icons.Filled.Widgets,
                modifier = Modifier.weight(1f),
                onClick = { onOpen("plugins") },
            )
            FeatureCard(
                title = "Настройки",
                subtitle = "Тема, доска, аккаунт",
                icon = Icons.Filled.Settings,
                modifier = Modifier.weight(1f),
                onClick = { onOpen("settings") },
            )
        }

        Spacer(Modifier.height(24.dp))
        Text(
            "${AppInfo.NAME} ${AppInfo.VERSION} · ${AppInfo.AUTHOR}",
            color = HighChessColors.Muted.copy(alpha = 0.7f),
            fontSize = 12.sp,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth(),
        )
        Spacer(Modifier.height(16.dp))
    }
}

@Composable
fun SectionTitle(text: String) {
    Text(
        text,
        color = HighChessColors.Text,
        fontSize = 17.sp,
        fontWeight = FontWeight.SemiBold,
    )
}

@Composable
private fun QuickPlayCard(time: String, label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Surface(
        color = HighChessColors.Surface,
        shape = RoundedCornerShape(16.dp),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(
            modifier = Modifier.padding(vertical = 14.dp, horizontal = 4.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Text(time, color = HighChessColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(2.dp))
            Text(label, color = HighChessColors.Primary, fontSize = 11.sp)
        }
    }
}

@Composable
private fun FeatureCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        color = HighChessColors.Surface,
        shape = RoundedCornerShape(18.dp),
        modifier = modifier.clickable(onClick = onClick),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Box(
                modifier = Modifier
                    .size(38.dp)
                    .background(HighChessColors.SurfaceHigh, RoundedCornerShape(12.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = HighChessColors.Primary, modifier = Modifier.size(21.dp))
            }
            Spacer(Modifier.height(10.dp))
            Text(title, color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium, maxLines = 1)
            Spacer(Modifier.height(2.dp))
            Text(subtitle, color = HighChessColors.Muted, fontSize = 12.sp, maxLines = 2, lineHeight = 15.sp)
        }
    }
}

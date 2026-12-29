package com.zetro.highchess.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Insights
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material.icons.filled.Widgets
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.AppInfo
import com.zetro.highchess.core.HighChessColors

@Composable
private fun MenuRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    onClick: () -> Unit,
) {
    Surface(
        color = HighChessColors.Surface,
        shape = RoundedCornerShape(14.dp),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .size(34.dp)
                    .background(HighChessColors.SurfaceHigh, RoundedCornerShape(10.dp)),
                contentAlignment = Alignment.Center,
            ) {
                Icon(icon, contentDescription = null, tint = HighChessColors.Primary, modifier = Modifier.size(19.dp))
            }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(title, color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                if (subtitle != null) {
                    Text(subtitle, color = HighChessColors.Muted, fontSize = 12.sp)
                }
            }
            Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = HighChessColors.Muted)
        }
    }
}

@Composable
fun MoreScreen(
    app: App,
    onOpen: (String) -> Unit,
    onTab: (String) -> Unit,
    onLogin: () -> Unit,
) {
    val account by app.auth.account.collectAsState()
    val infos by app.plugins.infos.collectAsState()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp),
    ) {
        Spacer(Modifier.height(10.dp))
        Text("Ещё", color = HighChessColors.Text, fontSize = 24.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(12.dp))

        Surface(
            color = HighChessColors.Surface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            val acc = account
            if (acc != null) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(
                        modifier = Modifier
                            .size(44.dp)
                            .background(HighChessColors.Brown, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            acc.username.take(1).uppercase(),
                            color = HighChessColors.Text,
                            fontSize = 18.sp,
                            fontWeight = FontWeight.Bold,
                        )
                    }
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(acc.displayName, color = HighChessColors.Text, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
                        Text("Аккаунт Lichess", color = HighChessColors.Muted, fontSize = 12.sp)
                    }
                    Text(
                        "Настройки",
                        color = HighChessColors.Primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clickable { onOpen("settings") }
                            .padding(8.dp),
                    )
                }
            } else {
                Column(modifier = Modifier.padding(14.dp)) {
                    Text("Вы не вошли в аккаунт", color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(8.dp))
                    PillButton("Войти через Lichess", onClick = onLogin, kind = PillKind.Primary)
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionTitle("Игра")
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            MenuRow(Icons.Filled.PlayArrow, "Играть онлайн", "Быстрый поиск и вызовы игроков") { onOpen("play") }
            MenuRow(Icons.Filled.People, "Локальная игра", "Два игрока на одном устройстве") { onOpen("local") }
            MenuRow(Icons.Filled.Computer, "Против Stockfish", "Настоящий движок, уровни сложности") { onOpen("engine") }
            MenuRow(Icons.Filled.History, "История партий", "Сыгранные и импортированные партии") { onOpen("history") }
            MenuRow(Icons.Filled.Insights, "Анализ партии", "Оценка ходов и разбор ошибок") { onOpen("analysis") }
            MenuRow(Icons.Filled.Extension, "Задачи", "Тактические задачи Lichess") { onTab("puzzle") }
            MenuRow(Icons.Filled.Tv, "Lichess TV", "Прямые трансляции партий") { onTab("watch") }
            MenuRow(Icons.Filled.School, "Обучение", "Правила и основы стратегии") { onTab("learn") }
        }

        Spacer(Modifier.height(18.dp))
        SectionTitle("Приложение")
        Spacer(Modifier.height(8.dp))
        Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
            MenuRow(Icons.Filled.Settings, "Настройки", "Аккаунт, тема доски, звук, координаты") { onOpen("settings") }
            MenuRow(
                Icons.Filled.Widgets,
                "Плагины",
                if (infos.isEmpty()) "Lua-расширения" else "Установлено: ${infos.size} · включено: ${infos.count { it.enabled }}",
            ) { onOpen("plugins") }
            for (info in infos) {
                for (label in info.menuItems) {
                    MenuRow(Icons.Filled.Widgets, label, "Плагин «${info.name}»") {
                        app.plugins.invokeAction(info.id, label, menu = true)
                    }
                }
            }
        }

        if (infos.any { it.enabled && it.tabs.isNotEmpty() }) {
            Spacer(Modifier.height(18.dp))
            SectionTitle("Вкладки плагинов")
            Spacer(Modifier.height(8.dp))
            Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                for (info in infos.filter { it.enabled }) {
                    for ((tabId, tabTitle) in info.tabs) {
                        MenuRow(Icons.Filled.Widgets, tabTitle, "Вкладка плагина «${info.name}»") { onOpen("plugin_tab:${info.id}:$tabId") }
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        SectionTitle("О приложении")
        Spacer(Modifier.height(8.dp))
        Surface(
            color = HighChessColors.Surface,
            shape = RoundedCornerShape(18.dp),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(16.dp)) {
                Text("${AppInfo.NAME} ${AppInfo.VERSION}", color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(6.dp))
                Text("Автор: ${AppInfo.AUTHOR}", color = HighChessColors.Muted, fontSize = 13.sp)
                Text("Лицензия: ${AppInfo.LICENSE} (GNU Affero General Public License v3.0)", color = HighChessColors.Muted, fontSize = 13.sp)
                Text("Сервер: Lichess API · lichess.org", color = HighChessColors.Muted, fontSize = 13.sp)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Нативный Android-клиент на Kotlin и Jetpack Compose с поддержкой Lua-плагинов.",
                    color = HighChessColors.Muted,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                )
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

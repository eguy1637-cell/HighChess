package com.zetro.highchess.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.HighChessColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Карточка виджета, зарегистрированного плагином через ui.addWidget. */
@Composable
fun PluginWidgetCard(app: App, pluginId: String, pluginName: String, title: String) {
    var text by remember(pluginId, title) { mutableStateOf("") }
    var loading by remember(pluginId, title) { mutableStateOf(true) }
    var tick by remember(pluginId, title) { mutableStateOf(0) }
    var error by remember(pluginId, title) { mutableStateOf(false) }

    LaunchedEffect(pluginId, title, tick) {
        loading = true
        error = false
        val res = withContext(Dispatchers.IO) {
            runCatching { app.plugins.evalText(pluginId, "widget", title) }.getOrNull()
        }
        if (res == null) {
            error = true
        } else {
            text = res
        }
        loading = false
    }

    Surface(
        color = HighChessColors.Surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(title, color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                    Text("Виджет плагина «$pluginName»", color = HighChessColors.Muted, fontSize = 11.sp)
                }
                Text(
                    "Обновить",
                    color = HighChessColors.Primary,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable { tick += 1 }
                        .padding(horizontal = 6.dp, vertical = 4.dp),
                )
            }
            Spacer(Modifier.height(8.dp))
            when {
                loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(color = HighChessColors.Primary, modifier = Modifier.width(16.dp).height(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Загрузка…", color = HighChessColors.Muted, fontSize = 13.sp)
                }
                error -> Text("Виджет недоступен: плагин выключен или превышен лимит времени.", color = HighChessColors.Error, fontSize = 13.sp)
                text.isBlank() -> Text("Виджет не вернул данных.", color = HighChessColors.Muted, fontSize = 13.sp)
                else -> Text(text, color = HighChessColors.Text, fontSize = 14.sp, lineHeight = 20.sp)
            }
        }
    }
}

/** Экран вкладки, зарегистрированной плагином через ui.addTab. */
@Composable
fun PluginTabScreen(app: App, pluginId: String, tabId: String, onBack: () -> Unit) {
    val infos by app.plugins.infos.collectAsState()
    val info = infos.firstOrNull { it.id == pluginId }
    val title = info?.tabs?.firstOrNull { it.first == tabId }?.second ?: "Вкладка плагина"
    var text by remember(pluginId, tabId) { mutableStateOf("") }
    var loading by remember(pluginId, tabId) { mutableStateOf(true) }
    var tick by remember(pluginId, tabId) { mutableStateOf(0) }
    var error by remember(pluginId, tabId) { mutableStateOf(false) }

    LaunchedEffect(pluginId, tabId, tick, info?.enabled) {
        loading = true
        error = false
        val res = withContext(Dispatchers.IO) {
            runCatching { app.plugins.evalText(pluginId, "tab", tabId) }.getOrNull()
        }
        if (res == null) {
            error = true
        } else {
            text = res
        }
        loading = false
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(HighChessColors.Background),
    ) {
        ScreenHeader(title, onBack = onBack)
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Плагин: ${info?.name ?: pluginId}${if (info != null && !info.enabled) " (выключен)" else ""}",
                    color = HighChessColors.Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f),
                )
                Text(
                    "Обновить",
                    color = HighChessColors.Primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable { tick += 1 }
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
            }
            Spacer(Modifier.height(10.dp))
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    when {
                        loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(color = HighChessColors.Primary, modifier = Modifier.width(18.dp).height(18.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(10.dp))
                            Text("Загрузка…", color = HighChessColors.Muted, fontSize = 14.sp)
                        }
                        error -> Text("Вкладка недоступна: плагин выключен или превышен лимит времени.", color = HighChessColors.Error, fontSize = 14.sp)
                        text.isBlank() -> Text("Вкладка пока ничего не выводит.", color = HighChessColors.Muted, fontSize = 14.sp)
                        else -> Text(text, color = HighChessColors.Text, fontSize = 15.sp, lineHeight = 22.sp)
                    }
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}

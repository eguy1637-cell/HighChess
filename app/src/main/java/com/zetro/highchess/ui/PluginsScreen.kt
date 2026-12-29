package com.zetro.highchess.ui

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.plugins.PluginInfo
import kotlinx.coroutines.delay

private const val PLUGIN_HELP = """Заголовки файла (в комментариях):
-- name: Моё имя
-- version: 1.0
-- author: Автор
-- description: Что делает плагин
-- minApi: 1
-- permissions: network, lichess, theme, game, lobby, sound

Хуки (plugin.on):
app.start, app.resume, app.pause, app.stop,
auth.login, auth.logout, tab.change, challenge.received,
game.start, game.state, game.move, game.end,
puzzle.start, puzzle.solved, puzzle.failed,
watch.featured, watch.move, plugin.enabled, plugin.disabled

Глобальные таблицы Lua:
plugin (id, name, version, on, action, menu, toast, log),
app (toast, openUrl, openTab, currentTab),
ui (toast, addAction, addMenuItem),
theme (set, reset, get, keys) — ключи: background, surface, primary, text, boardLight, boardDark, highlight,
storage (get, set, remove, keys, clear),
http (request, get, post),
lichess (token, api, get, post, postForm, account, playMove, resign, abort, offerDraw, challenge, acceptChallenge, declineChallenge),
chess (startFen, legalMoves, move, afterMoves, sideToMove, isCheck, isCheckmate, isStalemate),
game (current, play, resign, offerDraw, abort, isMyTurn),
puzzle.current, watch.current, lobby (seek, cancelSeek),
analysis (registerRule, unregisterRule) — свои правила классификации ходов,
localgame.current, ui.sound, ui.pieceSet, ui.boardTheme,
json (encode, decode), print.

Опасные возможности требуют разрешений в заголовке:
network — http.*, lichess — lichess.*, theme — theme.set,
game — game.play/resign/offerDraw/abort, lobby — lobby.seek/cancelSeek, sound — ui.sound.
Плагины работают в песочнице: без файлов и системы, с лимитом времени и памяти;
зависший плагин автоматически отключается."""

@Composable
private fun PluginCard(
    app: App,
    info: PluginInfo,
    index: Int,
    count: Int,
    expanded: Boolean,
    logs: List<String>,
    onToggleExpand: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = HighChessColors.Surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(info.name, color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "v${info.version}" + (if (info.author.isNotBlank() && info.author != "—") " · ${info.author}" else ""),
                        color = HighChessColors.Muted,
                        fontSize = 12.sp,
                    )
                }
                Switch(
                    checked = info.enabled,
                    onCheckedChange = { app.plugins.setEnabled(info.id, it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = HighChessColors.Text,
                        checkedTrackColor = HighChessColors.Brown,
                        uncheckedThumbColor = HighChessColors.Muted,
                        uncheckedTrackColor = HighChessColors.SurfaceHigh,
                    ),
                )
            }
            if (info.description.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(info.description, color = HighChessColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            }
            if (info.permissions.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Разрешения: ${info.permissions.joinToString(", ")}", color = HighChessColors.Primary, fontSize = 12.sp)
            }
            if (info.dependencies.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text("Зависимости: ${info.dependencies.joinToString(", ")}", color = HighChessColors.Muted, fontSize = 12.sp)
            }
            if (info.error != null) {
                Spacer(Modifier.height(6.dp))
                Text("Ошибка: ${info.error}", color = HighChessColors.Error, fontSize = 12.sp)
            }
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { app.plugins.move(info.id, -1) }, enabled = index > 0) {
                    Icon(
                        Icons.Filled.KeyboardArrowUp,
                        contentDescription = "Выше",
                        tint = if (index > 0) HighChessColors.Muted else HighChessColors.Muted.copy(alpha = 0.3f),
                    )
                }
                IconButton(onClick = { app.plugins.move(info.id, 1) }, enabled = index < count - 1) {
                    Icon(
                        Icons.Filled.KeyboardArrowDown,
                        contentDescription = "Ниже",
                        tint = if (index < count - 1) HighChessColors.Muted else HighChessColors.Muted.copy(alpha = 0.3f),
                    )
                }
                Spacer(Modifier.weight(1f))
                Text(
                    if (expanded) "Свернуть" else "Подробнее",
                    color = HighChessColors.Primary,
                    fontSize = 13.sp,
                    fontWeight = FontWeight.Medium,
                    modifier = Modifier
                        .clickable(onClick = onToggleExpand)
                        .padding(horizontal = 8.dp, vertical = 6.dp),
                )
                IconButton(onClick = { app.plugins.reload(info.id) }) {
                    Icon(Icons.Filled.Refresh, contentDescription = "Перезагрузить", tint = HighChessColors.Muted)
                }
                IconButton(onClick = onDelete) {
                    Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = HighChessColors.Error)
                }
            }

            if (expanded) {
                HorizontalDivider(color = HighChessColors.SurfaceHigh, modifier = Modifier.padding(vertical = 8.dp))
                Text("ID: ${info.id}", color = HighChessColors.Muted, fontSize = 12.sp, fontFamily = FontFamily.Monospace)
                if (info.actions.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Действия", color = HighChessColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    for (label in info.actions) {
                        Surface(
                            color = HighChessColors.Brown,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clickable { app.plugins.invokeAction(info.id, label, menu = false) },
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = HighChessColors.Text, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(6.dp))
                                Text(label, color = HighChessColors.Text, fontSize = 13.sp)
                            }
                        }
                    }
                }
                if (info.menuItems.isNotEmpty()) {
                    Spacer(Modifier.height(8.dp))
                    Text("Пункты меню «Ещё»", color = HighChessColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    for (label in info.menuItems) {
                        Surface(
                            color = HighChessColors.SurfaceHigh,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                                .clickable { app.plugins.invokeAction(info.id, label, menu = true) },
                        ) {
                            Text(
                                label,
                                color = HighChessColors.Text,
                                fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                            )
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text("Логи", color = HighChessColors.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Surface(
                    color = HighChessColors.Background,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(10.dp)) {
                        if (logs.isEmpty()) {
                            Text("Логов пока нет", color = HighChessColors.Muted, fontSize = 12.sp)
                        } else {
                            for (line in logs.takeLast(25)) {
                                Text(
                                    line,
                                    color = HighChessColors.Muted,
                                    fontSize = 11.sp,
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 15.sp,
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun PluginsScreen(app: App, onBack: () -> Unit) {
    val context = LocalContext.current
    val infos by app.plugins.infos.collectAsState()
    val pendingInstall by app.plugins.pending.collectAsState()
    val master by app.prefs.pluginMaster.collectAsState()
    var expandedId by remember { mutableStateOf<String?>(null) }
    var logs by remember { mutableStateOf<List<String>>(emptyList()) }
    var deleteId by remember { mutableStateOf<String?>(null) }
    var showHelp by remember { mutableStateOf(false) }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) app.plugins.importFromUri(uri)
    }

    LaunchedEffect(expandedId, infos) {
        val id = expandedId
        if (id == null) {
            logs = emptyList()
        } else {
            logs = app.plugins.logsFor(id)
            while (true) {
                delay(1000)
                logs = app.plugins.logsFor(id)
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader("Плагины", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {

            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Плагины включены", color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text("Общий переключатель для всех Lua-плагинов", color = HighChessColors.Muted, fontSize = 12.sp)
                        }
                        Switch(
                            checked = master,
                            onCheckedChange = { app.plugins.setMaster(it) },
                            colors = SwitchDefaults.colors(
                                checkedThumbColor = HighChessColors.Text,
                                checkedTrackColor = HighChessColors.Brown,
                                uncheckedThumbColor = HighChessColors.Muted,
                                uncheckedTrackColor = HighChessColors.SurfaceHigh,
                            ),
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Плагины пишутся на Lua и запускаются в песочнице без доступа к файлам и системе. Порядок в списке определяет порядок вызова хуков.",
                        color = HighChessColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        text = "Загрузить плагин с устройства",
                        onClick = { picker.launch(arrayOf("*/*")) },
                        kind = PillKind.Primary,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    PillButton(
                        text = "Вставить Lua-код из буфера",
                        onClick = {
                            val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val text = cm?.primaryClip?.takeIf { it.itemCount > 0 }?.getItemAt(0)?.coerceToText(context)?.toString().orEmpty()
                            when {
                                text.isBlank() -> Toast.makeText(context, "Буфер обмена пуст", Toast.LENGTH_SHORT).show()
                                text.length > 600_000 -> Toast.makeText(context, "Текст слишком большой", Toast.LENGTH_SHORT).show()
                                else -> app.plugins.prepareImport(text, "clipboard_plugin")
                            }
                        },
                        kind = PillKind.Surface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Также можно скопировать текст .lua-файла и вставить его из буфера — перед установкой появится тот же предпросмотр.",
                        color = HighChessColors.Muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }

            if (!master) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Общий переключатель выключен — плагины не загружаются и хуки не вызываются.",
                    color = HighChessColors.Primary,
                    fontSize = 13.sp,
                )
            }

            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                SectionTitle("Установленные")
                Spacer(Modifier.weight(1f))
                Text(
                    if (showHelp) "Скрыть справку" else "Справка по API",
                    color = HighChessColors.Primary,
                    fontSize = 13.sp,
                    modifier = Modifier
                        .clickable { showHelp = !showHelp }
                        .padding(6.dp),
                )
            }
            if (showHelp) {
                Spacer(Modifier.height(8.dp))
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        PLUGIN_HELP,
                        color = HighChessColors.Muted,
                        fontSize = 11.sp,
                        fontFamily = FontFamily.Monospace,
                        lineHeight = 16.sp,
                        modifier = Modifier.padding(12.dp),
                    )
                }
            }
            Spacer(Modifier.height(10.dp))

            if (infos.isEmpty()) {
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("Плагинов пока нет", color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Нажмите «Загрузить плагин с устройства» и выберите .lua файл. Плагин сразу появится в списке и включится.",
                            color = HighChessColors.Muted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            } else {
                for ((index, info) in infos.withIndex()) {
                    PluginCard(
                        app = app,
                        info = info,
                        index = index,
                        count = infos.size,
                        expanded = expandedId == info.id,
                        logs = if (expandedId == info.id) logs else emptyList(),
                        onToggleExpand = { expandedId = if (expandedId == info.id) null else info.id },
                        onDelete = { deleteId = info.id },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            Spacer(Modifier.height(20.dp))
        }
    }

    val pend = pendingInstall
    if (pend != null) {
        AlertDialog(
            onDismissRequest = { app.plugins.cancelPendingImport() },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Установить плагин?") },
            text = {
                Column {
                    Text(pend.name, color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Text("Версия ${pend.version} · автор: ${pend.author}", color = HighChessColors.Muted, fontSize = 12.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(pend.description, color = HighChessColors.Text, fontSize = 13.sp, lineHeight = 18.sp)
                    Spacer(Modifier.height(8.dp))
                    Text("Минимальная версия API: ${pend.minApi}", color = HighChessColors.Muted, fontSize = 12.sp)
                    if (pend.dependencies.isNotEmpty()) {
                        Text("Зависимости: ${pend.dependencies.joinToString(", ")}", color = HighChessColors.Muted, fontSize = 12.sp)
                    }
                    if (pend.minApi > 1) {
                        Text("Плагин несовместим с текущей версией API (доступна v1) и не будет запущен.", color = HighChessColors.Error, fontSize = 12.sp)
                    }
                    Spacer(Modifier.height(6.dp))
                    if (pend.permissions.isEmpty()) {
                        Text("Запрашиваемые разрешения: нет (безопасный режим)", color = HighChessColors.Success, fontSize = 12.sp)
                    } else {
                        Text("Запрашиваемые разрешения: ${pend.permissions.joinToString(", ")}", color = HighChessColors.Primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                        Text("Плагин сможет использовать только перечисленные возможности; опасные вызовы без разрешения отклоняются.", color = HighChessColors.Muted, fontSize = 11.sp, lineHeight = 15.sp)
                    }
                    if (pend.unknownPermissions.isNotEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text("Неизвестные разрешения будут проигнорированы: ${pend.unknownPermissions.joinToString(", ")}", color = HighChessColors.Muted, fontSize = 11.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { app.plugins.confirmPendingImport() }) {
                    Text("Установить", color = HighChessColors.Primary, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { app.plugins.cancelPendingImport() }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }

    val del = deleteId
    if (del != null) {
        val name = infos.firstOrNull { it.id == del }?.name ?: del
        AlertDialog(
            onDismissRequest = { deleteId = null },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Удалить плагин?") },
            text = { Text("Плагин «$name» и его настройки будут удалены с устройства.") },
            confirmButton = {
                TextButton(onClick = {
                    deleteId = null
                    if (expandedId == del) expandedId = null
                    app.plugins.delete(del)
                }) {
                    Text("Удалить", color = HighChessColors.Error, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteId = null }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }
}

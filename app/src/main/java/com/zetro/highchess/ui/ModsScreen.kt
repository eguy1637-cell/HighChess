package com.zetro.highchess.ui

import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.ShoppingCart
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.plugins.ModFormat
import com.zetro.highchess.plugins.PluginInfo
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.delay

private const val MOD_HELP = """Новый формат: пакет .hcmod (zip) с manifest.json, scripts/, assets/, config/, localization/.
Устаревшие одиночные .lua-скрипты тоже поддерживаются.

Манифест manifest.json:
id, name, version, author, description, type (VISUAL, AUDIO, UI, ENGINE, ANALYSIS, TRAINING, DATABASE, GAMEPLAY, INTEGRATION),
apiVersion (2), minHighChessVersion, entry (scripts/main.lua), permissions, dependencies, assets, settings, license, homepage.

API мода — пространство hc.*:
hc.mod (id, name, version, author, type), hc.apiVersion,
hc.app (name, version, toast, openUrl, openTab, currentTab, now),
hc.ui (toast, addAction, addMenuItem, addWidget, addTab, notation, sound, pieceSet, boardTheme),
hc.game (current, play, resign, offerDraw, abort, isMyTurn),
hc.chess (startFen, legalMoves, move, afterMoves, sideToMove, isCheck, isCheckmate, isStalemate, bookMoves, isBook),
hc.analysis (registerRule, unregisterRule),
hc.theme (set, reset, get, keys),
hc.assets (list, read, exists) — только файлы assets/ самого мода,
hc.storage (get, set, remove, keys, clear),
hc.network (request, get, post) — нужно разрешение network,
hc.integration (openUrl, lichess, lobby),
hc.events (on, emit) — on("game.move", fn) или on("myEvent", fn) + emit("myEvent", data),
hc.settings (get, set, all) — ключи из manifest.json / config/default.json,
hc.localization (t, lang) — файлы localization/ru.json, en.json.

Разрешения: network, lichess, game, lobby, theme, sound.
Токен Lichess модам не выдаётся. Песочница без файлов и системы, лимит времени; зависший мод отключается.
Старые имена (plugin, app, ui, game, chess, theme, storage, http, lichess, analysis) сохранены для совместимости."""

@Composable
private fun ModCard(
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
                TextButton(onClick = onToggleExpand) {
                    Text(if (expanded) "Свернуть" else "Подробнее", color = HighChessColors.Primary, fontSize = 12.sp)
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
            Text(info.description, color = HighChessColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = HighChessColors.SurfaceHigh, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        ModFormat.typeLabel(info.type),
                        color = HighChessColors.Text,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (info.source == "store") {
                    Surface(color = HighChessColors.BrownDark, shape = RoundedCornerShape(8.dp)) {
                        Text("Магазин", color = HighChessColors.Text, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                } else if (info.source == "legacy") {
                    Surface(color = HighChessColors.SurfaceHigh, shape = RoundedCornerShape(8.dp)) {
                        Text("Lua-скрипт", color = HighChessColors.Muted, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp))
                    }
                }
            }
            if (info.permissions.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Разрешения: ${info.permissions.joinToString(", ")}", color = HighChessColors.Primary, fontSize = 12.sp)
            }
            if (info.dependencies.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text("Зависимости: ${info.dependencies.joinToString(", ")}", color = HighChessColors.Muted, fontSize = 12.sp)
            }
            val err = info.error
            if (err != null) {
                Spacer(Modifier.height(4.dp))
                Text("Ошибка: $err", color = HighChessColors.Error, fontSize = 12.sp)
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text("ID: ${info.id}", color = HighChessColors.Muted, fontSize = 11.sp)
                    Text("API v${info.minApi}" + (info.license.takeIf { it.isNotBlank() }?.let { " · $it" } ?: ""), color = HighChessColors.Muted, fontSize = 11.sp)
                    if (info.checksum.isNotBlank()) {
                        Text("SHA-256: ${info.checksum.take(24)}…", color = HighChessColors.Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    if (info.actions.isNotEmpty()) Text("Действия: ${info.actions.joinToString(", ")}", color = HighChessColors.Muted, fontSize = 12.sp)
                    if (info.menuItems.isNotEmpty()) Text("Меню: ${info.menuItems.joinToString(", ")}", color = HighChessColors.Muted, fontSize = 12.sp)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (label in info.actions) {
                            PillButton(label, onClick = { app.plugins.invokeAction(info.id, label) }, kind = PillKind.Surface, compact = true, enabled = info.enabled)
                        }
                        for (label in info.menuItems) {
                            PillButton(label, onClick = { app.plugins.invokeAction(info.id, label, menu = true) }, kind = PillKind.Surface, compact = true, enabled = info.enabled)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillButton("Запустить заново", onClick = { app.plugins.reload(info.id) }, kind = PillKind.Surface, compact = true, enabled = info.enabled)
                        PillButton("Удалить", onClick = onDelete, kind = PillKind.Surface, compact = true)
                    }
                    HorizontalDivider(color = HighChessColors.SurfaceHigh)
                    Text("Журнал", color = HighChessColors.Muted, fontSize = 11.sp)
                    if (logs.isEmpty()) {
                        Text("Сообщений нет", color = HighChessColors.Muted, fontSize = 12.sp)
                    } else {
                        Text(
                            logs.takeLast(12).joinToString("\n"),
                            color = HighChessColors.Text,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            lineHeight = 15.sp,
                        )
                    }
                }
            }
            if (expanded) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (index > 0) {
                        IconButton(onClick = { app.plugins.move(info.id, -1) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.KeyboardArrowUp, contentDescription = "Выше", tint = HighChessColors.Muted)
                        }
                    }
                    if (index < count - 1) {
                        IconButton(onClick = { app.plugins.move(info.id, 1) }, modifier = Modifier.size(36.dp)) {
                            Icon(Icons.Filled.KeyboardArrowDown, contentDescription = "Ниже", tint = HighChessColors.Muted)
                        }
                    }
                    Spacer(Modifier.weight(1f))
                    IconButton(onClick = { app.plugins.reload(info.id) }, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Перезагрузить", tint = HighChessColors.Muted)
                    }
                    IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
                        Icon(Icons.Filled.Delete, contentDescription = "Удалить", tint = HighChessColors.Error)
                    }
                }
            }
        }
    }
}

@Composable
fun ModsScreen(app: App, onBack: () -> Unit, onOpenStore: () -> Unit) {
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
    val anyPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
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
        ScreenHeader("Моды", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {

            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Моды включены", color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text("Общий переключатель для всех модов", color = HighChessColors.Muted, fontSize = 12.sp)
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
                        "Моды (.hcmod) — это пакеты с manifest.json, Lua-скриптами и ресурсами. Они работают в песочнице без доступа к файлам и системе; порядок в списке определяет порядок вызова событий.",
                        color = HighChessColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        text = "Магазин модов",
                        onClick = onOpenStore,
                        kind = PillKind.Primary,
                        icon = Icons.Filled.ShoppingCart,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(8.dp))
                    PillButton(
                        text = "Загрузить мод с устройства",
                        onClick = { anyPicker.launch(arrayOf("*/*")) },
                        kind = PillKind.Surface,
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
                                else -> app.plugins.prepareImport(text, "clipboard_mod")
                            }
                        },
                        kind = PillKind.Surface,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Поддерживаются пакеты .hcmod и устаревшие одиночные .lua-файлы. Перед установкой показывается предпросмотр манифеста и разрешений.",
                        color = HighChessColors.Muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                }
            }

            if (!master) {
                Spacer(Modifier.height(12.dp))
                Text(
                    "Общий переключатель выключен — моды не загружаются и события не вызываются.",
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
                        MOD_HELP,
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
                        Text("Модов пока нет", color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Откройте «Магазин модов» или загрузите .hcmod/.lua-файл с устройства. Мод появится в списке и включится.",
                            color = HighChessColors.Muted,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                        )
                    }
                }
            } else {
                for ((index, info) in infos.withIndex()) {
                    ModCard(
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
            Spacer(Modifier.height(24.dp))
        }
    }

    val pend = pendingInstall
    if (pend != null) {
        AlertDialog(
            onDismissRequest = { app.plugins.cancelPendingImport() },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            title = { Text(if (pend.kind == "hcmod") "Установить мод?" else "Установить Lua-мод?") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text(pend.name, color = HighChessColors.Text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp)
                    Text(
                        "v${pend.version}" + (if (pend.author.isNotBlank()) " · ${pend.author}" else ""),
                        color = HighChessColors.Muted,
                        fontSize = 13.sp,
                    )
                    Spacer(Modifier.height(4.dp))
                    Text(pend.description, color = HighChessColors.Text, fontSize = 13.sp, lineHeight = 18.sp)
                    Spacer(Modifier.height(6.dp))
                    Text("Тип: ${ModFormat.typeLabel(pend.type)} · API v${pend.minApi}", color = HighChessColors.Muted, fontSize = 12.sp)
                    pend.minAppVersion?.let {
                        Text("Минимальная версия HighChess: $it", color = HighChessColors.Muted, fontSize = 12.sp)
                    }
                    if (pend.checksum.isNotBlank()) {
                        Text("SHA-256: ${pend.checksum.take(32)}…", color = HighChessColors.Muted, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
                    }
                    if (pend.dependencies.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text("Зависимости: ${pend.dependencies.joinToString(", ")}", color = HighChessColors.Muted, fontSize = 12.sp)
                    }
                    if (pend.permissions.isNotEmpty()) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Запрашиваемые разрешения: ${pend.permissions.joinToString(", ")}",
                            color = HighChessColors.Primary,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium,
                        )
                    } else {
                        Spacer(Modifier.height(10.dp))
                        Text("Разрешения не требуются.", color = HighChessColors.Muted, fontSize = 12.sp)
                    }
                    if (pend.unknownPermissions.isNotEmpty()) {
                        Text(
                            "Неизвестные разрешения будут проигнорированы: ${pend.unknownPermissions.joinToString(", ")}",
                            color = HighChessColors.Muted,
                            fontSize = 11.sp,
                        )
                    }
                    if (pend.minApi > PluginManager.API_VERSION) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Мод несовместим с текущей версией API (доступна v${PluginManager.API_VERSION}) и не будет запущен.",
                            color = HighChessColors.Error,
                            fontSize = 12.sp,
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Мод выполняется в песочнице без доступа к файлам и системе; опасные вызовы без разрешения отклоняются. Токен Lichess модам не передаётся.",
                        color = HighChessColors.Muted,
                        fontSize = 11.sp,
                        lineHeight = 15.sp,
                    )
                    if (!pend.readme.isNullOrBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text("README", color = HighChessColors.Muted, fontSize = 11.sp)
                        Text(
                            pend.readme.take(1200),
                            color = HighChessColors.Text,
                            fontSize = 11.sp,
                            lineHeight = 15.sp,
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { app.plugins.confirmPendingImport() }) {
                    Text("Установить", color = HighChessColors.Primary, fontWeight = FontWeight.SemiBold)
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
            title = { Text("Удалить мод?") },
            text = { Text("Мод «$name» и его настройки будут удалены с устройства.", color = HighChessColors.Muted) },
            confirmButton = {
                TextButton(onClick = {
                    app.plugins.delete(del)
                    deleteId = null
                    if (expandedId == del) expandedId = null
                }) {
                    Text("Удалить", color = HighChessColors.Error, fontWeight = FontWeight.SemiBold)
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

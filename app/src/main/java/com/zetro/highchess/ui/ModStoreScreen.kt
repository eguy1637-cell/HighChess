package com.zetro.highchess.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Refresh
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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.plugins.ModFormat
import com.zetro.highchess.plugins.StoreMod

@Composable
private fun StoreModCard(
    app: App,
    mod: StoreMod,
    busy: Boolean,
    anyBusy: Boolean,
    onInstall: () -> Unit,
) {
    Surface(
        color = HighChessColors.Surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(mod.name, color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                    Text(
                        "v${mod.version}" + (if (mod.author.isNotBlank()) " · ${mod.author}" else "") +
                            (if (mod.size > 0) " · ${mod.size / 1024} КБ" else ""),
                        color = HighChessColors.Muted,
                        fontSize = 12.sp,
                    )
                }
                val installedVersion = mod.installedVersion
                when {
                    busy -> CircularProgressIndicator(
                        color = HighChessColors.Primary,
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.dp,
                    )
                    mod.installed && !mod.canUpdate -> Text("Установлен", color = HighChessColors.Primary, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                    else -> PillButton(
                        text = if (mod.canUpdate) "Обновить" else "Установить",
                        onClick = onInstall,
                        kind = PillKind.Primary,
                        compact = true,
                        enabled = !anyBusy,
                        modifier = Modifier.height(40.dp),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(mod.summary.ifBlank { mod.description }, color = HighChessColors.Muted, fontSize = 13.sp, lineHeight = 18.sp)
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = HighChessColors.SurfaceHigh, shape = RoundedCornerShape(8.dp)) {
                    Text(
                        ModFormat.typeLabel(mod.type),
                        color = HighChessColors.Text,
                        fontSize = 11.sp,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    )
                }
                if (mod.installed) {
                    Surface(color = HighChessColors.BrownDark, shape = RoundedCornerShape(8.dp)) {
                        Text(
                            if (mod.canUpdate) "Есть обновление: v$installedVersion" else "В приложении",
                            color = HighChessColors.Text,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                        )
                    }
                }
            }
            if (mod.permissions.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                Text("Разрешения: ${mod.permissions.joinToString(", ")}", color = HighChessColors.Primary, fontSize = 12.sp)
            }
            if (mod.dependencies.isNotEmpty()) {
                Spacer(Modifier.height(2.dp))
                Text("Зависимости: ${mod.dependencies.joinToString(", ")}", color = HighChessColors.Muted, fontSize = 12.sp)
            }
            if (mod.license.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text("Лицензия: ${mod.license}", color = HighChessColors.Muted, fontSize = 11.sp)
            }
            if (mod.sha256.isNotBlank()) {
                Spacer(Modifier.height(2.dp))
                Text("SHA-256: ${mod.sha256.take(24)}…", color = HighChessColors.Muted, fontSize = 11.sp)
            }
        }
    }
}

@Composable
fun ModStoreScreen(app: App, onBack: () -> Unit) {
    val state by app.store.state.collectAsState()
    var type by remember { mutableStateOf("ALL") }

    LaunchedEffect(state.notice) {
        val n = state.notice ?: return@LaunchedEffect
        app.plugins.toast(n)
        app.store.clearNotice()
    }

    val types = remember(state.mods) {
        listOf("ALL") + state.mods.map { it.type }.distinct().sortedBy { ModFormat.typeLabel(it) }
    }
    val visible = remember(state.mods, type) {
        if (type == "ALL") state.mods else state.mods.filter { it.type == type }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader("Магазин модов", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("HighChess Mod Store", color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.Medium)
                            Text(
                                if (state.source == "online") "Каталог загружен из сети" else "Встроенный каталог (офлайн)",
                                color = HighChessColors.Muted,
                                fontSize = 12.sp,
                            )
                        }
                        if (state.loading) {
                            CircularProgressIndicator(color = HighChessColors.Primary, modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
                        } else {
                            IconButton(onClick = { app.store.refresh() }) {
                                Icon(Icons.Filled.Refresh, contentDescription = "Обновить каталог", tint = HighChessColors.Primary)
                            }
                        }
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Каждый пакет .hcmod скачивается с проверкой SHA-256 и устанавливается с предпросмотром манифеста. Разрешения и зависимости указаны в карточке мода.",
                        color = HighChessColors.Muted,
                        fontSize = 12.sp,
                        lineHeight = 17.sp,
                    )
                    state.error?.let { err ->
                        Spacer(Modifier.height(6.dp))
                        Text(err, color = HighChessColors.Primary, fontSize = 12.sp)
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                for (t in types) {
                    val active = t == type
                    Surface(
                        color = if (active) HighChessColors.Brown else HighChessColors.Surface,
                        shape = RoundedCornerShape(20.dp),
                        modifier = Modifier.clickable { type = t },
                    ) {
                        Text(
                            if (t == "ALL") "Все" else ModFormat.typeLabel(t),
                            color = if (active) HighChessColors.Text else HighChessColors.Muted,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp),
                        )
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            if (state.loading && state.mods.isEmpty()) {
                Text("Загрузка каталога…", color = HighChessColors.Muted, fontSize = 13.sp, modifier = Modifier.padding(8.dp))
            } else if (visible.isEmpty()) {
                Surface(
                    color = HighChessColors.Surface,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        "В этой категории пока нет модов. Обновите каталог или выберите другую категорию.",
                        color = HighChessColors.Muted,
                        fontSize = 13.sp,
                        lineHeight = 18.sp,
                        modifier = Modifier.padding(18.dp),
                    )
                }
            } else {
                for (mod in visible) {
                    StoreModCard(
                        app = app,
                        mod = mod,
                        busy = state.busyId == mod.id,
                        anyBusy = state.busyId != null,
                        onInstall = { app.store.install(mod) },
                    )
                    Spacer(Modifier.height(10.dp))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

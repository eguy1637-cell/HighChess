package com.zetro.highchess.ui

import android.widget.Toast
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.ChessUtil
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.history.GameRecord
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private val DATE_FMT = SimpleDateFormat("d MMM yyyy, HH:mm", Locale("ru"))

private fun sourceLabel(rec: GameRecord): String = when (rec.source) {
    "engine" -> "Против Stockfish"
    "local" -> "Локальная партия"
    "import" -> "Импорт PGN"
    "analysis" -> "Анализ"
    "lichess" -> "Lichess"
    else -> "Партия"
}

private fun statusLabel(rec: GameRecord): String = when (rec.status) {
    "checkmate" -> "Мат"
    "resign" -> "Сдача"
    "timeout" -> "Время"
    "stalemate" -> "Пат"
    "draw" -> "Ничья"
    "import" -> "Импорт"
    "analysis" -> "Сохранённый анализ"
    else -> "Партия"
}

@Composable
fun HistoryScreen(
    app: App,
    onBack: () -> Unit,
    onAnalyze: (GameRecord) -> Unit,
    onPlay: () -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val records by app.history.records.collectAsState()
    var onlyFavorites by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var pgnText by remember { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<GameRecord?>(null) }
    var confirmClear by remember { mutableStateOf(false) }

    val filtered = remember(records, onlyFavorites, query) {
        records.filter { rec ->
            (!onlyFavorites || rec.favorite) &&
                (query.isBlank() || rec.white.contains(query, true) || rec.black.contains(query, true) ||
                    rec.moves.any { it.contains(query, true) } || rec.pgn.contains(query, true))
        }
    }

    Column(modifier = Modifier.fillMaxSize()) {
        ScreenHeader("История партий", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                PillButton(
                    "Импорт PGN",
                    onClick = { pgnText = ""; showImport = true },
                    kind = PillKind.Primary,
                    modifier = Modifier.weight(1f),
                )
                PillButton(
                    if (onlyFavorites) "★ Избранное" else "☆ Всё",
                    onClick = { onlyFavorites = !onlyFavorites },
                    kind = if (onlyFavorites) PillKind.Brown else PillKind.Surface,
                    modifier = Modifier.weight(1f),
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Поиск по игрокам, ходам, PGN", color = HighChessColors.Muted, fontSize = 13.sp) },
                singleLine = true,
                textStyle = androidx.compose.ui.text.TextStyle(color = HighChessColors.Text, fontSize = 14.sp),
                modifier = Modifier.fillMaxWidth(),
            )
        }
        Spacer(Modifier.height(8.dp))

        if (records.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 24.dp, vertical = 40.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Text("Партий пока нет", color = HighChessColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Medium)
                Spacer(Modifier.height(6.dp))
                Text(
                    "Сыграйте локальную партию или партию против Stockfish — она появится здесь. Свои партии можно импортировать из PGN.",
                    color = HighChessColors.Muted, fontSize = 13.sp, lineHeight = 18.sp,
                )
                Spacer(Modifier.height(14.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    PillButton("Начать партию", onClick = onPlay, kind = PillKind.Primary)
                    PillButton("Импорт PGN", onClick = { pgnText = ""; showImport = true }, kind = PillKind.Surface)
                }
            }
        } else if (filtered.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().padding(30.dp), contentAlignment = Alignment.Center) {
                Text("Ничего не найдено", color = HighChessColors.Muted, fontSize = 14.sp)
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .padding(horizontal = 16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                items(filtered, key = { it.id }) { rec ->
                    HistoryRow(
                        rec = rec,
                        onFavorite = { app.history.toggleFavorite(rec.id) },
                        onAnalyze = { onAnalyze(rec) },
                        onCopy = {
                            clipboard.setText(AnnotatedString(rec.pgn))
                            Toast.makeText(context, "PGN скопирован", Toast.LENGTH_SHORT).show()
                        },
                        onDelete = { deleteTarget = rec },
                    )
                }
                item {
                    if (records.any { !it.favorite }) {
                        Text(
                            "Очистить историю (кроме избранного)",
                            color = HighChessColors.Muted,
                            fontSize = 12.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { confirmClear = true }
                                .padding(vertical = 12.dp),
                        )
                    }
                    Spacer(Modifier.height(20.dp))
                }
            }
        }
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            title = { Text("Импорт партии из PGN") },
            text = {
                Column {
                    OutlinedTextField(
                        value = pgnText,
                        onValueChange = { pgnText = it },
                        placeholder = { Text("Вставьте сюда PGN…", color = HighChessColors.Muted, fontSize = 13.sp) },
                        textStyle = androidx.compose.ui.text.TextStyle(color = HighChessColors.Text, fontSize = 13.sp),
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 110.dp, max = 200.dp),
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Поддерживаются партии с заголовками и без, комментарии и варианты пропускаются.",
                        color = HighChessColors.Muted, fontSize = 12.sp,
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val text = pgnText.trim()
                    if (text.isEmpty()) return@TextButton
                    scope.launch {
                        val rec = app.history.importPgn(text)
                        if (rec != null) {
                            showImport = false
                            Toast.makeText(context, "Партия импортирована: ${rec.moves.size} ходов", Toast.LENGTH_SHORT).show()
                        } else {
                            Toast.makeText(context, "Не удалось разобрать PGN", Toast.LENGTH_LONG).show()
                        }
                    }
                }) {
                    Text("Импортировать", color = HighChessColors.Primary, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = {
                    pgnText = clipboard.getText()?.text ?: pgnText
                }) { Text("Вставить из буфера", color = HighChessColors.Muted) }
            },
        )
    }

    val d = deleteTarget
    if (d != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Удалить партию?") },
            text = { Text("${d.white} — ${d.black}. Партия будет удалена из истории без возможности восстановления.") },
            confirmButton = {
                TextButton(onClick = {
                    app.history.remove(d.id)
                    deleteTarget = null
                }) { Text("Удалить", color = HighChessColors.Error, fontWeight = FontWeight.Medium) }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("Отмена", color = HighChessColors.Muted) }
            },
        )
    }

    if (confirmClear) {
        AlertDialog(
            onDismissRequest = { confirmClear = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Очистить историю?") },
            text = { Text("Все партии, кроме избранных, будут удалены.") },
            confirmButton = {
                TextButton(onClick = {
                    app.history.clear(keepFavorites = true)
                    confirmClear = false
                }) { Text("Очистить", color = HighChessColors.Error, fontWeight = FontWeight.Medium) }
            },
            dismissButton = {
                TextButton(onClick = { confirmClear = false }) { Text("Отмена", color = HighChessColors.Muted) }
            },
        )
    }
}

@Composable
private fun HistoryRow(
    rec: GameRecord,
    onFavorite: () -> Unit,
    onAnalyze: () -> Unit,
    onCopy: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(color = HighChessColors.Surface, shape = RoundedCornerShape(16.dp), modifier = Modifier.fillMaxWidth()) {
        Column(modifier = Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "${rec.white.ifBlank { "Белые" }} — ${rec.black.ifBlank { "Чёрные" }}",
                        color = HighChessColors.Text, fontSize = 15.sp, fontWeight = FontWeight.Medium,
                        maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${rec.result} · ${statusLabel(rec)} · ${sourceLabel(rec)}",
                            color = HighChessColors.Muted, fontSize = 12.sp,
                        )
                    }
                    Text(
                        "${DATE_FMT.format(Date(rec.dateMs))} · ${rec.moves.size} ходов" + if (rec.timeControl.isNotBlank() && rec.timeControl != "-") " · ${rec.timeControl}" else "",
                        color = HighChessColors.Muted, fontSize = 11.sp,
                    )
                }
                IconButton(onClick = onFavorite) {
                    Icon(
                        if (rec.favorite) Icons.Filled.Star else Icons.Filled.StarBorder,
                        contentDescription = "В избранное",
                        tint = if (rec.favorite) HighChessColors.Primary else HighChessColors.Muted,
                    )
                }
            }
            if (rec.moves.isNotEmpty()) {
                Spacer(Modifier.height(4.dp))
                val sans = remember(rec.id) { ChessUtil.sanList(rec.initialFen, rec.moves) }
                Text(
                    ChessUtil.moveText(sans, 10),
                    color = HighChessColors.Muted, fontSize = 12.sp,
                    maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                SmallAction("Анализировать", HighChessColors.Primary, onAnalyze)
                SmallAction("PGN", HighChessColors.Muted, onCopy)
                Spacer(Modifier.weight(1f))
                SmallAction("Удалить", HighChessColors.Error, onDelete)
            }
        }
    }
}

@Composable
private fun SmallAction(label: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Text(
        label,
        color = color,
        fontSize = 13.sp,
        fontWeight = FontWeight.Medium,
        modifier = Modifier
            .clickable(onClick = onClick)
            .padding(horizontal = 4.dp, vertical = 6.dp),
    )
}

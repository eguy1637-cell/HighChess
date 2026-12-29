package com.zetro.highchess.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.AppInfo
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.core.boardPalette

private val BOARD_THEMES = listOf(
    "brown" to "Коричневая",
    "green" to "Зелёная",
    "blue" to "Синяя",
    "gray" to "Серая",
    "walnut" to "Орех",
    "olive" to "Олива",
)

private val THEME_MODES = listOf(
    "dark" to "Тёмная",
    "light" to "Светлая",
    "system" to "Системная",
    "amoled" to "AMOLED",
)

private val FONT_KEYS = listOf("sans" to "Sans", "serif" to "Serif", "mono" to "Mono")

private val PIECE_SETS = listOf("classic" to "Классика", "outline" to "Контур", "solid" to "Плоские", "neon" to "Неон")

private val BOARD_TEXTURES = listOf("none" to "Без текстуры", "wood" to "Дерево", "fabric" to "Ткань")

@Composable
private fun ChoiceChips(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        options.chunked(2).forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                row.forEach { (key, label) ->
                    val active = key == selected
                    Surface(
                        color = if (active) HighChessColors.Brown else HighChessColors.SurfaceHigh,
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { onSelect(key) },
                    ) {
                        Text(
                            label,
                            color = if (active) HighChessColors.Text else HighChessColors.Muted,
                            fontSize = 13.sp,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(vertical = 9.dp, horizontal = 4.dp),
                        )
                    }
                }
                if (row.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun SliderRow(
    title: String,
    value: Int,
    range: IntProgression,
    valueLabel: String,
    onChange: (Int) -> Unit,
) {
    Column(modifier = Modifier.padding(vertical = 6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = HighChessColors.Text, fontSize = 15.sp, modifier = Modifier.weight(1f))
            Text(valueLabel, color = HighChessColors.Primary, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        }
        Slider(
            value = value.coerceIn(range.first, range.last).toFloat(),
            onValueChange = { onChange(it.toInt()) },
            valueRange = range.first.toFloat()..range.last.toFloat(),
            steps = 0,
            colors = SliderDefaults.colors(
                thumbColor = HighChessColors.Primary,
                activeTrackColor = HighChessColors.Brown,
                inactiveTrackColor = HighChessColors.SurfaceHigh,
            ),
        )
    }
}

@Composable
private fun SettingsCard(title: String, content: @Composable () -> Unit) {
    SectionTitle(title)
    Spacer(Modifier.height(8.dp))
    Surface(
        color = HighChessColors.Surface,
        shape = RoundedCornerShape(18.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) { content() }
    }
    Spacer(Modifier.height(20.dp))
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String? = null,
    checked: Boolean,
    onChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = HighChessColors.Text, fontSize = 15.sp)
            if (subtitle != null) {
                Text(subtitle, color = HighChessColors.Muted, fontSize = 12.sp)
            }
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = HighChessColors.Text,
                checkedTrackColor = HighChessColors.Brown,
                uncheckedThumbColor = HighChessColors.Muted,
                uncheckedTrackColor = HighChessColors.SurfaceHigh,
            ),
        )
    }
}

@Composable
private fun BoardSwatch(theme: String, label: String, selected: Boolean, onClick: () -> Unit) {
    val p = boardPalette(theme, emptyMap())
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier.clickable(onClick = onClick),
    ) {
        Box(
            modifier = Modifier
                .border(
                    width = if (selected) 2.dp else 1.dp,
                    color = if (selected) HighChessColors.Primary else HighChessColors.SurfaceHigh,
                    shape = RoundedCornerShape(10.dp),
                )
                .padding(3.dp),
        ) {
            Column {
                Row {
                    Box(Modifier.size(20.dp).background(p.light))
                    Box(Modifier.size(20.dp).background(p.dark))
                }
                Row {
                    Box(Modifier.size(20.dp).background(p.dark))
                    Box(Modifier.size(20.dp).background(p.light))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(
            label,
            color = if (selected) HighChessColors.Primary else HighChessColors.Muted,
            fontSize = 11.sp,
        )
    }
}

@Composable
fun SettingsScreen(
    app: App,
    onBack: () -> Unit,
    onLogin: () -> Unit,
) {
    val account by app.auth.account.collectAsState()
    val busy by app.auth.busy.collectAsState()
    val error by app.auth.error.collectAsState()
    val boardTheme by app.prefs.boardTheme.collectAsState()
    val showCoords by app.prefs.showCoords.collectAsState()
    val soundOn by app.prefs.soundOn.collectAsState()
    val ratedDefault by app.prefs.ratedDefault.collectAsState()
    val themeMode by app.prefs.themeMode.collectAsState()
    val fontKey by app.prefs.fontKey.collectAsState()
    val pieceSet by app.prefs.pieceSet.collectAsState()
    val boardTexture by app.prefs.boardTexture.collectAsState()
    val soundVolume by app.prefs.soundVolume.collectAsState()
    val animations by app.prefs.showAnimations.collectAsState()
    val engineSkill by app.prefs.engineSkill.collectAsState()
    val engineDepth by app.prefs.engineDepth.collectAsState()
    val engineMovetime by app.prefs.engineMovetimeMs.collectAsState()
    val engineThreads by app.prefs.engineThreads.collectAsState()
    val engineHash by app.prefs.engineHash.collectAsState()
    val analysisDepth by app.prefs.analysisDepth.collectAsState()
    val analysisMultiPv by app.prefs.analysisMultiPv.collectAsState()
    val analysisInacc by app.prefs.analysisInacc.collectAsState()
    val analysisMistake by app.prefs.analysisMistake.collectAsState()
    val analysisBlunder by app.prefs.analysisBlunder.collectAsState()
    val analysisStyle by app.prefs.analysisStyle.collectAsState()
    val customTheme by app.prefs.customTheme.collectAsState()

    var token by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    var showImport by remember { mutableStateOf(false) }
    var importText by remember { mutableStateOf("") }
    var importError by remember { mutableStateOf<String?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    var showThemeEditor by remember { mutableStateOf(false) }
    val context = LocalContext.current

    fun matches(vararg keys: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return keys.any { it.contains(q, ignoreCase = true) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader("Настройки", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                placeholder = { Text("Поиск настроек", color = HighChessColors.Muted) },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            )
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                PillButton("Экспорт", onClick = {
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                    cm?.setPrimaryClip(ClipData.newPlainText("HighChess settings", app.prefs.exportConfig()))
                    Toast.makeText(context, "Настройки скопированы в буфер обмена", Toast.LENGTH_SHORT).show()
                }, kind = PillKind.Surface, compact = true, modifier = Modifier.weight(1f))
                PillButton("Импорт", onClick = {
                    importError = null
                    importText = ""
                    showImport = true
                }, kind = PillKind.Surface, compact = true, modifier = Modifier.weight(1f))
                PillButton("Сбросить", onClick = { confirmReset = true }, kind = PillKind.Surface, compact = true, modifier = Modifier.weight(1f))
            }
            Spacer(Modifier.height(18.dp))

            if (matches("Аккаунт", "войти", "выйти", "токен", "профиль", "oauth")) {
            SectionTitle("Аккаунт")
            Spacer(Modifier.height(8.dp))
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    val acc = account
                    if (acc != null) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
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
                                val parts = listOf("bullet" to "Пуля", "blitz" to "Блиц", "rapid" to "Рапид", "classical" to "Классика")
                                    .mapNotNull { (k, label) -> acc.ratings[k]?.let { "$label $it" } }
                                Text(
                                    if (parts.isEmpty()) "Lichess" else parts.joinToString(" · "),
                                    color = HighChessColors.Muted,
                                    fontSize = 12.sp,
                                )
                            }
                        }
                        Spacer(Modifier.height(12.dp))
                        PillButton("Выйти из аккаунта", onClick = { confirmLogout = true }, kind = PillKind.Surface)
                    } else {
                        Text(
                            "Вы не вошли в аккаунт Lichess",
                            color = HighChessColors.Text,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.Medium,
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Вход выполняется через сайт lichess.org (OAuth PKCE). Приложение не хранит пароль.",
                            color = HighChessColors.Muted,
                            fontSize = 12.sp,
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
                        Spacer(Modifier.height(10.dp))
                        Text(
                            if (showToken) "Скрыть ввод токена" else "Ввести токен вручную",
                            color = HighChessColors.Primary,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable { showToken = !showToken }
                                .padding(vertical = 4.dp),
                        )
                        if (showToken) {
                            Spacer(Modifier.height(6.dp))
                            OutlinedTextField(
                                value = token,
                                onValueChange = { token = it },
                                label = { Text("Персональный токен Lichess") },
                                singleLine = true,
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                                modifier = Modifier.fillMaxWidth(),
                            )
                            Spacer(Modifier.height(8.dp))
                            PillButton(
                                "Войти по токену",
                                onClick = { app.auth.loginWithToken(token) },
                                kind = PillKind.Brown,
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                "Токен можно получить на lichess.org/account/oauth/token (права: board:play, challenge:read, challenge:write, puzzle:read).",
                                color = HighChessColors.Muted,
                                fontSize = 11.sp,
                            )
                        }
                    }
                    error?.let { err ->
                        Spacer(Modifier.height(8.dp))
                        Text(err, color = HighChessColors.Error, fontSize = 13.sp)
                    }
                }
            }

            }
            Spacer(Modifier.height(20.dp))
            if (matches("Внешний вид", "тема", "шрифт", "оформление", "amoled", "светлая", "тёмная")) {
            SettingsCard("Внешний вид") {
                Text("Тема оформления", color = HighChessColors.Text, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(THEME_MODES, themeMode) { app.prefs.setThemeMode(it) }
                Spacer(Modifier.height(10.dp))
                Text("Шрифт интерфейса", color = HighChessColors.Text, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(FONT_KEYS, fontKey) { app.prefs.setFontKey(it) }
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Своя тема", color = HighChessColors.Text, fontSize = 15.sp)
                        Text(
                            if (customTheme.isEmpty()) "Собственные цвета интерфейса и доски"
                            else "Активна: задано цветов — ${customTheme.size}",
                            color = HighChessColors.Muted,
                            fontSize = 12.sp,
                        )
                    }
                    if (customTheme.isNotEmpty()) {
                        Text(
                            "Сбросить",
                            color = HighChessColors.Error,
                            fontSize = 13.sp,
                            modifier = Modifier
                                .clickable { app.prefs.clearCustomTheme() }
                                .padding(horizontal = 8.dp, vertical = 6.dp),
                        )
                    }
                    Text(
                        "Изменить",
                        color = HighChessColors.Primary,
                        fontSize = 13.sp,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier
                            .clickable { showThemeEditor = true }
                            .padding(horizontal = 8.dp, vertical = 6.dp),
                    )
                }
            }
            }

            if (matches("Тема доски", "доска", "текстура", "клетки")) {
            SettingsCard("Тема доски") {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    for ((key, label) in BOARD_THEMES.take(3)) {
                        BoardSwatch(key, label, boardTheme == key) { app.prefs.setBoardTheme(key) }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceEvenly,
                ) {
                    for ((key, label) in BOARD_THEMES.drop(3)) {
                        BoardSwatch(key, label, boardTheme == key) { app.prefs.setBoardTheme(key) }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text("Текстура клеток", color = HighChessColors.Text, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(BOARD_TEXTURES, boardTexture) { app.prefs.setBoardTexture(it) }
            }
            }

            if (matches("Набор фигур", "фигуры", "pieces")) {
            SettingsCard("Набор фигур") {
                ChoiceChips(PIECE_SETS, pieceSet) { app.prefs.setPieceSet(it) }
            }
            }

            if (matches("Звук и анимации", "звук", "громкость", "анимации")) {
            SettingsCard("Звук и анимации") {
                ToggleRow(
                    title = "Звук ходов",
                    subtitle = "Ход, взятие, рокировка, шах, конец партии",
                    checked = soundOn,
                    onChange = { app.prefs.setSound(it) },
                )
                SliderRow(
                    title = "Громкость звуков",
                    value = soundVolume,
                    range = 0..100,
                    valueLabel = "$soundVolume%",
                    onChange = { app.prefs.setSoundVolume(it) },
                )
                ToggleRow(
                    title = "Анимации ходов",
                    subtitle = "Плавное перемещение фигур по доске",
                    checked = animations,
                    onChange = { app.prefs.setAnimations(it) },
                )
            }
            }

            if (matches("Stockfish", "движок", "глубина", "потоки", "хэш", "skill")) {
            SettingsCard("Stockfish") {
                SliderRow(
                    title = "Уровень сложности (Skill Level)",
                    value = engineSkill,
                    range = 0..20,
                    valueLabel = "$engineSkill / 20",
                    onChange = { app.prefs.setEngineSkill(it) },
                )
                SliderRow(
                    title = "Глубина поиска",
                    value = engineDepth,
                    range = 1..30,
                    valueLabel = "$engineDepth",
                    onChange = { app.prefs.setEngineDepth(it) },
                )
                SliderRow(
                    title = "Время на ход (0 — по глубине)",
                    value = engineMovetime,
                    range = 0..10000 step 100,
                    valueLabel = if (engineMovetime == 0) "авто" else "${engineMovetime / 1000.0} с",
                    onChange = { app.prefs.setEngineMovetime(it) },
                )
                SliderRow(
                    title = "Потоки (Threads)",
                    value = engineThreads,
                    range = 1..8,
                    valueLabel = "$engineThreads",
                    onChange = { app.prefs.setEngineThreads(it) },
                )
                SliderRow(
                    title = "Хэш (Hash, МБ)",
                    value = engineHash,
                    range = 16..512 step 16,
                    valueLabel = "$engineHash МБ",
                    onChange = { app.prefs.setEngineHash(it) },
                )
                Text(
                    "Движок: Stockfish 19 (GPLv3), работает локально на устройстве через UCI.",
                    color = HighChessColors.Muted,
                    fontSize = 12.sp,
                )
            }
            }

            Spacer(Modifier.height(20.dp))
            if (matches("Анализ партий", "анализ", "порог", "стиль", "multipv")) {
            SettingsCard("Анализ партий") {
                SliderRow(
                    title = "Глубина анализа",
                    value = analysisDepth,
                    range = 6..24,
                    valueLabel = "$analysisDepth",
                    onChange = { app.prefs.setAnalysisDepth(it) },
                )
                SliderRow(
                    title = "Линий оценки (MultiPV)",
                    value = analysisMultiPv,
                    range = 1..5,
                    valueLabel = "$analysisMultiPv",
                    onChange = { app.prefs.setAnalysisMultiPv(it) },
                )
                SliderRow(
                    title = "Порог неточности (сантипешки)",
                    value = analysisInacc,
                    range = 10..300 step 5,
                    valueLabel = "$analysisInacc",
                    onChange = { app.prefs.setAnalysisThresholds(it, analysisMistake, analysisBlunder) },
                )
                SliderRow(
                    title = "Порог ошибки (сантипешки)",
                    value = analysisMistake,
                    range = 20..600 step 10,
                    valueLabel = "$analysisMistake",
                    onChange = { app.prefs.setAnalysisThresholds(analysisInacc.coerceAtMost(it - 10), it, analysisBlunder) },
                )
                SliderRow(
                    title = "Порог серьёзной ошибки (сантипешки)",
                    value = analysisBlunder,
                    range = 30..1500 step 20,
                    valueLabel = "$analysisBlunder",
                    onChange = { app.prefs.setAnalysisThresholds(analysisInacc, analysisMistake.coerceAtMost(it - 10), it) },
                )
                Spacer(Modifier.height(8.dp))
                Text("Стиль классификации", color = HighChessColors.Text, fontSize = 15.sp)
                Spacer(Modifier.height(6.dp))
                ChoiceChips(
                    listOf("friendly" to "Мягкий", "balanced" to "Сбалансированный", "strict" to "Строгий"),
                    analysisStyle,
                ) { app.prefs.setAnalysisStyle(it) }
            }
            }

            Spacer(Modifier.height(20.dp))
            if (matches("Игра", "координаты", "рейтинг")) {
            SectionTitle("Игра")
            Spacer(Modifier.height(8.dp))
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp)) {
                    ToggleRow(
                        title = "Координаты на доске",
                        subtitle = "Буквы и цифры по краям доски",
                        checked = showCoords,
                        onChange = { app.prefs.setShowCoords(it) },
                    )
                    ToggleRow(
                        title = "Рейтинговые партии",
                        subtitle = "По умолчанию для поиска и вызовов",
                        checked = ratedDefault,
                        onChange = { app.prefs.setRatedDefault(it) },
                    )
                }
            }
            }

            Spacer(Modifier.height(20.dp))
            if (matches("О приложении", "версия", "лицензия", "автор")) {
            SectionTitle("О приложении")
            Spacer(Modifier.height(8.dp))
            Surface(
                color = HighChessColors.Surface,
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp)) {
                    Text("${AppInfo.NAME} ${AppInfo.VERSION}", color = HighChessColors.Text, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text("Автор: ${AppInfo.AUTHOR}", color = HighChessColors.Muted, fontSize = 13.sp)
                    Text("Лицензия: ${AppInfo.LICENSE}", color = HighChessColors.Muted, fontSize = 13.sp)
                    Text("Онлайн-сервер: Lichess API (lichess.org)", color = HighChessColors.Muted, fontSize = 13.sp)
                    Text("Шахматный движок: Stockfish 19, лицензия GPLv3", color = HighChessColors.Muted, fontSize = 13.sp)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Исходный код распространяется под GNU Affero General Public License v3.0.",
                        color = HighChessColors.Muted,
                        fontSize = 12.sp,
                    )
                }
            }
            }
            if (query.isNotBlank() && !matches("Аккаунт", "Внешний вид", "Тема доски", "Набор фигур", "Звук и анимации", "Stockfish", "Анализ партий", "Игра", "О приложении", "тема", "шрифт", "доска", "фигуры", "звук", "движок", "анализ", "игра")) {
                Text("Ничего не найдено", color = HighChessColors.Muted, fontSize = 14.sp, modifier = Modifier.padding(vertical = 12.dp))
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showThemeEditor) {
        val fields = listOf(
            "background" to "Фон",
            "surface" to "Поверхности",
            "primary" to "Акцент",
            "text" to "Текст",
            "boardLight" to "Светлые клетки",
            "boardDark" to "Тёмные клетки",
        )
        var vals by remember(customTheme) { mutableStateOf(fields.associate { it.first to (customTheme[it.first] ?: "") }) }
        var err by remember { mutableStateOf<String?>(null) }
        AlertDialog(
            onDismissRequest = { showThemeEditor = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Своя тема") },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    Text("Укажите цвета в формате #RRGGBB или #AARRGGBB. Пустое поле — цвет по умолчанию.", fontSize = 12.sp)
                    Spacer(Modifier.height(8.dp))
                    for ((key, label) in fields) {
                        OutlinedTextField(
                            value = vals[key] ?: "",
                            onValueChange = { vals = vals + (key to it); err = null },
                            label = { Text(label) },
                            placeholder = { Text("#RRGGBB") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        )
                    }
                    if (err != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(err ?: "", color = HighChessColors.Error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val regex = Regex("^#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$")
                    val clean = linkedMapOf<String, String>()
                    for ((k, v) in vals) {
                        val t = v.trim()
                        if (t.isEmpty()) continue
                        if (!regex.matches(t)) {
                            err = "Некорректный цвет: $t (нужно #RRGGBB)"
                            return@TextButton
                        }
                        clean[k] = if (t.startsWith("#")) t else "#$t"
                    }
                    app.prefs.setCustomTheme(clean)
                    showThemeEditor = false
                    Toast.makeText(context, "Тема применена", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Применить", color = HighChessColors.Primary, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { showThemeEditor = false }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }

    if (showImport) {
        AlertDialog(
            onDismissRequest = { showImport = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Импорт настроек") },
            text = {
                Column {
                    Text("Вставьте JSON, скопированный при экспорте.", fontSize = 13.sp)
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = importText,
                        onValueChange = { importText = it; importError = null },
                        placeholder = { Text("{\"version\": 1, ...}") },
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 5,
                    )
                    if (importError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(importError ?: "", color = HighChessColors.Error, fontSize = 12.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (app.prefs.importConfig(importText)) {
                        showImport = false
                        Toast.makeText(context, "Настройки применены", Toast.LENGTH_SHORT).show()
                    } else {
                        importError = "Некорректный JSON — настройки не изменены"
                    }
                }) {
                    Text("Применить", color = HighChessColors.Primary, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { showImport = false }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }

    if (confirmReset) {
        AlertDialog(
            onDismissRequest = { confirmReset = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Сбросить настройки?") },
            text = { Text("Все настройки вернутся к значениям по умолчанию. Аккаунт, партии, плагины и прогресс обучения сохранятся.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmReset = false
                    app.prefs.resetAllSettings()
                    query = ""
                    Toast.makeText(context, "Настройки сброшены", Toast.LENGTH_SHORT).show()
                }) {
                    Text("Сбросить", color = HighChessColors.Error, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmReset = false }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }

    if (confirmLogout) {
        AlertDialog(
            onDismissRequest = { confirmLogout = false },
            containerColor = HighChessColors.Surface,
            titleContentColor = HighChessColors.Text,
            textContentColor = HighChessColors.Muted,
            title = { Text("Выйти из аккаунта?") },
            text = { Text("Токен доступа будет удалён с устройства. Партия, если она идёт, останется на сервере Lichess.") },
            confirmButton = {
                TextButton(onClick = {
                    confirmLogout = false
                    app.auth.logout()
                }) {
                    Text("Выйти", color = HighChessColors.Error, fontWeight = FontWeight.Medium)
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmLogout = false }) {
                    Text("Отмена", color = HighChessColors.Muted)
                }
            },
        )
    }
}

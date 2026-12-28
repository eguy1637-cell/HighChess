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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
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
)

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

    var token by remember { mutableStateOf("") }
    var showToken by remember { mutableStateOf(false) }
    var confirmLogout by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState()),
    ) {
        ScreenHeader("Настройки", onBack = onBack)
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {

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

            Spacer(Modifier.height(20.dp))
            SectionTitle("Тема доски")
            Spacer(Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceEvenly,
            ) {
                for ((key, label) in BOARD_THEMES) {
                    BoardSwatch(key, label, boardTheme == key) { app.prefs.setBoardTheme(key) }
                }
            }

            Spacer(Modifier.height(20.dp))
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
                        title = "Звук ходов",
                        subtitle = "Короткий щелчок при ходе",
                        checked = soundOn,
                        onChange = { app.prefs.setSound(it) },
                    )
                    ToggleRow(
                        title = "Рейтинговые партии",
                        subtitle = "По умолчанию для поиска и вызовов",
                        checked = ratedDefault,
                        onChange = { app.prefs.setRatedDefault(it) },
                    )
                }
            }

            Spacer(Modifier.height(20.dp))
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
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Исходный код распространяется под GNU Affero General Public License v3.0.",
                        color = HighChessColors.Muted,
                        fontSize = 12.sp,
                    )
                }
            }
            Spacer(Modifier.height(24.dp))
        }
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

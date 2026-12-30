package com.zetro.highchess.ui

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.browser.customtabs.CustomTabsIntent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Extension
import androidx.compose.material.icons.filled.GridOn
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.School
import androidx.compose.material.icons.filled.Tv
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.zetro.highchess.App
import com.zetro.highchess.core.HighChessColors
import com.zetro.highchess.data.ChallengeInfo

private val TABS = listOf(
    NavItem("home", "Главная", Icons.Filled.Home),
    NavItem("puzzle", "Задачи", Icons.Filled.Extension),
    NavItem("learn", "Обучение", Icons.Filled.School),
    NavItem("watch", "Просмотр", Icons.Filled.Tv),
    NavItem("more", "Ещё", Icons.Filled.MoreHoriz),
)

fun startOAuth(context: Context, app: App) {
    val url = app.auth.beginOAuth()
    try {
        val intent = CustomTabsIntent.Builder().setShowTitle(true).build()
        intent.launchUrl(context, Uri.parse(url))
    } catch (e: Exception) {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
        } catch (e2: Exception) {
            app.auth.error.value = "Не удалось открыть браузер для входа"
        }
    }
}

@Composable
fun AppRoot(app: App) {
    val context = LocalContext.current
    var tab by rememberSaveable { mutableStateOf("home") }
    var overlay by rememberSaveable { mutableStateOf<String?>(null) }

    val game by app.game.game.collectAsState()
    val challenge by app.lobby.incomingChallenge.collectAsState()
    val notice by app.game.notice.collectAsState()
    val navRequest by app.navRequest.collectAsState()
    val authError by app.auth.error.collectAsState()
    val seekError by app.lobby.seekError.collectAsState()

    LaunchedEffect(tab) {
        app.currentTab.value = tab
        app.plugins.dispatch("tab.change", mapOf("tab" to tab))
        if (tab == "watch") app.watch.connect(app.watch.ui.value.channel)
    }

    LaunchedEffect(notice) {
        notice?.let {
            Toast.makeText(context, it, Toast.LENGTH_SHORT).show()
            app.game.notice.value = null
        }
    }

    LaunchedEffect(authError) {
        authError?.let { Toast.makeText(context, it, Toast.LENGTH_LONG).show() }
    }

    LaunchedEffect(navRequest) {
        val req = navRequest ?: return@LaunchedEffect
        app.navRequest.value = null
        when (req) {
            "home", "puzzle", "learn", "watch", "more" -> {
                tab = req
                overlay = null
            }
            "play" -> overlay = "play"
            "settings", "login" -> overlay = "settings"
            "plugins", "mods" -> overlay = "mods"
            "store" -> overlay = "store"
            "local", "engine", "history", "analysis" -> overlay = req
            else -> {}
        }
    }

    val g = game
    BackHandler(enabled = overlay != null || (g != null && !g.isMinimized)) {
        when {
            overlay != null -> overlay = null
            g != null && !g.isMinimized -> {
                if (g.finished) app.game.closeFinished() else app.game.minimize()
            }
        }
    }

    fun quickSeek(minutes: Int, increment: Int) {
        val lobby = app.lobby
        if (lobby.seeking.value) {
            lobby.cancelSeek()
        } else {
            lobby.startSeek(minutes, increment, app.prefs.ratedDefault.value)
        }
        overlay = "play"
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(HighChessColors.Background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding(),
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
            ) {
                when (tab) {
                    "home" -> HomeScreen(
                        app = app,
                        onPlay = { overlay = "play" },
                        onOpen = { overlay = it },
                        onTab = { tab = it },
                        onLogin = { startOAuth(context, app) },
                        onQuickSeek = { m, i -> quickSeek(m, i) },
                        onDaily = {
                            app.puzzle.loadNext(true)
                            tab = "puzzle"
                        },
                    )
                    "puzzle" -> PuzzleScreen(app)
                    "learn" -> LearnScreen(app)
                    "watch" -> WatchScreen(app)
                    else -> MoreScreen(
                        app = app,
                        onOpen = { overlay = it },
                        onTab = { tab = it },
                        onLogin = { startOAuth(context, app) },
                    )
                }
            }
            if (g != null && g.isMinimized) {
                MiniGameBar(g) { app.game.open() }
            }
            BottomBar(items = TABS, current = tab) { selected ->
                tab = selected
            }
        }

        val ov = overlay
        if (ov != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(HighChessColors.Background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                when (ov) {
                    "play" -> PlayScreen(
                        app = app,
                        onBack = { overlay = null },
                        onOpenSettings = { overlay = "settings" },
                        onLogin = { startOAuth(context, app) },
                    )
                    "settings" -> SettingsScreen(
                        app = app,
                        onBack = { overlay = null },
                        onLogin = { startOAuth(context, app) },
                    )
                    "mods" -> ModsScreen(
                        app = app,
                        onBack = { overlay = null },
                        onOpenStore = { overlay = "store" },
                    )
                    "store" -> ModStoreScreen(
                        app = app,
                        onBack = { overlay = "mods" },
                    )
                    "local" -> LocalGameScreen(
                        app = app,
                        engineMode = false,
                        onBack = { overlay = null },
                    )
                    "engine" -> LocalGameScreen(
                        app = app,
                        engineMode = true,
                        onBack = { overlay = null },
                    )
                    "history" -> HistoryScreen(
                        app = app,
                        onBack = { overlay = null },
                        onAnalyze = { rec ->
                            app.analysis.openRecord(rec)
                            overlay = "analysis"
                        },
                        onPlay = { overlay = "local" },
                    )
                    "analysis" -> AnalysisScreen(
                        app = app,
                        onBack = {
                            app.analysis.cancel()
                            overlay = null
                        },
                        onPickHistory = { overlay = "history" },
                    )
                    else -> if (ov.startsWith("plugin_tab:")) {
                        val rest = ov.removePrefix("plugin_tab:")
                        val i = rest.indexOf(':')
                        if (i > 0) {
                            PluginTabScreen(
                                app = app,
                                pluginId = rest.substring(0, i),
                                tabId = rest.substring(i + 1),
                                onBack = { overlay = null },
                            )
                        }
                    }
                }
            }
        }

        val activeGame = game
        if (activeGame != null && !activeGame.isMinimized) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(HighChessColors.Background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
                    .imePadding(),
            ) {
                GameScreen(
                    app = app,
                    g = activeGame,
                    onNewGame = {
                        app.game.closeFinished()
                        overlay = "play"
                    },
                )
            }
        }

        val ch = challenge
        if (ch != null) {
            ChallengeDialog(
                challenge = ch,
                onAccept = { app.lobby.acceptChallenge(ch.id) },
                onDecline = { app.lobby.declineChallenge(ch.id) },
            )
        }
    }
}

@Composable
private fun MiniGameBar(g: com.zetro.highchess.game.GameUi, onOpen: () -> Unit) {
    Surface(
        color = HighChessColors.SurfaceHigh,
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 10.dp, vertical = 4.dp)
            .clickable(onClick = onOpen),
        shape = RoundedCornerShape(14.dp),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Filled.GridOn, contentDescription = null, tint = HighChessColors.Primary, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                val title = if (g.finished) {
                    "Партия завершена · ${g.status}"
                } else {
                    "${g.white.displayName} — ${g.black.displayName}"
                }
                Text(
                    title,
                    color = HighChessColors.Text,
                    fontSize = 14.sp,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                )
                val sub = when {
                    g.finished -> "Нажмите, чтобы открыть"
                    g.myTurn -> "Ваш ход"
                    else -> "Ход соперника"
                }
                Text(sub, color = if (g.myTurn) HighChessColors.Primary else HighChessColors.Muted, fontSize = 12.sp)
            }
            Text(
                "Вернуться",
                color = HighChessColors.Primary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
            )
        }
    }
}

@Composable
private fun ChallengeDialog(
    challenge: ChallengeInfo,
    onAccept: () -> Unit,
    onDecline: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = {},
        containerColor = HighChessColors.Surface,
        titleContentColor = HighChessColors.Text,
        textContentColor = HighChessColors.Muted,
        title = { Text("Вызов на партию") },
        text = {
            Column {
                Text(
                    challenge.challenger + (challenge.challengerRating?.let { " ($it)" } ?: ""),
                    color = HighChessColors.Text,
                    fontWeight = FontWeight.Medium,
                    fontSize = 16.sp,
                )
                Spacer(Modifier.size(4.dp))
                Text(
                    "${challenge.speed.ifBlank { "партия" }} · ${challenge.timeLabel} · ${if (challenge.rated) "рейтинговая" else "без рейтинга"}",
                    fontSize = 14.sp,
                    color = HighChessColors.Muted,
                )
            }
        },
        confirmButton = {
            TextButton(onClick = onAccept) {
                Text("Принять", color = HighChessColors.Primary, fontWeight = FontWeight.Medium)
            }
        },
        dismissButton = {
            TextButton(onClick = onDecline) {
                Text("Отклонить", color = HighChessColors.Muted)
            }
        },
    )
}

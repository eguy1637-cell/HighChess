package com.zetro.highchess

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.widget.Toast
import com.zetro.highchess.analysis.AnalysisController
import com.zetro.highchess.core.Prefs
import com.zetro.highchess.core.SoundPlayer
import com.zetro.highchess.engine.StockfishEngine
import com.zetro.highchess.game.GameController
import com.zetro.highchess.game.LobbyController
import com.zetro.highchess.game.LocalGameController
import com.zetro.highchess.history.HistoryStore
import com.zetro.highchess.net.AuthStore
import com.zetro.highchess.net.LichessApi
import com.zetro.highchess.plugins.ModStoreController
import com.zetro.highchess.plugins.PluginManager
import com.zetro.highchess.puzzle.PuzzleController
import com.zetro.highchess.watch.WatchController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch

class App : Application() {
    lateinit var prefs: Prefs
    lateinit var api: LichessApi
    lateinit var scope: CoroutineScope
    lateinit var plugins: PluginManager
    lateinit var store: ModStoreController
    lateinit var auth: AuthStore
    lateinit var game: GameController
    lateinit var lobby: LobbyController
    lateinit var puzzle: PuzzleController
    lateinit var watch: WatchController
    lateinit var engine: StockfishEngine
    lateinit var localGame: LocalGameController
    lateinit var history: HistoryStore
    lateinit var analysis: AnalysisController
    lateinit var sounds: SoundPlayer

    val navRequest = MutableStateFlow<String?>(null)
    val currentTab = MutableStateFlow("home")

    override fun onCreate() {
        super.onCreate()
        prefs = Prefs(this)
        api = LichessApi(prefs)
        scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
        plugins = PluginManager(this, prefs, api, scope)
        store = ModStoreController(this, prefs, api, plugins, scope)
        auth = AuthStore(prefs, api, scope, plugins)
        game = GameController(api, auth, prefs, plugins, scope)
        lobby = LobbyController(api, auth, plugins, scope) { id -> game.onServerGameStart(id, true) }
        puzzle = PuzzleController(api, prefs, plugins, scope)
        watch = WatchController(api, plugins, scope)
        engine = StockfishEngine(this)
        history = HistoryStore(this)
        localGame = LocalGameController(engine, prefs, plugins, history, scope)
        analysis = AnalysisController(engine, prefs, history, plugins, scope)
        sounds = SoundPlayer(this)
        scope.launch {
            auth.sessionExpired.collect { expired ->
                if (expired) lobby.disconnectEvents()
            }
        }
        game.restoreActive()

        plugins.gameSnapshot = { game.currentSnapshot() }
        plugins.localGameSnapshot = { localGame.currentSnapshot() }
        plugins.puzzleSnapshot = { puzzle.currentSnapshot() }
        plugins.watchSnapshot = { watch.currentSnapshot() }
        plugins.gamePlay = { uci -> game.playUci(uci) }
        plugins.gameResign = { game.resign() }
        plugins.gameOfferDraw = { game.offerDraw() }
        plugins.gameAbort = { game.abort() }
        plugins.seekAction = { t, i, r -> lobby.startSeek(t, i, r) }
        plugins.cancelSeekAction = { lobby.cancelSeek() }
        plugins.openTabAction = { tab -> navRequest.value = tab }
        plugins.currentTabProvider = { currentTab.value }
        plugins.onToast = { msg ->
            Handler(Looper.getMainLooper()).post { Toast.makeText(this, msg, Toast.LENGTH_SHORT).show() }
        }
        plugins.onOpenUrl = { url ->
            Handler(Looper.getMainLooper()).post {
                try {
                    startActivity(
                        Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                    )
                } catch (e: Exception) {
                    // ignore invalid url
                }
            }
        }
        plugins.soundPlayer = { sfx ->
            sounds.play(sfx, prefs.soundVolume.value / 100f)
        }
        plugins.pieceSetProvider = { prefs.pieceSet.value }
        plugins.boardThemeProvider = { prefs.boardTheme.value }
        auth.onChanged = { lobby.onAuthChanged() }
        lobby.onAuthChanged()
        plugins.start()
    }

    override fun onTerminate() {
        super.onTerminate()
        runCatching { plugins.dispatch("app.stop", emptyMap<String, Any?>()) }
        runCatching { sounds.release() }
    }
}

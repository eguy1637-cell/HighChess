package com.zetro.highchess.game

import com.zetro.highchess.data.ChallengeInfo
import com.zetro.highchess.net.AuthStore
import com.zetro.highchess.net.LichessApi
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.Call
import org.json.JSONObject
import java.net.URLEncoder
import java.util.UUID

class LobbyController(
    private val api: LichessApi,
    private val auth: AuthStore,
    private val plugins: PluginManager,
    private val scope: CoroutineScope,
    private val onGameStart: (String) -> Unit,
) {
    val seeking = MutableStateFlow(false)
    val seekingLabel = MutableStateFlow("")
    val seekError = MutableStateFlow<String?>(null)
    val incomingChallenge = MutableStateFlow<ChallengeInfo?>(null)
    val challengeMessage = MutableStateFlow<String?>(null)

    private var seekCall: Call? = null
    private var eventCall: Call? = null
    private var currentSri: String? = null
    private var eventWanted = false
    private var eventGen = 0
    private var eventAttempt = 0
    val connected = MutableStateFlow(false)

    fun onAuthChanged() {
        if (auth.isLoggedIn && !auth.sessionExpired.value) {
            connectEvents()
        } else {
            disconnectEvents()
            cancelSeek(deleteRemote = false)
            incomingChallenge.value = null
        }
    }

    fun connectEvents() {
        if (!auth.isLoggedIn) return
        eventWanted = true
        eventGen++
        eventAttempt = 0
        eventCall?.cancel()
        openEventStream(eventGen, 0)
    }

    private fun openEventStream(gen: Int, attempt: Int) {
        if (!eventWanted || gen != eventGen || !auth.isLoggedIn) return
        eventCall = api.stream(
            "GET",
            "/api/stream/event",
            onLine = { line ->
                if (gen == eventGen) {
                    connected.value = true
                    handleEvent(line)
                }
            },
            onClosed = { err ->
                if (gen != eventGen) return@stream
                connected.value = false
                if (err != null && err.startsWith("HTTP 401")) {
                    // Токен отозван или истёк — не зацикливаем переподключение.
                    auth.sessionExpired.value = true
                    return@stream
                }
                val delayMs = when {
                    err == null -> 2000L
                    else -> minOf(2000L shl minOf(attempt, 4), 30000L)
                }
                scope.launch {
                    delay(delayMs)
                    if (gen == eventGen && eventWanted) openEventStream(gen, attempt + 1)
                }
            },
        )
    }

    fun disconnectEvents() {
        eventWanted = false
        eventGen++
        connected.value = false
        eventCall?.cancel()
        eventCall = null
    }

    private fun handleEvent(line: String) {
        try {
            val root = JSONObject(line)
            when (root.optString("type")) {
                "gameStart" -> {
                    val game = root.optJSONObject("game") ?: return
                    val id = game.optString("id").takeIf { it.isNotBlank() } ?: return
                    seeking.value = false
                    seekCall?.cancel()
                    seekCall = null
                    currentSri = null
                    scope.launch { onGameStart(id) }
                }
                "challenge" -> {
                    val challenge = ChallengeInfo.parse(root.optJSONObject("challenge") ?: return)
                    if (challenge != null) {
                        incomingChallenge.value = challenge
                        plugins.dispatch(
                            "challenge.received",
                            mapOf(
                                "id" to challenge.id,
                                "challenger" to challenge.challenger,
                                "rated" to challenge.rated,
                                "speed" to challenge.speed,
                                "time" to challenge.timeLabel,
                            ),
                        )
                    }
                }
                "challengeCanceled", "challengeDeclined" -> {
                    val obj = root.optJSONObject("challenge") ?: return
                    if (incomingChallenge.value?.id == obj.optString("id")) incomingChallenge.value = null
                }
            }
        } catch (e: Exception) {
            // ignore malformed event
        }
    }

    fun startSeek(timeMinutes: Int, incrementSeconds: Int, rated: Boolean) {
        if (!auth.isLoggedIn) {
            seekError.value = "Войдите в аккаунт Lichess, чтобы искать игру"
            return
        }
        connectEvents()
        cancelSeek(deleteRemote = false)
        seekError.value = null
        val sri = UUID.randomUUID().toString().replace("-", "").take(16)
        currentSri = sri
        seeking.value = true
        seekingLabel.value = "$timeMinutes+$incrementSeconds"
        val form = mapOf(
            "rated" to rated.toString(),
            "time" to timeMinutes.toString(),
            "increment" to incrementSeconds.toString(),
            "variant" to "standard",
            "color" to "random",
        )
        seekCall = api.stream(
            "POST",
            "/api/board/seek?sri=$sri",
            form = form,
            onLine = { },
            onClosed = { err ->
                if (currentSri != sri) return@stream
                seeking.value = false
                seekCall = null
                currentSri = null
                if (err != null && err != "cancelled") {
                    seekError.value = "Не удалось создать игру: $err"
                }
            },
        )
    }

    fun cancelSeek(deleteRemote: Boolean = true) {
        val sri = currentSri
        val call = seekCall
        currentSri = null
        seekCall = null
        seeking.value = false
        seekingLabel.value = ""
        call?.cancel()
        if (deleteRemote && sri != null && auth.isLoggedIn) {
            scope.launch(Dispatchers.IO) { api.call("DELETE", "/api/board/seek?sri=$sri") }
        }
    }

    fun createChallenge(username: String, timeSeconds: Int, incrementSeconds: Int, rated: Boolean, color: String) {
        if (!auth.isLoggedIn) {
            challengeMessage.value = "Войдите в аккаунт Lichess"
            return
        }
        val user = username.trim().removePrefix("@")
        if (user.isBlank()) {
            challengeMessage.value = "Введите имя игрока"
            return
        }
        scope.launch {
            challengeMessage.value = "Отправка вызова…"
            val enc = { s: String -> URLEncoder.encode(s, "UTF-8") }
            val body = "rated=$rated&clock.limit=$timeSeconds&clock.increment=$incrementSeconds" +
                "&variant=standard&color=${enc(color)}"
            val res = withContext(Dispatchers.IO) {
                api.call(
                    "POST",
                    "/api/challenge/${enc(user)}",
                    rawBody = body,
                    contentType = "application/x-www-form-urlencoded",
                )
            }
            challengeMessage.value = if (res.ok) {
                "Вызов отправлен игроку $user"
            } else {
                "Ошибка вызова: ${res.message}"
            }
        }
    }

    fun acceptChallenge(id: String) {
        scope.launch {
            val res = withContext(Dispatchers.IO) { api.call("POST", "/api/challenge/$id/accept") }
            if (!res.ok) challengeMessage.value = "Не удалось принять вызов: ${res.message}"
            if (incomingChallenge.value?.id == id) incomingChallenge.value = null
        }
    }

    fun declineChallenge(id: String) {
        incomingChallenge.value = null
        scope.launch(Dispatchers.IO) { api.call("POST", "/api/challenge/$id/decline") }
    }

    fun clearMessages() {
        seekError.value = null
        challengeMessage.value = null
    }
}

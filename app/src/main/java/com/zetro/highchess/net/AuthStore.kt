package com.zetro.highchess.net

import android.net.Uri
import android.util.Base64
import com.zetro.highchess.core.Prefs
import com.zetro.highchess.data.Account
import com.zetro.highchess.data.parseAccount
import com.zetro.highchess.plugins.PluginManager
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Авторизация Lichess: OAuth2 Authorization Code + PKCE (S256) для публичного клиента.
 * Токен хранится в Android Keystore (SecureStore). Ручной ввод токена — запасной путь.
 */
class AuthStore(
    private val prefs: Prefs,
    private val api: LichessApi,
    private val scope: CoroutineScope,
    private val plugins: PluginManager,
) {
    val account = MutableStateFlow<Account?>(loadCachedAccount())
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    val sessionExpired = MutableStateFlow(false)
    val scopes = MutableStateFlow(prefs.tokenScopes)
    var onChanged: (() -> Unit)? = null

    private val exchanging = AtomicBoolean(false)

    init {
        if (prefs.token != null) {
            scope.launch(Dispatchers.IO) { refreshAccount() }
        }
    }

    private fun loadCachedAccount(): Account? {
        val json = prefs.accountJson ?: return null
        return try {
            parseAccount(JSONObject(json))
        } catch (e: Exception) {
            null
        }
    }

    val isLoggedIn: Boolean get() = !prefs.token.isNullOrBlank()

    val hasBoardScope: Boolean
        get() {
            val list = scopes.value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            return list.isEmpty() || list.contains("board:play")
        }

    val missingScopes: List<String>
        get() {
            val list = scopes.value.split(",").map { it.trim() }.filter { it.isNotEmpty() }
            if (list.isEmpty()) return emptyList()
            return OAuthConfig.REQUIRED_SCOPES.filterNot { list.contains(it) }
        }

    private fun randomToken(bytes: Int): String {
        val buf = ByteArray(bytes)
        SecureRandom().nextBytes(buf)
        return Base64.encodeToString(buf, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    private fun clearPkce() {
        prefs.oauthVerifier = null
        prefs.oauthState = null
    }

    fun beginOAuth(): String {
        val verifier = randomToken(64)
        val state = randomToken(24)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        prefs.oauthVerifier = verifier
        prefs.oauthState = state
        error.value = null
        sessionExpired.value = false
        return api.oauthAuthorizeUrl(state, challenge)
    }

    fun handleCallback(uri: Uri) {
        if (!OAuthConfig.REDIRECT_URI.startsWith("${uri.scheme}://${uri.host}", ignoreCase = true)) {
            error.value = "Некорректный адрес ответа авторизации"
            return
        }
        val err = uri.getQueryParameter("error")
        if (!err.isNullOrBlank()) {
            clearPkce()
            error.value = when (err) {
                "access_denied" -> "Вход отменён"
                else -> uri.getQueryParameter("error_description") ?: err
            }
            return
        }
        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val expected = prefs.oauthState
        val verifier = prefs.oauthVerifier
        if (code.isNullOrBlank() || verifier.isNullOrBlank() || state.isNullOrBlank()) {
            clearPkce()
            error.value = "Не удалось завершить вход: сервер не вернул код"
            return
        }
        if (expected == null || state != expected) {
            clearPkce()
            error.value = "Проверка входа не пройдена (state не совпадает)"
            return
        }
        if (!exchanging.compareAndSet(false, true)) {
            return
        }
        // Код одноразовый: стираем verifier/state до обмена, повторно использовать callback нельзя.
        clearPkce()
        scope.launch {
            busy.value = true
            error.value = null
            val res = withContext(Dispatchers.IO) {
                completeLogin { api.oauthToken(code, verifier) }
            }
            exchanging.set(false)
            busy.value = false
            if (res != null) {
                error.value = res
            } else {
                onLoggedIn()
            }
        }
    }

    fun loginWithToken(rawToken: String) {
        val token = rawToken.trim()
        if (token.isBlank()) {
            error.value = "Введите токен"
            return
        }
        if (!exchanging.compareAndSet(false, true)) return
        scope.launch {
            busy.value = true
            error.value = null
            val res = withContext(Dispatchers.IO) {
                completeLogin {
                    LichessApi.ApiResponse(200, JSONObject().put("access_token", token).toString())
                }
            }
            exchanging.set(false)
            busy.value = false
            if (res != null) {
                error.value = res
            } else {
                onLoggedIn()
            }
        }
    }

    /** Обмен кода/ручного токена на сессию. Возвращает текст ошибки или null при успехе. */
    private fun completeLogin(obtain: () -> LichessApi.ApiResponse): String? {
        val res = obtain()
        if (!res.ok) {
            val detail = try {
                val o = JSONObject(res.body)
                o.optString("error_description").takeIf { it.isNotBlank() }
                    ?: o.optString("error").takeIf { it.isNotBlank() }
                    ?: res.message
            } catch (e: Exception) {
                res.message
            }
            return "Lichess отклонил авторизацию: $detail"
        }
        val token = try {
            JSONObject(res.body).optString("access_token").takeIf { it.isNotBlank() }
        } catch (e: Exception) {
            null
        } ?: return "Lichess не вернул токен"
        val oldToken = prefs.token
        val oldScopes = prefs.tokenScopes
        prefs.token = token
        val granted = api.tokenScopes(token)
        if (granted == null) {
            prefs.token = oldToken
            return "Токен не прошёл проверку Lichess"
        }
        val acc = fetchAccount()
        if (acc == null) {
            prefs.token = oldToken
            prefs.tokenScopes = oldScopes
            return "Не удалось получить профиль Lichess"
        }
        prefs.tokenScopes = granted
        scopes.value = granted
        saveAccount(acc)
        sessionExpired.value = false
        return null
    }

    private fun onLoggedIn() {
        onChanged?.invoke()
        plugins.dispatch("auth.login", mapOf("username" to (account.value?.username ?: "")))
    }

    private fun refreshAccount() {
        val res = api.call("GET", "/api/account")
        when {
            res.unauthorized -> sessionExpired.value = true
            res.ok -> {
                try {
                    val acc = parseAccount(JSONObject(res.body))
                    saveAccount(acc)
                    sessionExpired.value = false
                    onChanged?.invoke()
                } catch (e: Exception) {
                    // некорректный ответ — оставляем кэш
                }
            }
            res.networkError -> {
                // нет сети — работаем с кэшированным профилем
            }
        }
    }

    fun refresh() {
        if (!isLoggedIn) return
        scope.launch(Dispatchers.IO) { refreshAccount() }
    }

    private fun fetchAccount(): Account? {
        val res = api.call("GET", "/api/account")
        if (!res.ok) return null
        return try {
            parseAccount(JSONObject(res.body))
        } catch (e: Exception) {
            null
        }
    }

    private fun saveAccount(acc: Account) {
        prefs.accountJson = JSONObject().apply {
            put("id", acc.id)
            put("username", acc.username)
            put("title", acc.title ?: JSONObject.NULL)
            put("patron", acc.patron)
            put("createdAt", acc.createdAt)
            put("seenAt", acc.seenAt)
            put("playTime", acc.playTimeMinutes * 60)
            put("count", JSONObject().put("game", acc.gamesCount))
            put("perfs", JSONObject().apply {
                acc.ratings.forEach { (k, v) -> put(k, JSONObject().put("rating", v)) }
            })
        }.toString()
        account.value = acc
    }

    fun logout() {
        val oldToken = prefs.token
        prefs.token = null
        prefs.accountJson = null
        prefs.tokenScopes = ""
        clearPkce()
        account.value = null
        scopes.value = ""
        error.value = null
        sessionExpired.value = false
        onChanged?.invoke()
        plugins.dispatch("auth.logout", emptyMap<String, Any?>())
        if (oldToken != null) {
            scope.launch(Dispatchers.IO) { runCatching { api.revokeTokenWith(oldToken) } }
        }
    }

    fun clearError() {
        error.value = null
    }
}

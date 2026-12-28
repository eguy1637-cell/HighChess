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
import org.json.JSONObject
import java.security.MessageDigest
import java.security.SecureRandom

class AuthStore(
    private val prefs: Prefs,
    private val api: LichessApi,
    private val scope: CoroutineScope,
    private val plugins: PluginManager,
) {
    val account = MutableStateFlow<Account?>(loadCachedAccount())
    val busy = MutableStateFlow(false)
    val error = MutableStateFlow<String?>(null)
    var onChanged: (() -> Unit)? = null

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

    private fun randomToken(bytes: Int): String {
        val buf = ByteArray(bytes)
        SecureRandom().nextBytes(buf)
        return Base64.encodeToString(buf, Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING)
    }

    fun beginOAuth(): String {
        val verifier = randomToken(64)
        val state = randomToken(16)
        val challenge = Base64.encodeToString(
            MessageDigest.getInstance("SHA-256").digest(verifier.toByteArray(Charsets.US_ASCII)),
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING,
        )
        prefs.oauthVerifier = verifier
        prefs.oauthState = state
        error.value = null
        return api.oauthAuthorizeUrl(verifier, state, challenge)
    }

    fun handleCallback(uri: Uri) {
        val err = uri.getQueryParameter("error")
        if (!err.isNullOrBlank()) {
            error.value = uri.getQueryParameter("error_description") ?: err
            return
        }
        val code = uri.getQueryParameter("code")
        val state = uri.getQueryParameter("state")
        val expected = prefs.oauthState
        val verifier = prefs.oauthVerifier
        if (code.isNullOrBlank() || verifier.isNullOrBlank()) {
            error.value = "Не удалось завершить вход"
            return
        }
        if (expected != null && state != expected) {
            error.value = "Проверка входа не пройдена"
            return
        }
        scope.launch {
            busy.value = true
            error.value = null
            val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val token = api.oauthToken(code, verifier) ?: return@withContext "Не удалось получить токен"
                val oldToken = prefs.token
                prefs.token = token
                val acc = fetchAccount()
                if (acc == null) {
                    prefs.token = oldToken
                    "Не удалось получить профиль"
                } else {
                    saveAccount(acc)
                    null
                }
            }
            busy.value = false
            if (result != null) {
                error.value = result
            } else {
                prefs.oauthVerifier = null
                prefs.oauthState = null
                onChanged?.invoke()
                plugins.dispatch("auth.login", mapOf("username" to (account.value?.username ?: "")))
            }
        }
    }

    fun loginWithToken(rawToken: String) {
        val token = rawToken.trim()
        if (token.isBlank()) {
            error.value = "Введите токен"
            return
        }
        scope.launch {
            busy.value = true
            error.value = null
            val result = kotlinx.coroutines.withContext(Dispatchers.IO) {
                val oldToken = prefs.token
                prefs.token = token
                val acc = fetchAccount()
                if (acc == null) {
                    prefs.token = oldToken
                    "Токен не подошёл"
                } else {
                    saveAccount(acc)
                    null
                }
            }
            busy.value = false
            if (result != null) {
                error.value = result
            } else {
                onChanged?.invoke()
                plugins.dispatch("auth.login", mapOf("username" to (account.value?.username ?: "")))
            }
        }
    }

    private fun refreshAccount() {
        val acc = fetchAccount()
        if (acc != null) {
            saveAccount(acc)
            onChanged?.invoke()
        }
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
            put("perfs", JSONObject().apply {
                acc.ratings.forEach { (k, v) -> put(k, JSONObject().put("rating", v)) }
            })
        }.toString()
        account.value = acc
    }

    fun logout() {
        prefs.token = null
        prefs.accountJson = null
        account.value = null
        error.value = null
        onChanged?.invoke()
        plugins.dispatch("auth.logout", emptyMap<String, Any?>())
    }

    fun clearError() {
        error.value = null
    }
}

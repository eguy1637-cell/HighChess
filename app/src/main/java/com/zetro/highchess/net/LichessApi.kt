package com.zetro.highchess.net

import com.zetro.highchess.core.Prefs
import okhttp3.Call
import okhttp3.Callback
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import org.json.JSONObject
import java.io.IOException
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

/** Параметры OAuth-приложения HighChess (публичный клиент с PKCE). */
object OAuthConfig {
    const val CLIENT_ID = "com.zetro.highchess"

    // Lichess принимает только redirect_uri со схемой http/https, ionic/capacitor
    // либо со схемой, содержащей точку (как org.lichess.mobile:// у официального клиента).
    const val REDIRECT_URI = "com.zetro.highchess://oauth-callback"
    const val SCOPE = "board:play challenge:read challenge:write"
    val REQUIRED_SCOPES = listOf("board:play")
}

class LichessApi(private val prefs: Prefs) {
    // Обычные запросы: конечный read-timeout, чтобы UI никогда не зависал.
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .callTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    // Потоковые запросы (event stream, game stream, TV): соединение живёт долго.
    private val streamClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(0, TimeUnit.MILLISECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val base = "https://lichess.org"

    private val pluginClient: OkHttpClient by lazy {
        OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    data class ApiResponse(val code: Int, val body: String) {
        val ok: Boolean get() = code in 200..299
        val unauthorized: Boolean get() = code == 401
        val rateLimited: Boolean get() = code == 429
        val networkError: Boolean get() = code == 0

        val message: String
            get() = when (code) {
                0 -> "нет соединения с Lichess"
                401 -> "токен недействителен или отозван"
                429 -> "слишком много запросов, попробуйте позже"
                500, 502, 503, 504 -> "сервер Lichess временно недоступен (HTTP $code)"
                else -> try {
                    JSONObject(body).optString("error").takeIf { it.isNotBlank() } ?: body.take(200)
                } catch (e: Exception) {
                    body.take(200).ifBlank { "HTTP $code" }
                }
            }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8").replace("+", "%20")

    private fun formBody(form: Map<String, String>): RequestBody =
        form.entries.joinToString("&") { enc(it.key) + "=" + enc(it.value) }
            .toRequestBody("application/x-www-form-urlencoded".toMediaType())

    private fun addAuth(builder: Request.Builder, auth: Boolean) {
        if (auth) prefs.token?.takeIf { it.isNotBlank() }?.let { builder.header("Authorization", "Bearer $it") }
    }

    fun call(
        method: String,
        path: String,
        form: Map<String, String>? = null,
        auth: Boolean = true,
        headers: Map<String, String> = emptyMap(),
        rawBody: String? = null,
        contentType: String? = null,
    ): ApiResponse {
        val url = if (path.startsWith("http://") || path.startsWith("https://")) path else base + path
        return try {
            val rb = Request.Builder().url(url).header("Accept", "application/json")
            headers.forEach { (k, v) -> rb.header(k, v) }
            addAuth(rb, auth)
            val body: RequestBody? = when {
                form != null -> formBody(form)
                rawBody != null -> rawBody.toRequestBody((contentType ?: "application/json").toMediaType())
                else -> null
            }
            val m = method.uppercase()
            if (m == "GET" || m == "HEAD") {
                rb.method(m, null)
            } else {
                rb.method(m, body ?: ByteArray(0).toRequestBody(null))
            }
            client.newCall(rb.build()).execute().use { r ->
                ApiResponse(r.code, r.body?.string() ?: "")
            }
        } catch (e: Exception) {
            ApiResponse(0, e.message ?: "network error")
        }
    }

    fun stream(
        method: String,
        path: String,
        form: Map<String, String>? = null,
        auth: Boolean = true,
        onLine: (String) -> Unit,
        onClosed: (String?) -> Unit,
    ): Call {
        val rb = Request.Builder().url(base + path).header("Accept", "application/x-ndjson")
        addAuth(rb, auth)
        val m = method.uppercase()
        if (form != null) {
            rb.method(m, formBody(form))
        } else if (m == "GET") {
            rb.get()
        } else {
            rb.method(m, ByteArray(0).toRequestBody(null))
        }
        val call = streamClient.newCall(rb.build())
        call.enqueue(object : Callback {
            override fun onFailure(call: Call, e: IOException) {
                onClosed(if (call.isCanceled()) "cancelled" else (e.message ?: "network error"))
            }

            override fun onResponse(call: Call, response: Response) {
                response.use { r ->
                    if (!r.isSuccessful) {
                        val b = try {
                            r.body?.string() ?: ""
                        } catch (e: Exception) {
                            ""
                        }
                        onClosed("HTTP ${r.code}" + if (b.isNotBlank()) ": " + b.take(200) else "")
                        return
                    }
                    try {
                        val source = r.body?.source()
                        if (source != null) {
                            while (!source.exhausted()) {
                                val line = source.readUtf8Line() ?: break
                                if (line.isNotBlank()) onLine(line)
                            }
                        }
                        onClosed(null)
                    } catch (e: Exception) {
                        onClosed(if (call.isCanceled()) "cancelled" else (e.message ?: "stream error"))
                    }
                }
            }
        })
        return call
    }

    fun oauthAuthorizeUrl(state: String, challenge: String): String =
        "$base/oauth?response_type=code" +
            "&client_id=${enc(OAuthConfig.CLIENT_ID)}" +
            "&redirect_uri=${enc(OAuthConfig.REDIRECT_URI)}" +
            "&code_challenge=${enc(challenge)}" +
            "&code_challenge_method=S256" +
            "&scope=${enc(OAuthConfig.SCOPE)}" +
            "&state=${enc(state)}"

    fun oauthToken(code: String, verifier: String): ApiResponse = call(
        "POST", "/api/token", auth = false,
        form = mapOf(
            "grant_type" to "authorization_code",
            "code" to code,
            "code_verifier" to verifier,
            "redirect_uri" to OAuthConfig.REDIRECT_URI,
            "client_id" to OAuthConfig.CLIENT_ID,
        ),
    )

    /** Проверка токена и его разрешений через POST /api/token/test. */
    fun tokenScopes(token: String): String? {
        val res = call(
            "POST", "/api/token/test", auth = false, rawBody = token,
            contentType = "text/plain", headers = mapOf("Accept" to "application/json"),
        )
        if (!res.ok) return null
        return try {
            val root = JSONObject(res.body)
            val info = root.optJSONObject(token) ?: return null
            info.optString("scopes", "")
        } catch (e: Exception) {
            null
        }
    }

    fun revokeToken() {
        call("DELETE", "/api/token")
    }

    fun revokeTokenWith(token: String) {
        try {
            val req = Request.Builder()
                .url("$base/api/token")
                .header("Authorization", "Bearer $token")
                .delete()
                .build()
            client.newCall(req).execute().close()
        } catch (e: Exception) {
            // отзыв токена не критичен для выхода из аккаунта
        }
    }

    /** Скачивает байты по произвольному http(s)-адресу с ограничением размера (для Mod Store). */
    fun download(url: String, maxBytes: Int = 8 * 1024 * 1024): ByteArray? {
        if (!url.startsWith("https://") && !url.startsWith("http://")) return null
        return try {
            val req = Request.Builder().url(url).header("Accept", "*/*").build()
            pluginClient.newCall(req).execute().use { r ->
                if (!r.isSuccessful) return null
                val body = r.body ?: return null
                if (body.contentLength() > maxBytes) return null
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(8192)
                var total = 0
                body.byteStream().use { input ->
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > maxBytes) return null
                        out.write(buf, 0, n)
                    }
                }
                out.toByteArray()
            }
        } catch (e: Exception) {
            null
        }
    }

    fun pluginRequest(
        method: String,
        url: String,
        headers: Map<String, String>,
        body: String?,
        contentType: String?,
        auth: Boolean,
    ): ApiResponse {
        val client = pluginClient
        val finalUrl = if (url.startsWith("http://") || url.startsWith("https://")) url else base + url
        return try {
            val rb = Request.Builder().url(finalUrl)
            headers.forEach { (k, v) -> if (!k.equals("Content-Type", true)) rb.header(k, v) }
            addAuth(rb, auth)
            val m = method.uppercase()
            val reqBody = when {
                body != null -> body.toRequestBody((contentType ?: "text/plain").toMediaType())
                m != "GET" && m != "HEAD" -> ByteArray(0).toRequestBody(null)
                else -> null
            }
            if (m == "GET" || m == "HEAD") rb.method(m, null) else rb.method(m, reqBody)
            client.newCall(rb.build()).execute().use { r ->
                ApiResponse(r.code, r.body?.string() ?: "")
            }
        } catch (e: Exception) {
            ApiResponse(0, e.message ?: "network error")
        }
    }
}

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

class LichessApi(private val prefs: Prefs) {
    private val client: OkHttpClient = OkHttpClient.Builder()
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
            .build()
    }

    data class ApiResponse(val code: Int, val body: String) {
        val ok: Boolean get() = code in 200..299
        val message: String
            get() = try {
                JSONObject(body).optString("error").takeIf { it.isNotBlank() } ?: body.take(200)
            } catch (e: Exception) {
                body.take(200)
            }
    }

    private fun enc(s: String): String = URLEncoder.encode(s, "UTF-8")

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
        val call = client.newCall(rb.build())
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

    fun oauthAuthorizeUrl(verifier: String, state: String, challenge: String): String {
        val redirect = enc("highchess://login-callback")
        val scope = enc("board:play challenge:read challenge:write puzzle:read")
        return "$base/oauth?response_type=code&client_id=highchess&redirect_uri=$redirect" +
            "&code_challenge=$challenge&code_challenge_method=S256&scope=$scope&state=$state"
    }

    fun oauthToken(code: String, verifier: String): String? {
        val res = call(
            "POST", "/api/token", auth = false,
            form = mapOf(
                "grant_type" to "authorization_code",
                "code" to code,
                "code_verifier" to verifier,
                "redirect_uri" to "highchess://login-callback",
                "client_id" to "highchess",
            ),
        )
        if (!res.ok) return null
        return try {
            JSONObject(res.body).optString("access_token").takeIf { it.isNotBlank() }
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

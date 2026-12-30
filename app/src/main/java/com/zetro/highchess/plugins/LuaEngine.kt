package com.zetro.highchess.plugins

import android.os.SystemClock
import com.zetro.highchess.analysis.OpeningBook
import com.zetro.highchess.core.AppInfo
import com.zetro.highchess.core.ChessUtil
import org.json.JSONArray
import org.json.JSONObject
import org.json.JSONTokener
import org.luaj.vm2.Globals
import org.luaj.vm2.LoadState
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaInteger
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import org.luaj.vm2.Varargs
import org.luaj.vm2.compiler.LuaC
import org.luaj.vm2.lib.BaseLib
import org.luaj.vm2.lib.CoroutineLib
import org.luaj.vm2.lib.DebugLib
import org.luaj.vm2.lib.PackageLib
import org.luaj.vm2.lib.StringLib
import org.luaj.vm2.lib.TableLib
import org.luaj.vm2.lib.VarArgFunction
import org.luaj.vm2.lib.jse.JseMathLib
import java.io.File
import java.net.URLEncoder
import java.util.Locale

object LuaEngine {
    private fun fn(block: (Varargs) -> Varargs): VarArgFunction = object : VarArgFunction() {
        override fun invoke(args: Varargs): Varargs = block(args)
    }

    fun toLua(value: Any?): LuaValue = when (value) {
        null -> LuaValue.NIL
        is LuaValue -> value
        is Boolean -> LuaValue.valueOf(value)
        is Int -> LuaValue.valueOf(value)
        is Long -> LuaInteger.valueOf(value)
        is Float -> LuaValue.valueOf(value.toDouble())
        is Double -> LuaValue.valueOf(value)
        is Number -> LuaValue.valueOf(value.toDouble())
        is String -> LuaValue.valueOf(value)
        is Map<*, *> -> LuaTable().also { t ->
            for ((k, v) in value) t.set(k.toString(), toLua(v))
        }
        is Iterable<*> -> LuaTable().also { t ->
            var i = 1
            for (v in value) t.set(i++, toLua(v))
        }
        is Array<*> -> LuaTable().also { t ->
            value.forEachIndexed { i, v -> t.set(i + 1, toLua(v)) }
        }
        is IntArray -> LuaTable().also { t -> value.forEachIndexed { i, v -> t.set(i + 1, toLua(v)) } }
        else -> LuaValue.valueOf(value.toString())
    }

    private fun lua(vararg pairs: Pair<String, Any?>): LuaTable {
        val t = LuaTable()
        for ((k, v) in pairs) t.set(k, toLua(v))
        return t
    }

    private fun luaList(values: List<Any?>): LuaTable {
        val t = LuaTable()
        values.forEachIndexed { i, v -> t.set(i + 1, toLua(v)) }
        return t
    }

    private fun tableToJson(v: LuaValue): Any? = when {
        v.isnil() -> JSONObject.NULL
        v.isboolean() -> v.toboolean()
        v.isnumber() -> if (v.isint()) v.toint() else v.todouble()
        v.isstring() -> v.tojstring()
        v.istable() -> {
            val t = v.checktable()
            val keys = t.keys()
            if (keys.isEmpty()) {
                JSONObject()
            } else {
                val allInts = keys.all { it.isint() && it.toint() >= 1 }
                val ints = keys.map { it.toint() }.sorted()
                if (allInts && ints == (1..ints.size).toList()) {
                    val arr = JSONArray()
                    for (i in 1..ints.size) arr.put(tableToJson(t.get(i)))
                    arr
                } else {
                    val obj = JSONObject()
                    for (k in keys) {
                        val value = tableToJson(t.get(k))
                        if (value != null && value != JSONObject.NULL) obj.put(k.tojstring(), value)
                    }
                    obj
                }
            }
        }
        else -> null
    }

    private fun jsonToLua(value: Any?): LuaValue = when (value) {
        null, JSONObject.NULL -> LuaValue.NIL
        is JSONObject -> LuaTable().also { t ->
            val keys = value.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = value.opt(k)
                if (v != null && v != JSONObject.NULL) t.set(k, jsonToLua(v))
            }
        }
        is JSONArray -> LuaTable().also { t ->
            for (i in 0 until value.length()) {
                val v = value.opt(i)
                if (v != null && v != JSONObject.NULL) t.set(i + 1, jsonToLua(v))
            }
        }
        is Boolean -> LuaValue.valueOf(value)
        is Int -> LuaValue.valueOf(value)
        is Long -> LuaInteger.valueOf(value)
        is Double -> LuaValue.valueOf(value)
        is Number -> LuaValue.valueOf(value.toDouble())
        else -> LuaValue.valueOf(value.toString())
    }

    private fun headersFromLua(v: LuaValue?): Map<String, String> {
        val out = linkedMapOf<String, String>()
        if (v != null && v.istable()) {
            val t = v.checktable()
            for (k in t.keys()) out[k.tojstring()] = t.get(k).optjstring("")
        }
        return out
    }

    private fun luaToPlain(v: LuaValue): Any? = when {
        v.isnil() -> null
        v.isboolean() -> v.toboolean()
        v.isnumber() -> if (v.isint()) v.toint() else v.todouble()
        v.isstring() -> v.tojstring()
        v.istable() -> {
            val t = v.checktable()
            val out = linkedMapOf<String, Any?>()
            for (k in t.keys()) out[k.tojstring()] = luaToPlain(t.get(k))
            out
        }
        else -> null
    }

    private fun formFromLua(v: LuaValue?): String {
        val t = v?.takeIf { it.istable() }?.checktable() ?: return ""
        val parts = mutableListOf<String>()
        for (k in t.keys()) {
            val value = t.get(k)
            if (!value.isnil()) {
                parts.add(URLEncoder.encode(k.tojstring(), "UTF-8") + "=" + URLEncoder.encode(value.optjstring(""), "UTF-8"))
            }
        }
        return parts.joinToString("&")
    }

    /**
     * Загружает стандартные библиотеки LuaJ в правильном порядке и закрывает служебные модули.
     * PackageLib обязателен: TableLib, StringLib, CoroutineLib, JseMathLib и DebugLib при загрузке
     * пишут себя в package.loaded, и без него g.load(...) падает с LuaError.
     */
    internal fun installSandboxLibraries(g: Globals) {
        g.load(BaseLib())
        g.load(PackageLib())
        g.load(TableLib())
        g.load(StringLib())
        g.load(CoroutineLib())
        g.load(JseMathLib())
        // DebugLib нужен только для внутреннего счётчика инструкций (защита от бесконечных циклов).
        // Сам модуль debug, package и файловые загрузчики скрыты от кода плагинов.
        g.load(DebugLib())
        runCatching {
            val loaded = g.get("package").get("loaded")
            if (loaded.istable()) {
                loaded.set("debug", LuaValue.NIL)
                loaded.set("luajava", LuaValue.NIL)
            }
        }
        g.set("debug", LuaValue.NIL)
        g.set("package", LuaValue.NIL)
        g.set("require", fn { throw LuaError("require() отключён в песочнице модов") })
        g.set("dofile", fn { throw LuaError("dofile() отключён в песочнице модов") })
        g.set("loadfile", fn { throw LuaError("loadfile() отключён в песочнице модов") })
        LoadState.install(g)
        LuaC.install(g)
    }

    fun create(manager: PluginManager, rt: PluginRuntime): Globals {
        val g = Globals()
        installSandboxLibraries(g)
        installGuard(rt, g)

        g.set("print", fn { args ->
            val parts = (1..args.narg()).map { args.arg(it).tojstring() }
            manager.log(rt, parts.joinToString("\t"))
            LuaValue.NIL
        })

        // json
        g.set("json", lua(
            "encode" to fn { args ->
                val wrapped = JSONObject.wrap(tableToJson(args.arg(1))) ?: JSONObject.NULL
                LuaValue.valueOf(wrapped.toString())
            },
            "decode" to fn { args ->
                try {
                    jsonToLua(JSONTokener(args.checkjstring(1)).nextValue())
                } catch (t: Throwable) {
                    LuaValue.NIL
                }
            },
        ))

        // plugin
        g.set("plugin", lua(
            "id" to rt.meta.id,
            "name" to rt.meta.name,
            "version" to rt.meta.version,
            "author" to rt.meta.author,
            "on" to fn { args ->
                val event = args.checkjstring(1)
                val f = args.arg(2)
                if (f.isfunction()) manager.registerHook(rt, event, f)
                LuaValue.TRUE
            },
            "action" to fn { args ->
                val label = args.optjstring(1, "Действие")
                val f = args.arg(2)
                if (f.isfunction()) manager.registerAction(rt, label, f)
                LuaValue.TRUE
            },
            "menu" to fn { args ->
                val label = args.optjstring(1, "Плагин")
                val f = args.arg(2)
                if (f.isfunction()) manager.registerMenuItem(rt, label, f)
                LuaValue.TRUE
            },
            "toast" to fn { args -> manager.toast(args.optjstring(1, "")); LuaValue.NIL },
            "log" to fn { args ->
                val parts = (1..args.narg()).map { args.arg(it).tojstring() }
                manager.log(rt, parts.joinToString("\t"))
                LuaValue.NIL
            },
        ))

        // app
        g.set("app", lua(
            "name" to AppInfo.NAME,
            "version" to AppInfo.VERSION,
            "toast" to fn { args -> manager.toast(args.optjstring(1, "")); LuaValue.NIL },
            "openUrl" to fn { args ->
                val url = args.optjstring(1, "")
                if (url.startsWith("https://") || url.startsWith("http://")) manager.onOpenUrl?.invoke(url)
                LuaValue.NIL
            },
            "currentTab" to fn { LuaValue.valueOf(manager.currentTabProvider()) },
            "openTab" to fn { args ->
                val tab = args.optjstring(1, "home")
                manager.openTabAction(tab)
                LuaValue.NIL
            },
            "now" to fn { LuaValue.valueOf(System.currentTimeMillis().toDouble()) },
        ))

        // ui
        val uiTbl = lua(
            "toast" to fn { args -> manager.toast(args.optjstring(1, "")); LuaValue.NIL },
            "addAction" to fn { args ->
                val label = args.optjstring(1, "Действие")
                val f = args.arg(2)
                if (f.isfunction()) manager.registerAction(rt, label, f)
                LuaValue.TRUE
            },
            "addMenuItem" to fn { args ->
                val label = args.optjstring(1, "Мод")
                val f = args.arg(2)
                if (f.isfunction()) manager.registerMenuItem(rt, label, f)
                LuaValue.TRUE
            },
            "sound" to fn { args ->
                if (manager.permissionDenied(rt, "sound", "ui.sound")) return@fn LuaValue.FALSE
                val name = args.optjstring(1, "move").lowercase()
                val sfx = when (name) {
                    "capture", "взятие" -> com.zetro.highchess.core.Sfx.Capture
                    "castle", "рокировка" -> com.zetro.highchess.core.Sfx.Castle
                    "check", "шах" -> com.zetro.highchess.core.Sfx.Check
                    "end", "конец" -> com.zetro.highchess.core.Sfx.End
                    "promote", "превращение" -> com.zetro.highchess.core.Sfx.Promote
                    else -> com.zetro.highchess.core.Sfx.Move
                }
                manager.soundPlayer(sfx)
                LuaValue.TRUE
            },
            "pieceSet" to fn { LuaValue.valueOf(manager.pieceSetProvider()) },
            "boardTheme" to fn { LuaValue.valueOf(manager.boardThemeProvider()) },
            "addWidget" to fn { args ->
                val title = args.optjstring(1, "Виджет")
                val f = args.arg(2)
                if (f.isfunction()) manager.registerWidget(rt, title, f)
                LuaValue.TRUE
            },
            "addTab" to fn { args ->
                val id = args.checkjstring(1).lowercase().replace(Regex("[^a-z0-9_]+"), "_").take(32)
                val title = args.optjstring(2, id)
                val f = args.arg(3)
                if (id.isNotBlank() && f.isfunction()) manager.registerTab(rt, id, title, f)
                LuaValue.TRUE
            },
        )
        uiTbl.set("notation", fn { args ->
            val f = args.arg(1)
            if (f.isnil()) manager.clearNotation(rt) else if (f.isfunction()) manager.registerNotation(rt, f)
            LuaValue.TRUE
        })
        g.set("ui", uiTbl)

        // theme
        g.set("theme", lua(
            "set" to fn { args ->
                if (manager.permissionDenied(rt, "theme", "theme.set")) return@fn LuaValue.FALSE
                val key = args.checkjstring(1)
                val value = args.optjstring(2, "")
                if (value.isNotBlank()) manager.setTheme(rt, key, value)
                LuaValue.TRUE
            },
            "reset" to fn { manager.resetTheme(rt); LuaValue.NIL },
            "get" to fn { args ->
                val key = args.checkjstring(1)
                val v = manager.activeTheme(key) ?: rt.theme[key]
                if (v == null) LuaValue.NIL else LuaValue.valueOf(v)
            },
            "keys" to fn { luaList(manager.themeOverrides.value.keys.toList()) },
        ))

        // storage
        g.set("storage", lua(
            "get" to fn { args ->
                val key = args.checkjstring(1)
                val def = if (args.isnil(2)) null else args.optjstring(2, "")
                val v = manager.storageGet(rt, key, def)
                if (v == null) LuaValue.NIL else LuaValue.valueOf(v)
            },
            "set" to fn { args ->
                manager.storageSet(rt, args.checkjstring(1), args.optjstring(2, ""))
                LuaValue.TRUE
            },
            "remove" to fn { args -> manager.storageRemove(rt, args.checkjstring(1)); LuaValue.NIL },
            "keys" to fn { luaList(manager.storageKeys(rt)) },
            "clear" to fn { manager.storageClear(rt); LuaValue.NIL },
        ))

        // http (без авторизации по умолчанию)
        g.set("http", lua(
            "request" to fn { args ->
                if (manager.permissionDenied(rt, "network", "http.request")) return@fn lua("ok" to false, "status" to 0, "body" to "", "error" to "permission")
                val method = args.optjstring(1, "GET").uppercase()
                val url = args.checkjstring(2)
                val headers = headersFromLua(args.arg(3))
                val body = if (args.isnil(4)) null else args.optjstring(4, "")
                val auth = !args.isnil(5) && args.arg(5).toboolean()
                if (auth && manager.permissionDenied(rt, "lichess", "http.request(auth)")) {
                    return@fn lua("ok" to false, "status" to 0, "body" to "", "error" to "permission")
                }
                val contentType = headers.entries.firstOrNull { it.key.equals("Content-Type", true) }?.value
                val res = manager.api.pluginRequest(method, url, headers, body, contentType, auth)
                lua("ok" to res.ok, "status" to res.code, "body" to res.body)
            },
            "get" to fn { args ->
                if (manager.permissionDenied(rt, "network", "http.get")) return@fn lua("ok" to false, "status" to 0, "body" to "", "error" to "permission")
                val res = manager.api.pluginRequest("GET", args.checkjstring(1), headersFromLua(args.arg(2)), null, null, false)
                lua("ok" to res.ok, "status" to res.code, "body" to res.body)
            },
            "post" to fn { args ->
                if (manager.permissionDenied(rt, "network", "http.post")) return@fn lua("ok" to false, "status" to 0, "body" to "", "error" to "permission")
                val url = args.checkjstring(1)
                val body = if (args.isnil(2)) "" else args.optjstring(2, "")
                val contentType = if (args.isnil(3)) "text/plain" else args.optjstring(3, "text/plain")
                val headers = headersFromLua(args.arg(4))
                val res = manager.api.pluginRequest("POST", url, headers, body, contentType, false)
                lua("ok" to res.ok, "status" to res.code, "body" to res.body)
            },
        ))

        // lichess authenticated API (сам токен в Lua не передаётся)
        g.set("lichess", lua(
            "api" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.api")) return@fn LuaValue.FALSE
                val method = args.optjstring(1, "GET").uppercase()
                val path = args.checkjstring(2)
                val body = if (args.isnil(3)) null else args.optjstring(3, "")
                val contentType = if (args.isnil(4)) "application/x-www-form-urlencoded" else args.optjstring(4, "application/x-www-form-urlencoded")
                val res = manager.api.call(method, path, auth = true, rawBody = body, contentType = contentType)
                lua("ok" to res.ok, "status" to res.code, "body" to res.body)
            },
            "get" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.get")) return@fn LuaValue.FALSE
                val res = manager.api.call("GET", args.checkjstring(1), headers = headersFromLua(args.arg(2)))
                lua("ok" to res.ok, "status" to res.code, "body" to res.body)
            },
            "post" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.post")) return@fn LuaValue.FALSE
                val path = args.checkjstring(1)
                val body = if (args.isnil(2)) "" else args.optjstring(2, "")
                val contentType = if (args.isnil(3)) "application/x-www-form-urlencoded" else args.optjstring(3, "application/x-www-form-urlencoded")
                val res = manager.api.call("POST", path, rawBody = body, contentType = contentType)
                lua("ok" to res.ok, "status" to res.code, "body" to res.body)
            },
            "postForm" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.postForm")) return@fn LuaValue.FALSE
                val path = args.checkjstring(1)
                val res = manager.api.call("POST", path, rawBody = formFromLua(args.arg(2)), contentType = "application/x-www-form-urlencoded")
                lua("ok" to res.ok, "status" to res.code, "body" to res.body)
            },
            "account" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.account")) return@fn LuaValue.FALSE
                val res = manager.api.call("GET", "/api/account")
                if (res.ok) {
                    try {
                        jsonToLua(JSONTokener(res.body).nextValue())
                    } catch (t: Throwable) {
                        LuaValue.NIL
                    }
                } else LuaValue.NIL
            },
            "playMove" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.playMove")) return@fn LuaValue.FALSE
                val gameId = args.checkjstring(1)
                val uci = args.checkjstring(2)
                LuaValue.valueOf(manager.api.call("POST", "/api/board/game/$gameId/move/$uci").ok)
            },
            "resign" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.resign")) return@fn LuaValue.FALSE
                LuaValue.valueOf(manager.api.call("POST", "/api/board/game/${args.checkjstring(1)}/resign").ok)
            },
            "abort" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.abort")) return@fn LuaValue.FALSE
                LuaValue.valueOf(manager.api.call("POST", "/api/board/game/${args.checkjstring(1)}/abort").ok)
            },
            "offerDraw" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.offerDraw")) return@fn LuaValue.FALSE
                LuaValue.valueOf(manager.api.call("POST", "/api/board/game/${args.checkjstring(1)}/draw/yes").ok)
            },
            "challenge" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.challenge")) return@fn LuaValue.FALSE
                val username = args.checkjstring(1)
                val time = args.optint(2, 300)
                val inc = args.optint(3, 0)
                val rated = args.arg(4).optboolean(false)
                val color = args.optjstring(5, "random")
                val form = "rated=$rated&clock.limit=$time&clock.increment=$inc&variant=standard&color=$color"
                val res = manager.api.call("POST", "/api/challenge/$username", rawBody = form, contentType = "application/x-www-form-urlencoded")
                lua("ok" to res.ok, "status" to res.code, "body" to res.body)
            },
            "acceptChallenge" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.acceptChallenge")) return@fn LuaValue.FALSE
                LuaValue.valueOf(manager.api.call("POST", "/api/challenge/${args.checkjstring(1)}/accept").ok)
            },
            "declineChallenge" to fn { args ->
                if (manager.permissionDenied(rt, "lichess", "lichess.declineChallenge")) return@fn LuaValue.FALSE
                LuaValue.valueOf(manager.api.call("POST", "/api/challenge/${args.checkjstring(1)}/decline").ok)
            },
        ))

        // chess helpers
        g.set("chess", lua(
            "startFen" to ChessUtil.START_FEN,
            "legalMoves" to fn { args ->
                val fen = args.checkjstring(1)
                luaList(ChessUtil.legalMoves(fen))
            },
            "move" to fn { args ->
                val next = ChessUtil.applyMove(args.checkjstring(1), args.checkjstring(2))
                if (next == null) LuaValue.NIL else LuaValue.valueOf(next)
            },
            "afterMoves" to fn { args ->
                LuaValue.valueOf(ChessUtil.applyMoves(args.checkjstring(1), args.optjstring(2, "")))
            },
            "sideToMove" to fn { args -> LuaValue.valueOf(ChessUtil.sideToMove(args.checkjstring(1))) },
            "isCheck" to fn { args -> LuaValue.valueOf(ChessUtil.checkSquare(args.checkjstring(1)) != null) },
            "isCheckmate" to fn { args -> LuaValue.valueOf(ChessUtil.isMated(args.checkjstring(1))) },
            "isStalemate" to fn { args -> LuaValue.valueOf(ChessUtil.isStalemate(args.checkjstring(1))) },
            "bookMoves" to fn { args ->
                val initial = args.optjstring(1, ChessUtil.START_FEN)
                val moves = args.optjstring(2, "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                luaList(OpeningBook.movesFor(moves).sorted())
            },
            "isBook" to fn { args ->
                val initial = args.optjstring(1, ChessUtil.START_FEN)
                val moves = args.optjstring(2, "").trim().split(Regex("\\s+")).filter { it.isNotEmpty() }
                val uci = args.optjstring(3, "")
                LuaValue.valueOf(OpeningBook.isBook(initial, moves, uci))
            },
        ))

        // game state / actions (онлайн-партия или локальная, если онлайн нет)
        fun currentGameSnapshot(): Map<String, Any?>? = manager.gameSnapshot() ?: manager.localGameSnapshot()
        g.set("game", lua(
            "current" to fn { currentGameSnapshot()?.let { toLua(it) } ?: LuaValue.NIL },
            "play" to fn { args ->
                if (manager.permissionDenied(rt, "game", "game.play")) return@fn LuaValue.FALSE
                manager.gamePlay(args.checkjstring(1)); LuaValue.TRUE
            },
            "resign" to fn {
                if (manager.permissionDenied(rt, "game", "game.resign")) return@fn LuaValue.FALSE
                manager.gameResign(); LuaValue.TRUE
            },
            "offerDraw" to fn {
                if (manager.permissionDenied(rt, "game", "game.offerDraw")) return@fn LuaValue.FALSE
                manager.gameOfferDraw(); LuaValue.TRUE
            },
            "abort" to fn {
                if (manager.permissionDenied(rt, "game", "game.abort")) return@fn LuaValue.FALSE
                manager.gameAbort(); LuaValue.TRUE
            },
            "isMyTurn" to fn { LuaValue.valueOf((currentGameSnapshot()?.get("myTurn") as? Boolean) == true) },
        ))
        g.set("localgame", lua(
            "current" to fn { manager.localGameSnapshot()?.let { toLua(it) } ?: LuaValue.NIL },
        ))

        g.set("puzzle", lua(
            "current" to fn { manager.puzzleSnapshot()?.let { toLua(it) } ?: LuaValue.NIL },
        ))

        g.set("watch", lua(
            "current" to fn { manager.watchSnapshot()?.let { toLua(it) } ?: LuaValue.NIL },
        ))

        g.set("lobby", lua(
            "seek" to fn { args ->
                if (manager.permissionDenied(rt, "lobby", "lobby.seek")) return@fn LuaValue.FALSE
                val time = args.optint(1, 5)
                val inc = args.optint(2, 0)
                val rated = args.arg(3).optboolean(true)
                manager.seekAction(time, inc, rated)
                LuaValue.TRUE
            },
            "cancelSeek" to fn {
                if (manager.permissionDenied(rt, "lobby", "lobby.cancelSeek")) return@fn LuaValue.FALSE
                manager.cancelSeekAction(); LuaValue.TRUE
            },
        ))

        // пользовательская классификация ходов
        g.set("analysis", lua(
            "registerRule" to fn { args ->
                val id = args.checkjstring(1)
                val label = args.optjstring(2, id)
                val base = args.optjstring(3, "best")
                val f = args.arg(4)
                if (f.isfunction()) manager.registerClassRule(rt, id, label, base, f)
                LuaValue.TRUE
            },
            "unregisterRule" to fn { args ->
                manager.unregisterClassRule(rt, args.checkjstring(1))
                LuaValue.NIL
            },
        ))

        // ---- HighChess Mod API v2: пространство hc.* ----
        // Загрузка переводов из localization/<lang>.json с откатом на en.json.
        fun loadLocale(lang: String): LuaTable? {
            val safeLang = lang.lowercase().replace(Regex("[^a-z-]"), "")
            if (safeLang.isEmpty()) return null
            val f = File(rt.dir, "localization/$safeLang.json")
            if (!f.isFile || f.length() > 512 * 1024) return null
            return try {
                val parsed = jsonToLua(JSONTokener(f.readText()).nextValue())
                if (parsed.istable()) parsed.checktable() else null
            } catch (_: Throwable) {
                null
            }
        }
        val localeLang = Locale.getDefault().language.lowercase().ifBlank { "en" }
        val enLoc = loadLocale("en")
        val curLoc = if (localeLang == "en") enLoc else (loadLocale(localeLang) ?: enLoc)

        fun lookupLocale(table: LuaTable?, key: String): String? {
            if (table == null) return null
            var cur: LuaValue = table
            for (part in key.split('.')) {
                cur = cur.get(part)
                if (cur.isnil()) return null
            }
            return when {
                cur.isstring() -> cur.tojstring()
                cur.isnumber() -> cur.tojstring()
                else -> null
            }
        }

        val locTbl = lua(
            "lang" to localeLang,
            "t" to fn { args ->
                val key = args.checkjstring(1)
                var text = lookupLocale(curLoc, key) ?: lookupLocale(enLoc, key) ?: key
                val vars = args.arg(2)
                if (vars.istable()) {
                    val tbl = vars.checktable()
                    for (k in tbl.keys()) {
                        val repl = tbl.get(k).optjstring("")
                        text = text.replace("{${k.tojstring()}}", repl)
                    }
                }
                LuaValue.valueOf(text)
            },
        )

        val assetsTbl = lua(
            "list" to fn { luaList(manager.assetList(rt)) },
            "read" to fn { args ->
                val text = manager.assetText(rt, args.optjstring(1, ""))
                if (text == null) LuaValue.NIL else LuaValue.valueOf(text)
            },
            "exists" to fn { args ->
                LuaValue.valueOf(manager.assetText(rt, args.optjstring(1, "")) != null)
            },
        )

        val settingsTbl = lua(
            "get" to fn { args ->
                val key = args.checkjstring(1)
                val v = manager.settingGet(rt, key)
                when (v) {
                    null -> if (!args.isnil(2)) args.arg(2) else LuaValue.NIL
                    is Boolean -> LuaValue.valueOf(v)
                    is Number -> LuaValue.valueOf(v.toDouble())
                    is String -> LuaValue.valueOf(v)
                    is JSONObject -> jsonToLua(v)
                    is JSONArray -> jsonToLua(v)
                    else -> LuaValue.valueOf(v.toString())
                }
            },
            "set" to fn { args ->
                val key = args.checkjstring(1)
                val value = luaToPlain(args.arg(2))
                if (value is Map<*, *>) {
                    manager.log(rt, "Настройка '$key': допустимы только строки, числа и логические значения")
                    LuaValue.FALSE
                } else {
                    manager.settingSet(rt, key, value)
                    LuaValue.TRUE
                }
            },
            "all" to fn {
                val out = LuaTable()
                for (key in rt.settingsDefaults.keys) {
                    val v = manager.settingGet(rt, key)
                    val lv = when (v) {
                        null -> LuaValue.NIL
                        is Boolean -> LuaValue.valueOf(v)
                        is Number -> LuaValue.valueOf(v.toDouble())
                        is String -> LuaValue.valueOf(v)
                        is JSONObject -> jsonToLua(v)
                        is JSONArray -> jsonToLua(v)
                        else -> LuaValue.valueOf(v.toString())
                    }
                    out.set(key, lv)
                }
                out
            },
        )

        fun eventKey(name: String): String = if (name.contains('.')) name else "mod.$name"
        val eventsTbl = lua(
            "on" to fn { args ->
                val name = eventKey(args.checkjstring(1))
                val f = args.arg(2)
                if (f.isfunction()) manager.registerHook(rt, name, f)
                LuaValue.TRUE
            },
            "emit" to fn { args ->
                val name = args.checkjstring(1).lowercase().replace(Regex("[^a-z0-9_.-]+"), "_").take(48)
                val data: Any? = if (args.isnil(2)) emptyMap<String, Any?>() else luaToPlain(args.arg(2))
                manager.dispatch("mod.$name", data)
                LuaValue.TRUE
            },
        )

        val integrationTbl = LuaTable().apply {
            set("openUrl", g.get("app").get("openUrl"))
            set("lichess", g.get("lichess"))
            set("lobby", g.get("lobby"))
        }

        val hc = LuaTable().apply {
            set("apiVersion", LuaValue.valueOf(PluginManager.API_VERSION))
            set("mod", lua(
                "id" to rt.meta.id,
                "name" to rt.meta.name,
                "version" to rt.meta.version,
                "author" to rt.meta.author,
                "type" to rt.meta.type,
            ))
            set("app", g.get("app"))
            set("ui", g.get("ui"))
            set("game", g.get("game"))
            set("chess", g.get("chess"))
            set("analysis", g.get("analysis"))
            set("theme", g.get("theme"))
            set("assets", assetsTbl)
            set("storage", g.get("storage"))
            set("network", g.get("http"))
            set("integration", integrationTbl)
            set("events", eventsTbl)
            set("settings", settingsTbl)
            set("localization", locTbl)
        }
        g.set("hc", hc)

        return g
    }

    /** Устанавливает хук-счётчик инструкций для защиты от бесконечных циклов. */
    private fun installGuard(rt: PluginRuntime, g: Globals) {
        try {
            val state = g.running.state
            state.hookfunc = fn {
                val timeout = rt.guardTimeout
                if (timeout > 0L) {
                    rt.guardChecks += 1
                    if (rt.guardChecks > PluginManager.MAX_HOOK_CHECKS ||
                        SystemClock.elapsedRealtime() - rt.guardStart > timeout
                    ) {
                        throw LuaError(PluginManager.TIMEOUT_PREFIX + "превышен лимит времени выполнения")
                    }
                }
                LuaValue.NIL
            }
            state.hookcount = 500
        } catch (t: Throwable) {
            // без хука плагин всё равно изолирован от приложения
        }
    }
}

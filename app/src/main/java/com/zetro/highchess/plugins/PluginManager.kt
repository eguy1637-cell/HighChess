package com.zetro.highchess.plugins

import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import com.zetro.highchess.core.AppInfo
import com.zetro.highchess.core.Prefs
import com.zetro.highchess.net.LichessApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import org.json.JSONArray
import org.json.JSONObject
import org.luaj.vm2.Globals
import org.luaj.vm2.LuaError
import org.luaj.vm2.LuaTable
import org.luaj.vm2.LuaValue
import com.zetro.highchess.analysis.CustomClassRule
import com.zetro.highchess.analysis.MoveClass
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class PluginMeta(
    var id: String,
    var name: String,
    var version: String,
    var author: String,
    var description: String,
    var enabled: Boolean,
    var order: Int,
    var permissions: MutableSet<String> = mutableSetOf(),
    var minApi: Int = 1,
    var entry: String = "",
    var dependencies: MutableSet<String> = mutableSetOf(),
)

data class PluginInfo(
    val id: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val enabled: Boolean,
    val error: String?,
    val actions: List<String>,
    val menuItems: List<String>,
    val order: Int,
    val permissions: List<String> = emptyList(),
    val minApi: Int = 1,
    val widgets: List<String> = emptyList(),
    val tabs: List<Pair<String, String>> = emptyList(),
    val dependencies: List<String> = emptyList(),
)

/** Плагин, прочитанный из файла и ожидающий подтверждения установки. */
data class PendingPlugin(
    val text: String,
    val displayName: String,
    val name: String,
    val version: String,
    val author: String,
    val description: String,
    val minApi: Int,
    val permissions: List<String>,
    val unknownPermissions: List<String>,
    val dependencies: List<String>,
)

class PluginRuntime(val meta: PluginMeta, val file: File) {
    var globals: Globals? = null
    var error: String? = null
    val hooks = mutableMapOf<String, MutableList<LuaValue>>()
    val actions = linkedMapOf<String, LuaValue>()
    val menuItems = linkedMapOf<String, LuaValue>()
    val logs = ArrayDeque<String>()
    val theme = linkedMapOf<String, String>()
    val ruleIds = mutableSetOf<String>()
    val widgets = linkedMapOf<String, LuaValue>()
    val tabs = linkedMapOf<String, Pair<String, LuaValue>>()
    var notationFn: LuaValue? = null

    // Лимиты выполнения: выставляются на время вызова кода плагина.
    @Volatile var guardStart: Long = 0L
    @Volatile var guardTimeout: Long = 0L
    @Volatile var guardChecks: Int = 0

    fun reset() {
        globals = null
        error = null
        hooks.clear()
        actions.clear()
        menuItems.clear()
        theme.clear()
        ruleIds.clear()
        widgets.clear()
        tabs.clear()
        notationFn = null
    }
}

class PluginManager(
    private val context: Context,
    private val prefs: Prefs,
    val api: LichessApi,
    private val scope: CoroutineScope,
) {
    private val dir = File(context.filesDir, "plugins").apply { mkdirs() }
    private val indexFile = File(dir, "index.json")
    private val executor = Executors.newSingleThreadExecutor()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val runtimes = linkedMapOf<String, PluginRuntime>()

    val infos = MutableStateFlow<List<PluginInfo>>(emptyList())
    val themeOverrides = MutableStateFlow<Map<String, String>>(emptyMap())
    val pending = MutableStateFlow<PendingPlugin?>(null)

    var onToast: ((String) -> Unit)? = null
    var onOpenUrl: ((String) -> Unit)? = null
    val classRules = MutableStateFlow<List<com.zetro.highchess.analysis.CustomClassRule>>(emptyList())
    var gameSnapshot: () -> Map<String, Any?>? = { null }
    var localGameSnapshot: () -> Map<String, Any?>? = { null }
    var puzzleSnapshot: () -> Map<String, Any?>? = { null }
    var watchSnapshot: () -> Map<String, Any?>? = { null }
    var soundPlayer: (com.zetro.highchess.core.Sfx) -> Unit = {}
    var pieceSetProvider: () -> String = { "classic" }
    var boardThemeProvider: () -> String = { "brown" }
    var gamePlay: (String) -> Unit = {}
    var gameResign: () -> Unit = {}
    var gameOfferDraw: () -> Unit = {}
    var gameAbort: () -> Unit = {}
    var seekAction: (Int, Int, Boolean) -> Unit = { _, _, _ -> }
    var cancelSeekAction: () -> Unit = {}
    var openTabAction: (String) -> Unit = {}
    var currentTabProvider: () -> String = { "home" }

    private val allowedThemeKeys = setOf(
        "background", "surface", "surfaceHigh", "primary", "onPrimary", "text", "muted", "error", "success", "brown", "brownDark",
        "boardLight", "boardDark", "highlight", "selected", "legalDot", "check", "lightPiece", "darkPiece",
    )
    private val hexColorRegex = Regex("^#?[0-9a-fA-F]{6}([0-9a-fA-F]{2})?$")

    companion object {
        const val API_VERSION = 1
        /** Разрешения, которые плагин обязан явно запросить в метаданных. */
        val DANGEROUS_PERMISSIONS = setOf("network", "lichess", "game", "lobby", "theme", "sound")
        const val TIMEOUT_PREFIX = "HIGHCHESS_TIMEOUT:"
        const val LOAD_TIMEOUT_MS = 3000L
        const val CALL_TIMEOUT_MS = 1500L
        const val MAX_HOOK_CHECKS = 30_000
    }

    init {
        loadIndex()
    }

    fun start() {
        if (prefs.pluginMaster.value) {
            runtimes.values.filter { it.meta.enabled }.sortedBy { it.meta.order }.forEach { loadRuntime(it) }
        }
    }

    @Synchronized
    private fun loadIndex() {
        if (!indexFile.exists()) {
            publishLocked()
            return
        }
        try {
            val arr = JSONArray(indexFile.readText())
            for (i in 0 until arr.length()) {
                val o = arr.getJSONObject(i)
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: continue
                val meta = PluginMeta(
                    id = id,
                    name = o.optString("name", id),
                    version = o.optString("version", "1.0"),
                    author = o.optString("author", ""),
                    description = o.optString("description", ""),
                    enabled = o.optBoolean("enabled", true),
                    order = o.optInt("order", i),
                    permissions = parsePermissions(o),
                    minApi = o.optInt("minApi", 1),
                    entry = o.optString("entry", ""),
                    dependencies = parseList(o.optString("dependencies", "")).toMutableSet(),
                )
                runtimes[id] = PluginRuntime(meta, File(dir, o.optString("file", "$id.lua")))
            }
        } catch (e: Exception) {
            // ignore broken index
        }
        publishLocked()
    }

    @Synchronized
    private fun saveIndexLocked() {
        try {
            val arr = JSONArray()
            for (rt in sortedRuntimes()) {
                val o = JSONObject()
                o.put("id", rt.meta.id)
                o.put("name", rt.meta.name)
                o.put("version", rt.meta.version)
                o.put("author", rt.meta.author)
                o.put("description", rt.meta.description)
                o.put("enabled", rt.meta.enabled)
                o.put("order", rt.meta.order)
                o.put("file", rt.file.name)
                o.put("permissions", rt.meta.permissions.joinToString(","))
                o.put("minApi", rt.meta.minApi)
                o.put("entry", rt.meta.entry)
                o.put("dependencies", rt.meta.dependencies.joinToString(","))
                arr.put(o)
            }
            indexFile.writeText(arr.toString())
        } catch (e: Exception) {
            // ignore write errors
        }
    }

    private fun parseList(raw: String): List<String> =
        raw.split(',', ' ', ';').map { it.trim().lowercase() }.filter { it.isNotEmpty() }

    private fun parsePermissions(o: JSONObject): MutableSet<String> {
        val out = parseList(o.optString("permissions", "")).toMutableSet()
        val arr = o.optJSONArray("permissions")
        if (arr != null) {
            for (k in 0 until arr.length()) {
                val p = arr.optString(k).trim().lowercase()
                if (p.isNotEmpty()) out.add(p)
            }
        }
        return out
    }

    private fun sortedRuntimes(): List<PluginRuntime> = runtimes.values.sortedBy { it.meta.order }

    private fun publishLocked() {
        infos.value = sortedRuntimes().map { rt ->
            PluginInfo(
                id = rt.meta.id,
                name = rt.meta.name,
                version = rt.meta.version,
                author = rt.meta.author,
                description = rt.meta.description,
                enabled = rt.meta.enabled,
                error = rt.error,
                actions = rt.actions.keys.toList(),
                menuItems = rt.menuItems.keys.toList(),
                order = rt.meta.order,
                permissions = rt.meta.permissions.toList().sorted(),
                minApi = rt.meta.minApi,
                widgets = rt.widgets.keys.toList(),
                tabs = rt.tabs.map { it.key to it.value.first },
                dependencies = rt.meta.dependencies.toList().sorted(),
            )
        }
        val merged = linkedMapOf<String, String>()
        if (prefs.pluginMaster.value) {
            for (rt in sortedRuntimes()) {
                if (rt.meta.enabled && rt.globals != null) merged.putAll(rt.theme)
            }
        }
        themeOverrides.value = merged
    }

    private fun publish() {
        synchronized(this) { publishLocked() }
    }

    fun toast(text: String) {
        mainHandler.post { onToast?.invoke(text) }
    }

    fun log(rt: PluginRuntime, message: String) {
        synchronized(this) {
            if (rt.logs.size >= 300) rt.logs.removeFirst()
            rt.logs.addLast(message)
        }
    }

    fun logsFor(id: String): List<String> = synchronized(this) {
        runtimes[id]?.logs?.toList() ?: emptyList()
    }

    fun importFromUri(uri: Uri) {
        scope.launch(Dispatchers.IO) {
            val text = try {
                context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() }
            } catch (e: Exception) {
                null
            }
            if (text.isNullOrBlank()) {
                toast("Не удалось прочитать файл")
                return@launch
            }
            if (text.length > 600_000) {
                toast("Файл плагина слишком большой")
                return@launch
            }
            val display = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "plugin"
            prepareImport(text, display)
        }
    }

    /** Разбирает метаданные плагина и показывает предпросмотр установки (разрешения, версия API). */
    fun prepareImport(text: String, displayName: String) {
        val requestedPerms = (metaValue(text, "permissions") ?: metaValue(text, "permission") ?: "")
            .split(',', ' ', ';').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val unknown = requestedPerms.filter { it !in DANGEROUS_PERMISSIONS }
        val perms = requestedPerms.filter { it in DANGEROUS_PERMISSIONS }.distinct().sorted()
        val minApi = metaValue(text, "minApi")?.let { Regex("\\d+").find(it)?.value?.toIntOrNull() } ?: 1
        val display = displayName.replace('_', ' ').replace('-', ' ').trim().ifBlank { "plugin" }
        pending.value = PendingPlugin(
            text = text,
            displayName = displayName,
            name = metaValue(text, "name") ?: display,
            version = metaValue(text, "version") ?: "1.0",
            author = metaValue(text, "author") ?: "—",
            description = metaValue(text, "description") ?: "Lua-плагин",
            minApi = minApi,
            permissions = perms,
            unknownPermissions = unknown,
            dependencies = parseList(metaValue(text, "dependencies") ?: metaValue(text, "dependency") ?: ""),
        )
    }

    fun cancelPendingImport() {
        pending.value = null
    }

    fun confirmPendingImport() {
        val p = pending.value ?: return
        pending.value = null
        importText(p.text, p.displayName)
    }

    private fun metaValue(text: String, key: String): String? {
        val regex = Regex("""(?im)^\s*--\s*@?${Regex.escape(key)}\s*[:\-]?\s*(.+?)\s*$""")
        return regex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    @Synchronized
    private fun importText(text: String, displayName: String) {
        val baseId = displayName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "plugin" }
        var id = baseId
        var n = 2
        while (runtimes.containsKey(id) || File(dir, "$id.lua").exists()) {
            id = "${baseId}_${n++}"
        }
        val display = displayName.replace('_', ' ').replace('-', ' ').trim().ifBlank { id }
        val requestedPerms = (metaValue(text, "permissions") ?: metaValue(text, "permission") ?: "")
            .split(',', ' ', ';').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val unknownPerms = requestedPerms.filter { it !in DANGEROUS_PERMISSIONS }
        val perms = requestedPerms.filter { it in DANGEROUS_PERMISSIONS }.toMutableSet()
        val minApi = metaValue(text, "minApi")?.let { Regex("\\d+").find(it)?.value?.toIntOrNull() } ?: 1
        val meta = PluginMeta(
            id = id,
            name = metaValue(text, "name") ?: display,
            version = metaValue(text, "version") ?: "1.0",
            author = metaValue(text, "author") ?: "—",
            description = metaValue(text, "description") ?: "Lua-плагин",
            enabled = minApi <= API_VERSION,
            order = (runtimes.values.maxOfOrNull { it.meta.order } ?: -1) + 1,
            permissions = perms,
            minApi = minApi,
            entry = metaValue(text, "entry") ?: "",
            dependencies = parseList(metaValue(text, "dependencies") ?: metaValue(text, "dependency") ?: "").toMutableSet(),
        )
        val file = File(dir, "$id.lua")
        try {
            file.writeText(text)
        } catch (e: Exception) {
            toast("Не удалось сохранить плагин")
            return
        }
        val rt = PluginRuntime(meta, file)
        if (minApi > API_VERSION) {
            rt.error = "Требуется API v$minApi, доступна v$API_VERSION"
        }
        if (unknownPerms.isNotEmpty()) {
            log(rt, "Неизвестные разрешения проигнорированы: ${unknownPerms.joinToString(", ")}")
        }
        runtimes[id] = rt
        saveIndexLocked()
        publishLocked()
        toast("Плагин добавлен: ${meta.name}")
        if (prefs.pluginMaster.value && rt.meta.enabled) loadRuntime(rt)
    }

    fun loadRuntime(rt: PluginRuntime) {
        synchronized(this) {
            removeRulesLocked(rt)
            rt.reset()
            publishLocked()
        }
        executor.execute {
            try {
                var loaded = false
                synchronized(this) {
                    if (!rt.meta.enabled || !prefs.pluginMaster.value) return@execute
                    if (rt.globals != null) return@execute
                    if (rt.meta.minApi > API_VERSION) {
                        rt.error = "Требуется API v${rt.meta.minApi}, доступна v$API_VERSION"
                        publishLocked()
                        return@execute
                    }
                    val missing = rt.meta.dependencies.filter { dep -> dep != rt.meta.id && runtimes[dep]?.meta?.enabled != true }
                    if (missing.isNotEmpty()) {
                        rt.error = "Требуются плагины: ${missing.joinToString(", ")}"
                        publishLocked()
                        return@execute
                    }
                    try {
                        val globals = LuaEngine.create(this, rt)
                        rt.globals = globals
                        val script = rt.file.readText()
                        val chunk = globals.load(script, rt.meta.id)
                        val completed = guarded(rt, LOAD_TIMEOUT_MS) { chunk.call() }
                        if (completed) {
                            rt.error = null
                            loaded = true
                        } else if (rt.error == null) {
                            failLoad(rt, "Ошибка загрузки плагина")
                        }
                    } catch (t: Throwable) {
                        failLoad(rt, t.message ?: t.toString())
                    }
                    publishLocked()
                }
                if (loaded && rt.error == null && rt.globals != null) {
                    guarded(rt, CALL_TIMEOUT_MS) { dispatchTo(rt, "plugin.enabled", emptyMap<String, Any?>()) }
                    guarded(rt, CALL_TIMEOUT_MS) { dispatchTo(rt, "app.start", appInfoMap()) }
                }
            } catch (t: Throwable) {
                // Никакая ошибка плагина не должна убивать фоновый поток и процесс приложения.
                try {
                    synchronized(this) {
                        failLoad(rt, t.message ?: t.toString())
                        publishLocked()
                    }
                } catch (_: Throwable) {
                }
            }
        }
    }

    private fun failLoad(rt: PluginRuntime, message: String) {
        rt.error = message
        rt.globals = null
        rt.hooks.clear()
        rt.actions.clear()
        rt.menuItems.clear()
        rt.theme.clear()
        rt.widgets.clear()
        rt.tabs.clear()
        rt.notationFn = null
        removeRulesLocked(rt)
        if (rt.logs.size >= 300) rt.logs.removeFirst()
        rt.logs.addLast("Ошибка загрузки: $message")
    }

    /**
     * Выполняет код плагина с ограничением времени и числа инструкций.
     * При зависании (бесконечный цикл) плагин безопасно отключается.
     */
    private inline fun guarded(rt: PluginRuntime, timeoutMs: Long, block: () -> Unit): Boolean {
        rt.guardStart = SystemClock.elapsedRealtime()
        rt.guardChecks = 0
        rt.guardTimeout = timeoutMs
        return try {
            block()
            true
        } catch (t: Throwable) {
            val msg = t.message ?: t.toString()
            if (t is LuaError && msg.contains(TIMEOUT_PREFIX)) {
                val text = msg.substringAfter(TIMEOUT_PREFIX)
                log(rt, "Плагин остановлен: $text")
                disableHanging(rt)
            } else {
                log(rt, "Ошибка выполнения: $msg")
            }
            false
        } finally {
            rt.guardTimeout = 0
        }
    }

    private fun removeRulesLocked(rt: PluginRuntime) {
        if (rt.ruleIds.isEmpty()) return
        val ids = rt.ruleIds.toSet()
        classRules.value = classRules.value.filter { it.id !in ids }
        rt.ruleIds.clear()
    }

    private fun disableHanging(rt: PluginRuntime) {
        synchronized(this) {
            rt.meta.enabled = false
            removeRulesLocked(rt)
            rt.reset()
            rt.error = "Отключён: превышен лимит выполнения"
            saveIndexLocked()
            publishLocked()
        }
    }

    fun hasPermission(rt: PluginRuntime, permission: String): Boolean = rt.meta.permissions.contains(permission)

    fun permissionDenied(rt: PluginRuntime, permission: String, api: String): Boolean {
        if (hasPermission(rt, permission)) return false
        log(rt, "Нет разрешения '$permission' для $api")
        return true
    }

    private fun appInfoMap(): Map<String, Any?> = mapOf("name" to AppInfo.NAME, "version" to AppInfo.VERSION)

    fun setEnabled(id: String, enabled: Boolean) {
        val rt: PluginRuntime
        val disabledFns: List<LuaValue>
        synchronized(this) {
            rt = runtimes[id] ?: return
            disabledFns = if (!enabled) rt.hooks["plugin.disabled"]?.toList() ?: emptyList() else emptyList()
            rt.meta.enabled = enabled
            saveIndexLocked()
            if (enabled) {
                publishLocked()
            } else {
                removeRulesLocked(rt)
                rt.reset()
                publishLocked()
            }
        }
        if (enabled) {
            if (prefs.pluginMaster.value) loadRuntime(rt)
        } else {
            executor.execute {
                for (f in disabledFns) {
                    guarded(rt, CALL_TIMEOUT_MS) { f.call() }
                }
            }
        }
    }

    fun setMaster(enabled: Boolean) {
        prefs.setPluginMaster(enabled)
        val toLoad: List<PluginRuntime>
        synchronized(this) {
            if (!enabled) {
                runtimes.values.forEach { removeRulesLocked(it); it.reset() }
                publishLocked()
                return
            }
            toLoad = sortedRuntimes().filter { it.meta.enabled }
            publishLocked()
        }
        toLoad.forEach { loadRuntime(it) }
    }

    fun move(id: String, delta: Int) {
        synchronized(this) {
            val list = sortedRuntimes().toMutableList()
            val index = list.indexOfFirst { it.meta.id == id }
            if (index < 0) return
            val target = index + delta
            if (target < 0 || target >= list.size) return
            val tmp = list[index]
            list[index] = list[target]
            list[target] = tmp
            list.forEachIndexed { i, rt -> rt.meta.order = i }
            saveIndexLocked()
            publishLocked()
        }
    }

    fun delete(id: String) {
        synchronized(this) {
            val rt = runtimes.remove(id) ?: return
            removeRulesLocked(rt)
            rt.reset()
            runCatching { rt.file.delete() }
            sortedRuntimes().forEachIndexed { i, r -> r.meta.order = i }
            saveIndexLocked()
            publishLocked()
        }
    }

    fun reload(id: String) {
        val rt = synchronized(this) { runtimes[id] } ?: return
        if (prefs.pluginMaster.value) loadRuntime(rt)
    }

    fun registerHook(rt: PluginRuntime, event: String, fn: LuaValue) {
        synchronized(this) {
            rt.hooks.getOrPut(event) { mutableListOf() }.add(fn)
        }
    }

    fun registerAction(rt: PluginRuntime, label: String, fn: LuaValue) {
        synchronized(this) {
            rt.actions[label] = fn
            publishLocked()
        }
    }

    fun registerMenuItem(rt: PluginRuntime, label: String, fn: LuaValue) {
        synchronized(this) {
            rt.menuItems[label] = fn
            publishLocked()
        }
    }

    fun registerWidget(rt: PluginRuntime, title: String, fn: LuaValue) {
        synchronized(this) {
            rt.widgets[title] = fn
            publishLocked()
        }
    }

    fun registerTab(rt: PluginRuntime, id: String, title: String, fn: LuaValue) {
        synchronized(this) {
            rt.tabs[id] = title to fn
            publishLocked()
        }
    }

    /** Регистрирует пользовательскую нотацию ходов (плагин форматирует SAN/UCI в свою строку). */
    fun registerNotation(rt: PluginRuntime, fn: LuaValue) {
        synchronized(this) {
            rt.notationFn = fn
        }
    }

    fun clearNotation(rt: PluginRuntime) {
        synchronized(this) { rt.notationFn = null }
    }

    fun hasNotation(): Boolean = synchronized(this) {
        prefs.pluginMaster.value && sortedRuntimes().any { it.meta.enabled && it.globals != null && it.notationFn != null }
    }

    /** Форматирует ход через плагин кастомной нотации; при отсутствии/ошибке возвращает SAN. */
    fun formatNotation(san: String, uci: String, mover: String): String {
        if (!prefs.pluginMaster.value) return san
        val rt = synchronized(this) {
            sortedRuntimes().firstOrNull { it.meta.enabled && it.globals != null && it.notationFn != null }
        } ?: return san
        val fn = rt.notationFn ?: return san
        return try {
            val fut = executor.submit<String> {
                if (!rt.meta.enabled || rt.notationFn == null) return@submit san
                var res: LuaValue = LuaValue.NIL
                guarded(rt, 300L) {
                    res = fn.call(LuaEngine.toLua(mapOf(
                        "san" to san, "uci" to uci, "mover" to mover,
                        "from" to uci.take(2), "to" to uci.drop(2).take(2),
                        "promotion" to if (uci.length > 4) uci.last().toString() else "",
                        "piece" to san.take(1),
                    )))
                }
                val str = res.optjstring("")
                if (str.isNotBlank()) str.take(24) else san
            }
            fut.get(500, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            san
        }
    }

    /** Вычисляет текстовое содержимое виджета или вкладки плагина (блокирующе, вызывать вне UI-потока). */
    fun evalText(pluginId: String, kind: String, key: String, timeoutMs: Long = 1200L): String {
        val rt: PluginRuntime
        val fn: LuaValue
        synchronized(this) {
            rt = runtimes[pluginId] ?: return ""
            if (!rt.meta.enabled || !prefs.pluginMaster.value || rt.globals == null) return ""
            fn = when (kind) {
                "tab" -> rt.tabs[key]?.second
                else -> rt.widgets[key]
            } ?: return ""
        }
        if (!rt.meta.enabled) return ""
        return try {
            val fut = executor.submit<String> {
                if (!rt.meta.enabled) return@submit ""
                var result: LuaValue = LuaValue.NIL
                guarded(rt, timeoutMs) { result = fn.call() }
                stringifyLua(result).take(6000)
            }
            fut.get(timeoutMs + 400, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            ""
        }
    }

    private fun stringifyLua(v: LuaValue): String {
        if (v.isnil()) return ""
        if (v.istable()) {
            val lines = mutableListOf<String>()
            var i = 1
            while (!v.get(i).isnil()) {
                lines.add(v.get(i).tojstring())
                i++
                if (lines.size >= 80) break
            }
            if (lines.isNotEmpty()) return lines.joinToString("\n")
            val table = v as? LuaTable
            val keys = table?.keys()
            if (keys != null) {
                for (k in keys) {
                    val val1 = v.get(k)
                    if (val1.isfunction()) continue
                    lines.add("${k.tojstring()}: ${val1.tojstring()}")
                    if (lines.size >= 80) break
                }
            }
            return lines.joinToString("\n")
        }
        return v.tojstring()
    }

    fun dispatch(event: String, data: Any?) {
        if (!prefs.pluginMaster.value) return
        val targets = synchronized(this) {
            sortedRuntimes().filter { it.meta.enabled && it.globals != null }
        }
        if (targets.isEmpty()) return
        executor.execute {
            for (rt in targets) {
                try {
                    if (prefs.pluginMaster.value && rt.meta.enabled && rt.globals != null) {
                        dispatchTo(rt, event, data)
                    }
                } catch (t: Throwable) {
                    synchronized(this) {
                        if (rt.logs.size >= 300) rt.logs.removeFirst()
                        rt.logs.addLast("Ошибка события [$event]: ${t.message ?: t}")
                    }
                }
            }
        }
    }

    private fun dispatchTo(rt: PluginRuntime, event: String, data: Any?) {
        val fns = synchronized(this) { rt.hooks[event]?.toList() ?: emptyList() }
        if (fns.isEmpty()) return
        val luaData = LuaEngine.toLua(data)
        for (fn in fns) {
            val ok = guarded(rt, CALL_TIMEOUT_MS) { fn.call(luaData) }
            if (!ok) {
                log(rt, "Сбой обработчика [$event]")
                return
            }
        }
    }

    fun invokeAction(id: String, label: String, menu: Boolean = false) {
        val rt: PluginRuntime
        val fn: LuaValue
        synchronized(this) {
            rt = runtimes[id] ?: return
            fn = (if (menu) rt.menuItems[label] else rt.actions[label]) ?: return
        }
        executor.execute {
            try {
                val ok = guarded(rt, CALL_TIMEOUT_MS) { fn.call() }
                if (!ok) {
                    synchronized(this) {
                        if (rt.logs.size >= 300) rt.logs.removeFirst()
                        rt.logs.addLast("Ошибка действия [$label]")
                    }
                }
            } catch (t: Throwable) {
                synchronized(this) {
                    if (rt.logs.size >= 300) rt.logs.removeFirst()
                    rt.logs.addLast("Ошибка действия [$label]: ${t.message ?: t}")
                }
            }
        }
    }

    fun setTheme(rt: PluginRuntime, key: String, value: String) {
        if (key !in allowedThemeKeys) {
            log(rt, "Неизвестный ключ темы: $key")
            return
        }
        val clean = value.trim()
        if (!hexColorRegex.matches(clean)) {
            log(rt, "Некорректный цвет для ключа темы $key: $value (ожидается #RRGGBB или #AARRGGBB)")
            return
        }
        synchronized(this) {
            rt.theme[key] = if (clean.startsWith("#")) clean else "#$clean"
            publishLocked()
        }
    }

    fun resetTheme(rt: PluginRuntime) {
        synchronized(this) {
            rt.theme.clear()
            publishLocked()
        }
    }

    fun activeTheme(key: String): String? = themeOverrides.value[key]

    fun apiToken(): String? = prefs.token

    /** Регистрация пользовательской классификации ходов из Lua-плагина. */
    fun registerClassRule(rt: PluginRuntime, id: String, label: String, baseClass: String, fn: LuaValue) {
        val base = runCatching { MoveClass.valueOf(baseClass.trim().uppercase()) }.getOrDefault(MoveClass.BEST)
        val key = "${rt.meta.id}:$id"
        val rule = CustomClassRule(id = key, label = label, result = base) { uci, san, mover, ply, before, after, cpLoss ->
            callRule(rt, fn, mapOf(
                "uci" to uci, "san" to san, "mover" to mover, "ply" to ply,
                "before" to before, "after" to after, "cpLoss" to cpLoss,
            ))
        }
        synchronized(this) {
            rt.ruleIds.add(key)
            classRules.value = classRules.value.filter { it.id != key } + rule
        }
    }

    fun unregisterClassRule(rt: PluginRuntime, id: String) {
        val key = "${rt.meta.id}:$id"
        synchronized(this) {
            rt.ruleIds.remove(key)
            classRules.value = classRules.value.filter { it.id != key }
        }
    }

    private fun callRule(rt: PluginRuntime, fn: LuaValue, ctx: Map<String, Any?>): Boolean {
        if (!rt.meta.enabled || rt.globals == null) return false
        return try {
            val fut = executor.submit<Boolean> {
                var res = false
                guarded(rt, 400L) { res = fn.call(LuaEngine.toLua(ctx)).toboolean() }
                res
            }
            fut.get(600, TimeUnit.MILLISECONDS)
        } catch (t: Throwable) {
            false
        }
    }

    // Storage helpers for Lua plugins
    private fun sp(rt: PluginRuntime) = context.getSharedPreferences("plugin_${rt.meta.id}", Context.MODE_PRIVATE)

    fun storageGet(rt: PluginRuntime, key: String, default: String?): String? = sp(rt).getString(key, default)

    fun storageSet(rt: PluginRuntime, key: String, value: String) {
        sp(rt).edit().putString(key, value).apply()
    }

    fun storageRemove(rt: PluginRuntime, key: String) {
        sp(rt).edit().remove(key).apply()
    }

    fun storageKeys(rt: PluginRuntime): List<String> = sp(rt).all.keys.toList()

    fun storageClear(rt: PluginRuntime) {
        sp(rt).edit().clear().apply()
    }
}

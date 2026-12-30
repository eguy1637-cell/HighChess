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
import java.io.ByteArrayOutputStream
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
    var type: String = "SCRIPT",
    var source: String = "legacy",
    var checksum: String = "",
    var homepage: String = "",
    var license: String = "",
    var minAppVersion: String? = null,
    var dir: String = "",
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
    val type: String = "SCRIPT",
    val source: String = "legacy",
    val checksum: String = "",
    val homepage: String = "",
    val license: String = "",
    val minAppVersion: String? = null,
    val hasSettings: Boolean = false,
)

/** Мод, прочитанный из файла/буфера и ожидающий подтверждения установки. */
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
    val kind: String = "lua",
    val packageBytes: ByteArray? = null,
    val type: String = "SCRIPT",
    val source: String = "local",
    val checksum: String = "",
    val minAppVersion: String? = null,
    val homepage: String = "",
    val license: String = "",
    val settingsCount: Int = 0,
    val readme: String? = null,
)

class PluginRuntime(
    val meta: PluginMeta,
    val file: File,
    val dir: File = file.parentFile ?: file,
    val packageFiles: List<String> = emptyList(),
) {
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
    var settingsDefaults: Map<String, Any?> = emptyMap()

    // Лимиты выполнения: выставляются на время вызова кода мода.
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
        settingsDefaults = emptyMap()
    }
}

/**
 * Mod Manager: хранение, установка и запуск модов (.hcmod и устаревших .lua),
 * проверка зависимостей и разрешений, хуки событий, темы, виджеты, вкладки и правила анализа.
 */
class PluginManager(
    private val context: Context,
    private val prefs: Prefs,
    val api: LichessApi,
    private val scope: CoroutineScope,
) {
    private val dir = File(context.filesDir, "mods")
    private val legacyDir = File(context.filesDir, "plugins")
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
        const val API_VERSION = 2
        /** Разрешения, которые мод обязан явно запросить. */
        val DANGEROUS_PERMISSIONS = setOf("network", "lichess", "game", "lobby", "theme", "sound")
        const val TIMEOUT_PREFIX = "HIGHCHESS_TIMEOUT:"
        const val LOAD_TIMEOUT_MS = 3000L
        const val CALL_TIMEOUT_MS = 1500L
        const val MAX_HOOK_CHECKS = 30_000
        private const val MAX_LEGACY_TEXT = 600_000
    }

    init {
        migrateLegacyDir()
        runCatching { dir.mkdirs() }
        loadIndex()
    }

    /** Переносит данные старых плагинов из files/plugins в files/mods при первом запуске. */
    private fun migrateLegacyDir() {
        try {
            if (!dir.exists() && legacyDir.exists()) {
                if (!legacyDir.renameTo(dir)) {
                    legacyDir.copyRecursively(dir, overwrite = false)
                    legacyDir.deleteRecursively()
                }
            }
        } catch (_: Throwable) {
        }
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
                val entry = o.optString("entry", "")
                val dirRel = o.optString("dir", "")
                val isPackage = dirRel.isNotBlank() && entry.isNotBlank()
                val meta = PluginMeta(
                    id = id,
                    name = o.optString("name", id),
                    version = o.optString("version", "1.0"),
                    author = o.optString("author", ""),
                    description = o.optString("description", ""),
                    enabled = o.optBoolean("enabled", true),
                    order = o.optInt("order", i),
                    permissions = parsePermissions(o),
                    minApi = o.optInt("minApi", o.optInt("apiVersion", 1)),
                    entry = entry,
                    dependencies = parseList(o.optString("dependencies", "")).toMutableSet(),
                    type = o.optString("type", if (isPackage) "UI" else "SCRIPT"),
                    source = o.optString("source", if (isPackage) "local" else "legacy"),
                    checksum = o.optString("checksum", ""),
                    homepage = o.optString("homepage", ""),
                    license = o.optString("license", ""),
                    minAppVersion = o.optString("minHighChessVersion", "").takeIf { it.isNotBlank() },
                    dir = dirRel,
                )
                val modDir = if (isPackage) File(dir, dirRel) else dir
                val script = if (isPackage) File(modDir, entry) else File(dir, o.optString("file", "$id.lua"))
                val rt = PluginRuntime(meta, script, modDir)
                if (!script.isFile) rt.error = "Файл мода не найден"
                runtimes[id] = rt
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
                if (rt.meta.dir.isNotBlank() && rt.meta.entry.isNotBlank()) {
                    o.put("file", rt.meta.entry)
                    o.put("dir", rt.meta.dir)
                } else {
                    o.put("file", rt.file.name)
                }
                o.put("permissions", rt.meta.permissions.joinToString(","))
                o.put("minApi", rt.meta.minApi)
                o.put("entry", rt.meta.entry)
                o.put("dependencies", rt.meta.dependencies.joinToString(","))
                o.put("type", rt.meta.type)
                o.put("source", rt.meta.source)
                o.put("checksum", rt.meta.checksum)
                o.put("homepage", rt.meta.homepage)
                o.put("license", rt.meta.license)
                o.put("minHighChessVersion", rt.meta.minAppVersion ?: "")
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

    private fun hasSettings(rt: PluginRuntime): Boolean {
        if (rt.settingsDefaults.isNotEmpty()) return true
        val mf = File(rt.dir, "manifest.json")
        if (!mf.isFile) return false
        return runCatching {
            (JSONObject(mf.readText()).optJSONArray("settings")?.length() ?: 0) > 0 ||
                File(rt.dir, "config/default.json").isFile
        }.getOrDefault(false)
    }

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
                type = rt.meta.type,
                source = rt.meta.source,
                checksum = rt.meta.checksum,
                homepage = rt.meta.homepage,
                license = rt.meta.license,
                minAppVersion = rt.meta.minAppVersion,
                hasSettings = hasSettings(rt),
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
            val bytes = try {
                context.contentResolver.openInputStream(uri)?.use { input ->
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var total = 0
                    while (true) {
                        val n = input.read(buf)
                        if (n <= 0) break
                        total += n
                        if (total > ModFormat.MAX_PACKAGE_BYTES) break
                        out.write(buf, 0, n)
                    }
                    out.toByteArray()
                }
            } catch (e: Exception) {
                null
            }
            if (bytes == null || bytes.isEmpty()) {
                toast("Не удалось прочитать файл")
                return@launch
            }
            val display = uri.lastPathSegment?.substringAfterLast('/')?.substringBeforeLast('.') ?: "mod"
            val looksZip = bytes.size >= 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte()
            if (looksZip) {
                preparePackageImport(bytes, display, "local")
            } else {
                val text = bytes.toString(Charsets.UTF_8)
                if (text.length > MAX_LEGACY_TEXT) {
                    toast("Файл мода слишком большой")
                    return@launch
                }
                prepareImport(text, display)
            }
        }
    }

    /** Разбирает метаданные Lua-скрипта и показывает предпросмотр установки. */
    fun prepareImport(text: String, displayName: String) {
        val requestedPerms = (metaValue(text, "permissions") ?: metaValue(text, "permission") ?: "")
            .split(',', ' ', ';').map { it.trim().lowercase() }.filter { it.isNotEmpty() }
        val unknown = requestedPerms.filter { it !in DANGEROUS_PERMISSIONS }
        val perms = requestedPerms.filter { it in DANGEROUS_PERMISSIONS }.distinct().sorted()
        val minApi = metaValue(text, "minApi")?.let { Regex("\\d+").find(it)?.value?.toIntOrNull() } ?: 1
        val display = displayName.replace('_', ' ').replace('-', ' ').trim().ifBlank { "mod" }
        pending.value = PendingPlugin(
            text = text,
            displayName = displayName,
            name = metaValue(text, "name") ?: display,
            version = metaValue(text, "version") ?: "1.0",
            author = metaValue(text, "author") ?: "—",
            description = metaValue(text, "description") ?: "Lua-мод",
            minApi = minApi,
            permissions = perms,
            unknownPermissions = unknown,
            dependencies = parseList(metaValue(text, "dependencies") ?: metaValue(text, "dependency") ?: ""),
            kind = "lua",
            type = "SCRIPT",
            source = "local",
        )
    }

    /** Разбирает пакет .hcmod и показывает предпросмотр установки. Возвращает false при ошибке формата. */
    fun preparePackageImport(bytes: ByteArray, displayName: String = "", source: String = "local"): Boolean {
        val pkg = try {
            ModFormat.readPackage(bytes)
        } catch (e: ModFormatException) {
            toast("Ошибка пакета: ${e.message}")
            return false
        } catch (t: Throwable) {
            toast("Ошибка пакета: ${t.message ?: "неизвестная ошибка"}")
            return false
        }
        val m = pkg.manifest
        pending.value = PendingPlugin(
            text = "",
            displayName = displayName.ifBlank { m.name },
            name = m.name,
            version = m.version,
            author = m.author.ifBlank { "—" },
            description = m.description.ifBlank { "Мод HighChess" },
            minApi = m.apiVersion,
            permissions = m.permissions.sorted(),
            unknownPermissions = emptyList(),
            dependencies = m.dependencies.map { it.id },
            kind = "hcmod",
            packageBytes = bytes,
            type = m.type,
            source = source,
            checksum = pkg.sha256,
            minAppVersion = m.minHighChessVersion,
            homepage = m.homepage,
            license = m.license,
            settingsCount = m.settings.size,
            readme = pkg.readme,
        )
        return true
    }

    fun cancelPendingImport() {
        pending.value = null
    }

    /** Подтверждение предпросмотра: файловые операции и запуск выполняются вне UI-потока. */
    fun confirmPendingImport() {
        val p = pending.value ?: return
        pending.value = null
        scope.launch(Dispatchers.IO) {
            val err = if (p.kind == "hcmod" && p.packageBytes != null) {
                installPackage(p.packageBytes, p.source, p.checksum.takeIf { it.isNotBlank() })
            } else {
                installLegacyText(p.text, p.displayName, p.source)
            }
            if (err != null) {
                toast("Не удалось установить мод: $err")
            } else {
                toast("Мод установлен: ${p.name}")
            }
        }
    }

    private fun metaValue(text: String, key: String): String? {
        val regex = Regex("""(?im)^\s*--\s*@?${Regex.escape(key)}\s*[:\-]?\s*(.+?)\s*$""")
        return regex.find(text)?.groupValues?.get(1)?.trim()?.takeIf { it.isNotEmpty() }
    }

    private fun installLegacyText(text: String, displayName: String, source: String): String? {
        if (text.isBlank()) return "пустой файл"
        if (text.length > MAX_LEGACY_TEXT) return "файл слишком большой"
        val baseId = displayName.lowercase().replace(Regex("[^a-z0-9]+"), "_").trim('_').ifBlank { "mod" }
        synchronized(this) {
            var id = baseId
            var n = 2
            while (runtimes.containsKey(id) || File(dir, "$id.lua").exists() || File(dir, id).exists()) {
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
                description = metaValue(text, "description") ?: "Lua-мод",
                enabled = minApi <= API_VERSION,
                order = (runtimes.values.maxOfOrNull { it.meta.order } ?: -1) + 1,
                permissions = perms,
                minApi = minApi,
                entry = metaValue(text, "entry") ?: "",
                dependencies = parseList(metaValue(text, "dependencies") ?: metaValue(text, "dependency") ?: "").toMutableSet(),
                type = "SCRIPT",
                source = source,
                dir = "",
            )
            val file = File(dir, "$id.lua")
            try {
                file.writeText(text)
            } catch (e: Exception) {
                return "не удалось сохранить файл"
            }
            val rt = PluginRuntime(meta, file, dir)
            if (minApi > API_VERSION) rt.error = "Требуется API v$minApi, доступна v$API_VERSION"
            if (unknownPerms.isNotEmpty()) {
                log(rt, "Неизвестные разрешения проигнорированы: ${unknownPerms.joinToString(", ")}")
            }
            runtimes[id] = rt
            saveIndexLocked()
            publishLocked()
            if (prefs.pluginMaster.value && rt.meta.enabled) loadRuntime(rt)
            return null
        }
    }

    /**
     * Атомарная установка/обновление .hcmod. Возвращает null при успехе или текст ошибки.
     * Вызывать с фонового потока. При ошибке на любом шаге прежняя версия мода сохраняется.
     */
    fun installPackage(bytes: ByteArray, source: String = "local", expectedSha256: String? = null): String? {
        val pkg = try {
            ModFormat.readPackage(bytes)
        } catch (e: ModFormatException) {
            return e.message ?: "ошибка формата пакета"
        } catch (t: Throwable) {
            return "ошибка чтения пакета: ${t.message ?: "неизвестная ошибка"}"
        }
        if (!expectedSha256.isNullOrBlank() && !expectedSha256.equals(pkg.sha256, ignoreCase = true)) {
            return "контрольная сумма SHA-256 не совпадает"
        }
        val m = pkg.manifest
        if (!ModFormat.meetsMinVersion(AppInfo.VERSION, m.minHighChessVersion)) {
            return "требуется HighChess ${m.minHighChessVersion} или новее (установлена ${AppInfo.VERSION})"
        }
        val toLoad: PluginRuntime?
        synchronized(this) {
            for (dep in m.dependencies) {
                val existing = runtimes[dep.id] ?: return "требуется зависимость ${dep.id}"
                val minVer = dep.minVersion
                if (minVer != null && ModFormat.compareVersions(existing.meta.version, minVer) < 0) {
                    return "нужна версия ${dep.id} $minVer или новее"
                }
            }
            val old = runtimes[m.id]
            val targetDir = File(dir, m.id)
            val nonce = System.nanoTime()
            val stagingDir = File(dir, ".staging-${m.id}-$nonce")
            val backupDir = File(dir, ".backup-${m.id}-$nonce")
            val legacyFile = File(dir, "${m.id}.lua")
            val backupLegacy = File(dir, ".backup-${m.id}-$nonce.lua")
            try {
                if (!stagingDir.mkdirs()) return "не удалось создать каталог установки"
                for ((path, data) in pkg.files) {
                    val out = File(stagingDir, path)
                    out.parentFile?.mkdirs()
                    out.writeBytes(data)
                }
            } catch (e: Exception) {
                stagingDir.deleteRecursively()
                return "не удалось записать файлы мода: ${e.message}"
            }
            var movedOld = false
            var movedLegacy = false
            try {
                if (targetDir.exists()) {
                    if (!targetDir.renameTo(backupDir)) return "не удалось сохранить резервную копию"
                    movedOld = true
                }
                if (legacyFile.exists()) {
                    if (!legacyFile.renameTo(backupLegacy)) {
                        if (movedOld) backupDir.renameTo(targetDir)
                        return "не удалось сохранить резервную копию"
                    }
                    movedLegacy = true
                }
                if (!stagingDir.renameTo(targetDir)) {
                    if (movedOld) backupDir.renameTo(targetDir)
                    if (movedLegacy) backupLegacy.renameTo(legacyFile)
                    return "не удалось установить мод"
                }
            } catch (e: Exception) {
                stagingDir.deleteRecursively()
                if (movedOld && !targetDir.exists()) backupDir.renameTo(targetDir)
                if (movedLegacy && !legacyFile.exists()) backupLegacy.renameTo(legacyFile)
                return "ошибка установки: ${e.message}"
            }
            // Успех: удаляем резервные копии и старые данные прежней версии.
            backupDir.deleteRecursively()
            backupLegacy.delete()
            if (old != null) {
                removeRulesLocked(old)
                old.reset()
                if (old.meta.dir.isNotBlank() && old.meta.dir != m.id) {
                    File(dir, old.meta.dir).deleteRecursively()
                }
                if (old.meta.dir.isBlank() && old.file.name != "${m.id}.lua") {
                    old.file.delete()
                }
            }
            val meta = PluginMeta(
                id = m.id,
                name = m.name,
                version = m.version,
                author = m.author.ifBlank { "—" },
                description = m.description,
                enabled = old?.meta?.enabled ?: true,
                order = old?.meta?.order ?: ((runtimes.values.maxOfOrNull { it.meta.order } ?: -1) + 1),
                permissions = m.permissions.toMutableSet(),
                minApi = m.apiVersion,
                entry = m.entry,
                dependencies = m.dependencies.map { it.id }.toMutableSet(),
                type = m.type,
                source = source,
                checksum = pkg.sha256,
                homepage = m.homepage,
                license = m.license,
                minAppVersion = m.minHighChessVersion,
                dir = m.id,
            )
            val rt = PluginRuntime(meta, File(targetDir, m.entry), targetDir, pkg.files.keys.toList())
            runtimes[m.id] = rt
            saveIndexLocked()
            publishLocked()
            toLoad = if (rt.meta.enabled && prefs.pluginMaster.value) rt else null
        }
        toLoad?.let { loadRuntime(it) }
        return null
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
                    if (!ModFormat.meetsMinVersion(AppInfo.VERSION, rt.meta.minAppVersion)) {
                        rt.error = "Требуется HighChess ${rt.meta.minAppVersion} или новее"
                        publishLocked()
                        return@execute
                    }
                    val missing = rt.meta.dependencies.filter { dep -> dep != rt.meta.id && runtimes[dep]?.meta?.enabled != true }
                    if (missing.isNotEmpty()) {
                        rt.error = "Требуются включённые моды: ${missing.joinToString(", ")}"
                        publishLocked()
                        return@execute
                    }
                    rt.settingsDefaults = readSettingsDefaults(rt)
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
                            failLoad(rt, "Ошибка загрузки мода")
                        }
                    } catch (t: Throwable) {
                        failLoad(rt, t.message ?: t.toString())
                    }
                    publishLocked()
                }
                if (loaded && rt.error == null && rt.globals != null) {
                    guarded(rt, CALL_TIMEOUT_MS) { dispatchTo(rt, "plugin.enabled", emptyMap<String, Any?>()) }
                    guarded(rt, CALL_TIMEOUT_MS) { dispatchTo(rt, "mod.enabled", emptyMap<String, Any?>()) }
                    guarded(rt, CALL_TIMEOUT_MS) { dispatchTo(rt, "app.start", appInfoMap()) }
                }
            } catch (t: Throwable) {
                // Никакая ошибка мода не должна убивать фоновый поток и процесс приложения.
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

    private fun readSettingsDefaults(rt: PluginRuntime): Map<String, Any?> {
        val out = linkedMapOf<String, Any?>()
        try {
            val cfg = File(rt.dir, "config/default.json")
            if (cfg.isFile && cfg.length() <= ModFormat.MAX_ENTRY_BYTES) {
                val o = JSONObject(cfg.readText())
                val keys = o.keys()
                while (keys.hasNext()) {
                    val k = keys.next()
                    out[k] = normalizeJson(o.opt(k))
                }
            }
        } catch (_: Throwable) {
        }
        try {
            val mf = File(rt.dir, "manifest.json")
            if (mf.isFile && mf.length() <= ModFormat.MAX_ENTRY_BYTES) {
                val arr = JSONObject(mf.readText()).optJSONArray("settings")
                if (arr != null) {
                    for (i in 0 until arr.length()) {
                        val s = arr.optJSONObject(i) ?: continue
                        val key = s.optString("key").trim()
                        if (key.isNotEmpty() && s.has("default")) out[key] = normalizeJson(s.opt("default"))
                    }
                }
            }
        } catch (_: Throwable) {
        }
        return out
    }

    private fun normalizeJson(v: Any?): Any? = when (v) {
        null, JSONObject.NULL -> null
        is JSONObject, is JSONArray -> v
        else -> v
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
     * Выполняет код мода с ограничением времени и числа инструкций.
     * При зависании (бесконечный цикл) мод безопасно отключается.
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
                log(rt, "Мод остановлен: $text")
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
            disabledFns = if (!enabled) {
                (rt.hooks["plugin.disabled"]?.toList() ?: emptyList()) + (rt.hooks["mod.disabled"]?.toList() ?: emptyList())
            } else emptyList()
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
        val rt: PluginRuntime
        synchronized(this) {
            rt = runtimes.remove(id) ?: return
            removeRulesLocked(rt)
            rt.reset()
            if (rt.meta.dir.isNotBlank()) {
                File(dir, rt.meta.dir).deleteRecursively()
            }
            if (rt.file.parentFile == dir) runCatching { rt.file.delete() }
            runCatching { File(dir, "$id.lua").delete() }
            storageClear(rt)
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

    /** Регистрирует пользовательскую нотацию ходов (мод форматирует SAN/UCI в свою строку). */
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

    /** Форматирует ход через мод кастомной нотации; при отсутствии/ошибке возвращает SAN. */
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

    /** Вычисляет текстовое содержимое виджета или вкладки мода (блокирующе, вызывать вне UI-потока). */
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

    /** Регистрация пользовательской классификации ходов из Lua-мода. */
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

    // Хранилище и настройки модов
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

    fun settingGet(rt: PluginRuntime, key: String): Any? {
        val stored = sp(rt).getString("@setting:$key", null)
        if (stored != null) {
            val def = rt.settingsDefaults[key]
            return when (def) {
                is Boolean -> stored.toBooleanStrictOrNull() ?: def
                is Number -> stored.toDoubleOrNull() ?: def
                else -> stored
            }
        }
        return rt.settingsDefaults[key]
    }

    fun settingSet(rt: PluginRuntime, key: String, value: Any?) {
        if (key !in rt.settingsDefaults) {
            log(rt, "Настройка '$key' не объявлена в manifest.json")
            return
        }
        val text = when (value) {
            null -> ""
            is Boolean -> value.toString()
            is Number -> value.toString()
            else -> value.toString()
        }
        sp(rt).edit().putString("@setting:$key", text).apply()
    }

    // Ресурсы мода (только каталог assets/ самого мода)
    private fun assetFile(rt: PluginRuntime, path: String): File? {
        val clean = path.trim().removePrefix("./").replace('\\', '/')
        if (clean.isEmpty() || clean.contains("..")) return null
        val rel = if (clean.startsWith("assets/")) clean else "assets/$clean"
        return try {
            val root = File(rt.dir, "assets").canonicalFile
            val f = File(rt.dir, rel).canonicalFile
            if (f.path == root.path || f.path.startsWith(root.path + File.separator)) f else null
        } catch (_: Throwable) {
            null
        }
    }

    fun assetList(rt: PluginRuntime): List<String> {
        val root = File(rt.dir, "assets")
        if (!root.isDirectory) return emptyList()
        return try {
            root.walkTopDown().filter { it.isFile }.map { "assets/" + it.relativeTo(root).path.replace('\\', '/') }.sorted().toList()
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun assetText(rt: PluginRuntime, path: String): String? {
        val f = assetFile(rt, path) ?: return null
        if (!f.isFile || f.length() > 512 * 1024) return null
        return try {
            f.readText()
        } catch (_: Throwable) {
            null
        }
    }
}

/** Пользовательское имя менеджера модов (совместимый псевдоним для кода приложения). */
typealias ModManager = PluginManager
typealias ModInfo = PluginInfo
typealias PendingMod = PendingPlugin

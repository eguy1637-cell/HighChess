package com.zetro.highchess.plugins

import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.util.zip.ZipInputStream

/** Ошибка формата мода: показывается пользователю при импорте и установке. */
class ModFormatException(message: String) : Exception(message)

data class ModDependency(val id: String, val minVersion: String? = null)

data class ModSettingSpec(val key: String, val type: String, val default: Any?, val label: String)

data class ModManifest(
    val id: String,
    val name: String,
    val version: String,
    val description: String,
    val author: String,
    val type: String,
    val apiVersion: Int,
    val minHighChessVersion: String?,
    val entry: String,
    val permissions: List<String>,
    val dependencies: List<ModDependency>,
    val assets: List<String>,
    val license: String,
    val homepage: String,
    val settings: List<ModSettingSpec>,
)

/**
 * Формат пакета HighChess Mod (.hcmod) и манифеста manifest.json.
 * Пакет — zip-архив с manifest.json в корне, скриптами в scripts/, ресурсами в assets/,
 * настройками по умолчанию в config/default.json и переводами в localization/.
 */
object ModFormat {
    const val PACKAGE_EXTENSION = "hcmod"
    const val MANIFEST_NAME = "manifest.json"
    const val MAX_PACKAGE_BYTES = 8 * 1024 * 1024
    const val MAX_UNPACKED_BYTES = 16 * 1024 * 1024
    const val MAX_FILES = 128
    const val MAX_FILE_BYTES = 4 * 1024 * 1024
    const val MAX_ENTRY_BYTES = 1024 * 1024

    val TYPES = listOf(
        "VISUAL", "AUDIO", "UI", "ENGINE", "ANALYSIS", "TRAINING", "DATABASE", "GAMEPLAY", "INTEGRATION",
    )
    val KNOWN_PERMISSIONS = setOf("network", "lichess", "game", "lobby", "theme", "sound")
    private val ID_REGEX = Regex("^[a-z0-9][a-z0-9._-]{1,49}$")
    private val VERSION_REGEX = Regex("^\\d+(\\.\\d+){1,2}([-+][A-Za-z0-9.-]+)?$")
    private val ENTRY_REGEX = Regex("^scripts/[A-Za-z0-9_./-]+\\.lua$")
    private val ALLOWED_ROOT_FILES = setOf("manifest.json", "README.md", "LICENSE", "CHANGELOG.md")
    private val ALLOWED_DIRS = setOf("scripts/", "assets/", "config/", "localization/")

    fun isValidId(id: String): Boolean = ID_REGEX.matches(id)

    fun isValidVersion(v: String): Boolean = VERSION_REGEX.matches(v)

    /** Сравнение версий вида 1.2.3 / 1.2.3-beta: отрицательно, 0 или положительно. */
    fun compareVersions(a: String, b: String): Int {
        fun numeric(v: String): List<Int> = v.trim().removePrefix("v").substringBefore('-').substringBefore('+')
            .split('.').map { it.toIntOrNull() ?: 0 }
        val pa = numeric(a)
        val pb = numeric(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val c = pa.getOrElse(i) { 0 }.compareTo(pb.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }

    fun meetsMinVersion(current: String, required: String?): Boolean =
        required.isNullOrBlank() || compareVersions(current, required) >= 0

    fun parseManifest(obj: JSONObject, currentApi: Int): ModManifest {
        val id = obj.optString("id").trim()
        if (!isValidId(id)) throw ModFormatException("Некорректный id мода: нужен шаблон a-z0-9._- (2–50 символов)")
        val name = obj.optString("name").trim()
        if (name.isEmpty() || name.length > 60) throw ModFormatException("Укажите название мода (до 60 символов)")
        val version = obj.optString("version").trim()
        if (!isValidVersion(version)) throw ModFormatException("Некорректная версия мода: используйте 1.0.0")
        val type = obj.optString("type", "").trim().uppercase()
        if (type !in TYPES) throw ModFormatException("Неизвестный тип мода: укажите один из ${TYPES.joinToString(", ")}")
        val apiVersion = obj.optInt("apiVersion", currentApi)
        if (apiVersion < 1 || apiVersion > currentApi) {
            throw ModFormatException("Мод требует API v$apiVersion, доступна v$currentApi")
        }
        val rawEntry = obj.optString("entry", "scripts/main.lua").trim().removePrefix("./")
        if (!ENTRY_REGEX.matches(rawEntry) || rawEntry.contains("..")) {
            throw ModFormatException("Некорректный entry: путь к Lua-скрипту должен быть в scripts/ и без ..")
        }
        val perms = mutableListOf<String>()
        val permsRaw = obj.optJSONArray("permissions") ?: JSONArray()
        for (i in 0 until permsRaw.length()) {
            val p = permsRaw.optString(i).trim().lowercase()
            if (p.isEmpty()) continue
            if (p !in KNOWN_PERMISSIONS) throw ModFormatException("Неизвестное разрешение: $p")
            if (p !in perms) perms.add(p)
        }
        val deps = mutableListOf<ModDependency>()
        val depsRaw = obj.optJSONArray("dependencies") ?: JSONArray()
        for (i in 0 until depsRaw.length()) {
            val d = depsRaw.opt(i)
            val depId: String
            val depVersion: String?
            when (d) {
                is String -> { depId = d.trim(); depVersion = null }
                is JSONObject -> {
                    depId = d.optString("id").trim()
                    depVersion = d.optString("version").trim().takeIf { it.isNotEmpty() }
                }
                else -> throw ModFormatException("Некорректная зависимость в dependencies")
            }
            if (!isValidId(depId)) throw ModFormatException("Некорректный id зависимости: $depId")
            if (depId == id) throw ModFormatException("Мод не может зависеть от самого себя")
            if (depVersion != null && !isValidVersion(depVersion)) {
                throw ModFormatException("Некорректная версия зависимости $depId: $depVersion")
            }
            if (deps.none { it.id == depId }) deps.add(ModDependency(depId, depVersion))
        }
        val assets = mutableListOf<String>()
        val assetsRaw = obj.optJSONArray("assets") ?: JSONArray()
        for (i in 0 until assetsRaw.length()) {
            val a = assetsRaw.optString(i).trim().removePrefix("./")
            if (a.isEmpty()) continue
            if (!a.startsWith("assets/") || a.contains("..") || a.contains("\\")) {
                throw ModFormatException("Ресурсы мода должны находиться в assets/: $a")
            }
            assets.add(a)
        }
        val settings = mutableListOf<ModSettingSpec>()
        val settingsRaw = obj.optJSONArray("settings") ?: JSONArray()
        for (i in 0 until settingsRaw.length()) {
            val s = settingsRaw.optJSONObject(i) ?: continue
            val key = s.optString("key").trim()
            if (!Regex("^[A-Za-z0-9_.-]{1,40}$").matches(key)) throw ModFormatException("Некорректный ключ настройки: $key")
            val stype = s.optString("type", "string").lowercase()
            if (stype !in setOf("string", "number", "boolean")) throw ModFormatException("Тип настройки $key: string, number или boolean")
            val def: Any? = when (stype) {
                "boolean" -> s.optBoolean("default", false)
                "number" -> if (s.has("default")) s.optDouble("default", 0.0) else 0.0
                else -> s.optString("default", "")
            }
            settings.add(ModSettingSpec(key, stype, def, s.optString("label", key)))
        }
        val minApp = obj.optString("minHighChessVersion", "").trim().takeIf { it.isNotEmpty() }
        if (minApp != null && !isValidVersion(minApp)) {
            throw ModFormatException("Некорректная минимальная версия приложения: $minApp")
        }
        return ModManifest(
            id = id,
            name = name,
            version = version,
            description = obj.optString("description", "").trim().take(500),
            author = obj.optString("author", "").trim().take(80),
            type = type,
            apiVersion = apiVersion,
            minHighChessVersion = minApp,
            entry = rawEntry,
            permissions = perms,
            dependencies = deps,
            assets = assets,
            license = obj.optString("license", "").trim().take(40),
            homepage = obj.optString("homepage", "").trim().take(200),
            settings = settings,
        )
    }

    /** Читает и валидирует .hcmod из байтов; при ошибке бросает ModFormatException. */
    fun readPackage(bytes: ByteArray): ModPackage {
        if (bytes.isEmpty()) throw ModFormatException("Пустой файл мода")
        if (bytes.size > MAX_PACKAGE_BYTES) throw ModFormatException("Пакет больше 8 МБ")
        val files = linkedMapOf<String, ByteArray>()
        var total = 0
        var count = 0
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (entry.isDirectory) continue
                    count++
                    if (count > MAX_FILES) throw ModFormatException("Слишком много файлов в пакете (максимум $MAX_FILES)")
                    var path = entry.name.replace('\\', '/')
                    while (path.startsWith("./")) path = path.substring(2)
                    if (path.isEmpty() || path.startsWith("/") || path.contains("..") || path.contains('\u0000')) {
                        throw ModFormatException("Недопустимый путь в пакете: ${entry.name}")
                    }
                    val rootFile = !path.contains('/')
                    val allowed = (rootFile && path in ALLOWED_ROOT_FILES) || ALLOWED_DIRS.any { path.startsWith(it) }
                    if (!allowed) throw ModFormatException("Недопустимый файл в пакете: $path")
                    if (files.containsKey(path)) throw ModFormatException("Дублирующийся файл в пакете: $path")
                    val out = ByteArrayOutputStream()
                    val buf = ByteArray(8192)
                    var size = 0
                    while (true) {
                        val n = zip.read(buf)
                        if (n <= 0) break
                        size += n
                        total += n
                        if (size > MAX_FILE_BYTES) throw ModFormatException("Файл $path слишком большой")
                        if (total > MAX_UNPACKED_BYTES) throw ModFormatException("Пакет распаковывается больше 16 МБ")
                        out.write(buf, 0, n)
                    }
                    files[path] = out.toByteArray()
                }
            }
        } catch (e: ModFormatException) {
            throw e
        } catch (e: Exception) {
            throw ModFormatException("Не удалось прочитать архив .hcmod: ${e.message ?: "повреждённый файл"}")
        }
        val manifestBytes = files[MANIFEST_NAME] ?: throw ModFormatException("В пакете нет manifest.json")
        if (manifestBytes.size > MAX_ENTRY_BYTES) throw ModFormatException("manifest.json слишком большой")
        val manifest = try {
            parseManifest(JSONObject(manifestBytes.toString(Charsets.UTF_8)), PluginManager.API_VERSION)
        } catch (e: ModFormatException) {
            throw e
        } catch (e: Exception) {
            throw ModFormatException("manifest.json не является корректным JSON: ${e.message}")
        }
        if (!files.containsKey(manifest.entry)) {
            throw ModFormatException("В пакете нет входного скрипта ${manifest.entry}")
        }
        if (files[manifest.entry]!!.size > MAX_ENTRY_BYTES) throw ModFormatException("Входной скрипт слишком большой")
        for (a in manifest.assets) {
            if (!files.containsKey(a) && files.keys.none { it.startsWith("$a/") }) {
                throw ModFormatException("В пакете отсутствует заявленный ресурс $a")
            }
        }
        val configBytes = files["config/default.json"]
        if (configBytes != null) {
            if (configBytes.size > MAX_ENTRY_BYTES) throw ModFormatException("config/default.json слишком большой")
            try {
                JSONObject(configBytes.toString(Charsets.UTF_8))
            } catch (e: Exception) {
                throw ModFormatException("config/default.json не является корректным JSON-объектом")
            }
        }
        val translations = files.filterKeys { it.startsWith("localization/") }
        for ((path, data) in translations) {
            if (!path.endsWith(".json")) throw ModFormatException("Переводы должны быть JSON-файлами: $path")
            try {
                JSONObject(data.toString(Charsets.UTF_8))
            } catch (e: Exception) {
                throw ModFormatException("$path не является корректным JSON-объектом")
            }
        }
        return ModPackage(
            manifest = manifest,
            files = files,
            readme = files["README.md"]?.toString(Charsets.UTF_8)?.take(20000),
            sha256 = sha256(bytes),
            sizeBytes = bytes.size,
        )
    }

    fun sha256(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    /** Человекочитаемое название категории. */
    fun typeLabel(type: String): String = when (type.uppercase()) {
        "VISUAL" -> "Оформление"
        "AUDIO" -> "Звуки"
        "UI" -> "Интерфейс"
        "ENGINE" -> "Движок"
        "ANALYSIS" -> "Анализ"
        "TRAINING" -> "Обучение"
        "DATABASE" -> "База данных"
        "GAMEPLAY" -> "Игровой процесс"
        "INTEGRATION" -> "Интеграции"
        else -> "Скрипт"
    }
}

/** Разобранный пакет .hcmod, готовый к атомарной установке. */
data class ModPackage(
    val manifest: ModManifest,
    val files: Map<String, ByteArray>,
    val readme: String?,
    val sha256: String,
    val sizeBytes: Int,
)

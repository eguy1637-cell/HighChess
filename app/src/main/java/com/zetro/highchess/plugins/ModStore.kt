package com.zetro.highchess.plugins

import android.content.Context
import com.zetro.highchess.core.Prefs
import com.zetro.highchess.net.LichessApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.json.JSONObject

data class StoreMod(
    val id: String,
    val name: String,
    val version: String,
    val type: String,
    val description: String,
    val summary: String,
    val author: String,
    val license: String,
    val apiVersion: Int,
    val minHighChessVersion: String?,
    val permissions: List<String>,
    val dependencies: List<String>,
    val file: String,
    val sha256: String,
    val size: Long,
    val homepage: String,
    val installedVersion: String? = null,
    val installed: Boolean = false,
) {
    val canUpdate: Boolean get() = installed && installedVersion != null && ModFormat.compareVersions(version, installedVersion) > 0
}

data class StoreUiState(
    val loading: Boolean = false,
    val mods: List<StoreMod> = emptyList(),
    val error: String? = null,
    val source: String = "bundled",
    val busyId: String? = null,
    val notice: String? = null,
    val storeUrl: String = "",
)

/**
 * Клиент HighChess Mod Store: получает каталог (сеть или встроенная копия),
 * скачивает пакеты .hcmod, проверяет SHA-256 и устанавливает их через ModManager.
 */
class ModStoreController(
    context: Context,
    private val prefs: Prefs,
    private val api: LichessApi,
    private val mods: PluginManager,
    private val scope: CoroutineScope,
) {
    private val appContext = context.applicationContext
    val state = MutableStateFlow(StoreUiState(storeUrl = prefs.storeUrl))
    private var baseUrl: String = "bundled:"

    init {
        refresh()
    }

    fun clearNotice() {
        state.update { it.copy(notice = null) }
    }

    fun refresh() {
        if (state.value.loading) return
        state.update { it.copy(loading = true, error = null, storeUrl = prefs.storeUrl) }
        scope.launch(Dispatchers.IO) {
            val url = prefs.storeUrl.trim()
            var loadedOnline = false
            var errorText: String? = null
            val onlineBytes = if (url.isNotBlank()) api.download(url, 512 * 1024) else null
            if (onlineBytes != null) {
                val parsed = runCatching { parseCatalog(onlineBytes.toString(Charsets.UTF_8)) }.getOrNull()
                if (parsed != null) {
                    val base = url.substringBefore('?').substringBeforeLast('/', "")
                    baseUrl = if (base.isNotBlank()) "$base/" else ""
                    state.update { it.copy(mods = mergeInstalled(parsed), source = "online", loading = false, error = null) }
                    loadedOnline = true
                } else {
                    errorText = "Каталог магазина повреждён"
                }
            } else if (url.isNotBlank()) {
                errorText = "Нет связи с магазином — показан встроенный каталог"
            }
            if (!loadedOnline) {
                val bundled = runCatching {
                    appContext.assets.open("store/catalog.json").bufferedReader().use { it.readText() }
                }.getOrNull()
                val parsed = bundled?.let { runCatching { parseCatalog(it) }.getOrNull() }
                baseUrl = "bundled:"
                if (parsed != null) {
                    state.update { it.copy(mods = mergeInstalled(parsed), source = "bundled", loading = false, error = errorText) }
                } else {
                    state.update { it.copy(mods = emptyList(), source = "bundled", loading = false, error = errorText ?: "Каталог магазина недоступен") }
                }
            }
        }
    }

    private fun mergeInstalled(list: List<StoreMod>): List<StoreMod> {
        val installedById = mods.infos.value.associateBy { it.id }
        return list.map { m ->
            val inst = installedById[m.id]
            m.copy(installedVersion = inst?.version, installed = inst != null)
        }
    }

    private fun parseCatalog(raw: String): List<StoreMod>? {
        val root = JSONObject(raw)
        if (root.optInt("schema", 0) != 1) return null
        val arr = root.optJSONArray("mods") ?: return null
        val out = mutableListOf<StoreMod>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val id = o.optString("id").trim()
            val version = o.optString("version").trim()
            val file = o.optString("file").trim()
            val sha = o.optString("sha256").trim().lowercase()
            val type = o.optString("type", "UI").trim().uppercase()
            if (!ModFormat.isValidId(id) || !ModFormat.isValidVersion(version)) continue
            if (type !in ModFormat.TYPES) continue
            if (file.isEmpty() || file.startsWith("/") || file.contains("..") || file.contains("://")) continue
            if (!Regex("^[0-9a-f]{64}$").matches(sha)) continue
            val perms = mutableListOf<String>()
            o.optJSONArray("permissions")?.let { pa ->
                for (k in 0 until pa.length()) {
                    val p = pa.optString(k).trim().lowercase()
                    if (p in ModFormat.KNOWN_PERMISSIONS) perms.add(p)
                }
            }
            val deps = mutableListOf<String>()
            o.optJSONArray("dependencies")?.let { da ->
                for (k in 0 until da.length()) {
                    val d = da.optString(k).trim()
                    if (ModFormat.isValidId(d)) deps.add(d)
                }
            }
            out.add(
                StoreMod(
                    id = id,
                    name = o.optString("name", id).trim().ifBlank { id },
                    version = version,
                    type = type,
                    description = o.optString("description", "").trim(),
                    summary = o.optString("summary", "").trim(),
                    author = o.optString("author", "").trim(),
                    license = o.optString("license", "").trim(),
                    apiVersion = o.optInt("apiVersion", 2),
                    minHighChessVersion = o.optString("minHighChessVersion", "").trim().takeIf { it.isNotEmpty() },
                    permissions = perms,
                    dependencies = deps,
                    file = file,
                    sha256 = sha,
                    size = o.optLong("size", 0L),
                    homepage = o.optString("homepage", "").trim(),
                ),
            )
        }
        return out.sortedWith(compareBy({ it.name.lowercase() }, { it.id }))
    }

    private fun readPackageBytes(mod: StoreMod): ByteArray? {
        if (baseUrl == "bundled:") {
            return runCatching {
                appContext.assets.open("store/${mod.file}").use { it.readBytes() }
            }.getOrNull()
        }
        val resolved = baseUrl + mod.file
        val remote = api.download(resolved, ModFormat.MAX_PACKAGE_BYTES + 1)
        if (remote != null && remote.size <= ModFormat.MAX_PACKAGE_BYTES) return remote
        // Если сети нет, пробуем встроенную копию пакета.
        return runCatching {
            appContext.assets.open("store/${mod.file}").use { it.readBytes() }
        }.getOrNull()
    }

    /** Скачивает и устанавливает мод, предварительно установив зависимости из каталога. */
    fun install(mod: StoreMod) {
        if (state.value.busyId != null) return
        state.update { it.copy(busyId = mod.id, notice = null) }
        scope.launch(Dispatchers.IO) {
            val err = installWithDependencies(mod, mutableSetOf())
            state.update { st ->
                val message = when {
                    err != null -> "Не удалось установить ${mod.name}: $err"
                    else -> "Мод установлен: ${mod.name}"
                }
                st.copy(
                    notice = message,
                    busyId = null,
                    mods = if (err == null) {
                        val installedById = mods.infos.value.associateBy { it.id }
                        st.mods.map { m ->
                            val inst = installedById[m.id]
                            m.copy(installedVersion = inst?.version, installed = inst != null)
                        }
                    } else st.mods,
                )
            }
        }
    }

    private fun installWithDependencies(mod: StoreMod, seen: MutableSet<String>): String? {
        if (!seen.add(mod.id)) return "циклическая зависимость ${mod.id}"
        val installed = mods.infos.value.firstOrNull { it.id == mod.id }
        if (installed != null && ModFormat.compareVersions(installed.version, mod.version) >= 0) return null
        for (depId in mod.dependencies) {
            val depInstalled = mods.infos.value.any { it.id == depId }
            if (depInstalled) continue
            val dep = state.value.mods.firstOrNull { it.id == depId }
                ?: return "зависимость $depId отсутствует в каталоге"
            val depErr = installWithDependencies(dep, seen)
            if (depErr != null) return depErr
        }
        val bytes = readPackageBytes(mod) ?: return "не удалось скачать пакет"
        if (bytes.size > ModFormat.MAX_PACKAGE_BYTES) return "пакет больше 8 МБ"
        val actual = ModFormat.sha256(bytes)
        if (!actual.equals(mod.sha256, ignoreCase = true)) {
            return "SHA-256 не совпадает (ожидалось ${mod.sha256.take(12)}…, получено ${actual.take(12)}…)"
        }
        return mods.installPackage(bytes, "store", mod.sha256)
    }
}

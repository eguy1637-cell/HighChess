package com.zetro.highchess.history

import android.content.Context
import com.zetro.highchess.core.ChessUtil
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID

data class GameRecord(
    val id: String = UUID.randomUUID().toString(),
    val pgn: String,
    val white: String,
    val black: String,
    val result: String,
    val status: String = "",
    val source: String = "local",
    val dateMs: Long = System.currentTimeMillis(),
    val moves: List<String> = emptyList(),
    val initialFen: String = ChessUtil.START_FEN,
    val myColor: String? = null,
    val favorite: Boolean = false,
    val timeControl: String = "",
    val engineLevel: Int? = null,
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("pgn", pgn)
        put("white", white)
        put("black", black)
        put("result", result)
        put("status", status)
        put("source", source)
        put("dateMs", dateMs)
        put("moves", JSONArray(moves))
        put("initialFen", initialFen)
        put("myColor", myColor ?: JSONObject.NULL)
        put("favorite", favorite)
        put("timeControl", timeControl)
        put("engineLevel", engineLevel ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(o: JSONObject): GameRecord {
            val arr = o.optJSONArray("moves") ?: JSONArray()
            val moves = (0 until arr.length()).mapNotNull { i -> arr.optString(i).takeIf { it.isNotBlank() } }
            return GameRecord(
                id = o.optString("id").ifBlank { UUID.randomUUID().toString() },
                pgn = o.optString("pgn"),
                white = o.optString("white"),
                black = o.optString("black"),
                result = o.optString("result", "*"),
                status = o.optString("status"),
                source = o.optString("source", "local"),
                dateMs = o.optLong("dateMs", System.currentTimeMillis()),
                moves = moves,
                initialFen = o.optString("initialFen").ifBlank { ChessUtil.START_FEN },
                myColor = if (o.isNull("myColor")) null else o.optString("myColor").takeIf { it.isNotBlank() },
                favorite = o.optBoolean("favorite", false),
                timeControl = o.optString("timeControl"),
                engineLevel = if (o.isNull("engineLevel")) null else o.optInt("engineLevel"),
            )
        }
    }
}

/** Локальная библиотека партий (история, избранное, импортированные PGN). */
class HistoryStore(context: Context) {
    private val file = File(context.applicationContext.filesDir, "history.json")
    private val _records = MutableStateFlow<List<GameRecord>>(emptyList())
    val records: StateFlow<List<GameRecord>> = _records.asStateFlow()

    init {
        load()
    }

    @Synchronized
    private fun load() {
        if (!file.exists()) return
        try {
            val arr = JSONArray(file.readText())
            val list = ArrayList<GameRecord>(arr.length())
            for (i in 0 until arr.length()) {
                val o = arr.optJSONObject(i) ?: continue
                list += GameRecord.fromJson(o)
            }
            _records.value = list.sortedByDescending { it.dateMs }
        } catch (e: Exception) {
            _records.value = emptyList()
        }
    }

    @Synchronized
    private fun persist() {
        try {
            val arr = JSONArray()
            _records.value.forEach { arr.put(it.toJson()) }
            file.writeText(arr.toString())
        } catch (e: Exception) {
            // ошибка записи не должна ронять приложение
        }
    }

    fun add(record: GameRecord): GameRecord {
        synchronized(this) {
            val list = (_records.value.filterNot { it.id == record.id } + record)
                .sortedByDescending { it.dateMs }
                .take(MAX_RECORDS)
            _records.value = list
            persist()
        }
        return record
    }

    fun remove(id: String) {
        synchronized(this) {
            _records.value = _records.value.filterNot { it.id == id }
            persist()
        }
    }

    fun toggleFavorite(id: String) {
        synchronized(this) {
            _records.value = _records.value.map { if (it.id == id) it.copy(favorite = !it.favorite) else it }
            persist()
        }
    }

    fun clear(keepFavorites: Boolean = true) {
        synchronized(this) {
            _records.value = if (keepFavorites) _records.value.filter { it.favorite } else emptyList()
            persist()
        }
    }

    fun byId(id: String): GameRecord? = _records.value.firstOrNull { it.id == id }

    /** Импорт PGN из текста; null, если PGN не удалось разобрать. */
    suspend fun importPgn(text: String): GameRecord? = withContext(Dispatchers.Default) {
        val parsed = ChessUtil.parsePgn(text) ?: return@withContext null
        if (parsed.moves.isEmpty()) return@withContext null
        val date = System.currentTimeMillis()
        val pgn = if (text.contains("[Event ")) text.trim() + "\n" else ChessUtil.pgn(
            initialFen = parsed.initialFen,
            ucis = parsed.moves,
            white = parsed.white.ifBlank { "Белые" },
            black = parsed.black.ifBlank { "Чёрные" },
            result = parsed.result,
            event = parsed.event.ifBlank { "Импорт" },
            timeControl = parsed.timeControl.ifBlank { "-" },
            dateMs = date,
        )
        val rec = GameRecord(
            pgn = pgn,
            white = parsed.white.ifBlank { "Белые" },
            black = parsed.black.ifBlank { "Чёрные" },
            result = parsed.result,
            status = "import",
            source = "import",
            dateMs = date,
            moves = parsed.moves,
            initialFen = parsed.initialFen,
            timeControl = parsed.timeControl,
        )
        add(rec)
    }

    companion object {
        private const val MAX_RECORDS = 300
    }
}

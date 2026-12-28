package com.zetro.highchess.engine

import android.content.Context
import android.util.Log
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.BufferedReader
import java.io.BufferedWriter
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentHashMap

/**
 * Настоящий движок Stockfish через UCI-протокол (дочерний процесс).
 * Бинарник libstockfish.so (arm64-v8a) поставляется в APK как native lib.
 * Все операции ввода-вывода идут вне главного потока; процесс можно остановить и перезапустить.
 */
class StockfishEngine(private val context: Context) : ChessEngine {
    override val id = "stockfish"
    override val displayName = "Stockfish 19"

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val startMutex = Mutex()
    private val searchMutex = Mutex()
    private val writeLock = Any()

    private var process: Process? = null
    private var writer: BufferedWriter? = null
    private var readerJob: Job? = null

    @Volatile private var pending: CompletableDeferred<EngineSearchResult>? = null
    @Volatile private var onLineCb: ((EngineLine) -> Unit)? = null
    @Volatile private var uciDeferred: CompletableDeferred<Unit>? = null
    @Volatile private var readyDeferred: CompletableDeferred<Unit>? = null
    private val currentLines = ConcurrentHashMap<Int, EngineLine>()
    @Volatile private var currentDepth = 0

    private val _status = MutableStateFlow("idle")
    override val status: StateFlow<String> = _status.asStateFlow()

    private val binary: File? by lazy { locateBinary()?.also { runCatching { it.setExecutable(true, false) } } }

    override val available: Boolean get() = binary != null

    private fun locateBinary(): File? {
        val candidates = mutableListOf<File>()
        context.applicationInfo.nativeLibraryDir?.let { dir ->
            candidates += File(dir, "libstockfish.so")
        }
        candidates += File(context.filesDir, "engine/libstockfish.so")
        candidates += File(context.filesDir, "engine/stockfish")
        return candidates.firstOrNull { it.isFile && it.length() > 100_000 }
    }

    private fun send(cmd: String) {
        val w = writer ?: return
        synchronized(writeLock) {
            try {
                w.write(cmd)
                w.newLine()
                w.flush()
            } catch (e: Exception) {
                Log.w(TAG, "UCI write failed: ${e.message}")
            }
        }
    }

    override suspend fun start(): Boolean = startMutex.withLock {
        if (process?.isAlive == true && writer != null) return@withLock true
        val bin = binary
        if (bin == null) {
            _status.value = "error:движок не встроен"
            return@withLock false
        }
        _status.value = "starting"
        try {
            val pb = ProcessBuilder(bin.absolutePath)
            pb.redirectErrorStream(true)
            pb.directory(context.filesDir)
            context.applicationInfo.nativeLibraryDir?.let { pb.environment()["LD_LIBRARY_PATH"] = it }
            val p = pb.start()
            process = p
            writer = BufferedWriter(OutputStreamWriter(p.outputStream, Charsets.UTF_8))
            val uciOk = CompletableDeferred<Unit>()
            uciDeferred = uciOk
            readerJob = scope.launch { readLoop(p) }
            send("uci")
            val ok = withTimeoutOrNull(12_000) { uciOk.await() } != null
            if (!ok) {
                _status.value = "error:нет ответа uciok"
                destroyProcess()
                return@withLock false
            }
            // Базовые безопасные параметры; конкретные значения задаёт configure().
            send("setoption name Threads value 1")
            send("setoption name Hash value 16")
            send("setoption name Skill Level value 20")
            send("setoption name MultiPV value 1")
            val ready = CompletableDeferred<Unit>()
            readyDeferred = ready
            send("isready")
            val rok = withTimeoutOrNull(8_000) { ready.await() } != null
            if (!rok) {
                _status.value = "error:нет ответа readyok"
                destroyProcess()
                return@withLock false
            }
            _status.value = "ready"
            true
        } catch (e: Exception) {
            _status.value = "error:${e.message ?: "запуск не удался"}"
            destroyProcess()
            false
        }
    }

    private fun destroyProcess() {
        val p = process
        process = null
        writer = null
        pending?.complete(EngineSearchResult(null, error = "engine stopped"))
        pending = null
        onLineCb = null
        uciDeferred?.cancel()
        readyDeferred?.cancel()
        readerJob?.cancel()
        readerJob = null
        runCatching { if (p != null && p.isAlive) p.destroy() }
    }

    private fun readLoop(p: Process) {
        try {
            BufferedReader(InputStreamReader(p.inputStream, Charsets.UTF_8)).use { r ->
                while (true) {
                    val line = r.readLine() ?: break
                    handleLine(line)
                }
            }
        } catch (e: Exception) {
            // поток закрыт
        }
        if (process === p) {
            // Процесс завершился неожиданно
            process = null
            writer = null
            pending?.complete(EngineSearchResult(null, error = "движок остановлен"))
            pending = null
            onLineCb = null
            uciDeferred?.cancel()
            readyDeferred?.cancel()
            if (_status.value == "thinking" || _status.value == "ready") _status.value = "stopped"
        }
    }

    private fun handleLine(raw: String) {
        val line = raw.trim()
        when {
            line == "uciok" -> uciDeferred?.complete(Unit)
            line == "readyok" -> readyDeferred?.complete(Unit)
            line.startsWith("info ") -> {
                val parsed = parseInfo(line) ?: return
                currentLines[parsed.multipv] = parsed
                if (parsed.depth > currentDepth) currentDepth = parsed.depth
                onLineCb?.invoke(parsed)
            }
            line.startsWith("bestmove") -> {
                val parts = line.split(Regex("\\s+"))
                val best = parts.getOrNull(1)?.takeIf { it.isNotBlank() && it != "(none)" && it != "0000" }
                val ponder = parts.indexOf("ponder").takeIf { it > 0 }?.let { parts.getOrNull(it + 1) }
                val lines = currentLines.values.sortedBy { it.multipv }
                val res = EngineSearchResult(best, ponder, lines, currentDepth)
                val d = pending
                pending = null
                onLineCb = null
                if (_status.value == "thinking") _status.value = "ready"
                d?.complete(res)
            }
        }
    }

    private fun parseInfo(line: String): EngineLine? {
        val t = line.split(Regex("\\s+"))
        var depth = 0
        var seldepth = 0
        var multipv = 1
        var cp: Int? = null
        var mate: Int? = null
        var bound = false
        var nodes = 0L
        var nps = 0L
        var timeMs = 0L
        var i = 1
        while (i < t.size) {
            when (t[i]) {
                "depth" -> { depth = t.getOrNull(i + 1)?.toIntOrNull() ?: depth; i += 2 }
                "seldepth" -> { seldepth = t.getOrNull(i + 1)?.toIntOrNull() ?: seldepth; i += 2 }
                "multipv" -> { multipv = t.getOrNull(i + 1)?.toIntOrNull() ?: multipv; i += 2 }
                "score" -> {
                    when (t.getOrNull(i + 1)) {
                        "cp" -> { cp = t.getOrNull(i + 2)?.toIntOrNull(); i += 3 }
                        "mate" -> { mate = t.getOrNull(i + 2)?.toIntOrNull(); i += 3 }
                        else -> i += 2
                    }
                    while (i < t.size && (t[i] == "lowerbound" || t[i] == "upperbound")) {
                        bound = true
                        i++
                    }
                }
                "nodes" -> { nodes = t.getOrNull(i + 1)?.toLongOrNull() ?: nodes; i += 2 }
                "nps" -> { nps = t.getOrNull(i + 1)?.toLongOrNull() ?: nps; i += 2 }
                "time" -> { timeMs = t.getOrNull(i + 1)?.toLongOrNull() ?: timeMs; i += 2 }
                "pv" -> {
                    val pv = t.subList(i + 1, t.size).map { it.lowercase() }.filter { it.length >= 4 && it[0] in 'a'..'h' }
                    if (pv.isEmpty()) return null
                    return EngineLine(multipv, depth, seldepth, cp, mate, bound, nodes, nps, timeMs, pv)
                }
                else -> i++
            }
        }
        return null
    }

    override suspend fun configure(threads: Int, hashMb: Int, skill: Int) {
        if (!start()) return
        send("setoption name Threads value ${threads.coerceIn(1, 8)}")
        send("setoption name Hash value ${hashMb.coerceIn(16, 512)}")
        send("setoption name Skill Level value ${skill.coerceIn(0, 20)}")
    }

    override suspend fun newGame() {
        if (process?.isAlive != true) return
        val ready = CompletableDeferred<Unit>()
        readyDeferred = ready
        send("ucinewgame")
        send("isready")
        withTimeoutOrNull(5_000) { ready.await() }
    }

    override suspend fun search(
        fen: String,
        moves: List<String>,
        depth: Int,
        multiPv: Int,
        movetimeMs: Long,
        skill: Int?,
        onLine: (EngineLine) -> Unit,
    ): EngineSearchResult = searchMutex.withLock {
        if (!start()) return@withLock EngineSearchResult(null, error = "движок недоступен")
        val deferred = CompletableDeferred<EngineSearchResult>()
        currentLines.clear()
        currentDepth = 0
        pending = deferred
        onLineCb = onLine
        _status.value = "thinking"
        send("setoption name MultiPV value ${multiPv.coerceIn(1, 5)}")
        if (skill != null) send("setoption name Skill Level value ${skill.coerceIn(0, 20)}")
        val pos = buildString {
            append("position fen ").append(fen)
            if (moves.isNotEmpty()) append(" moves ").append(moves.joinToString(" "))
        }
        send(pos)
        val go = buildString {
            append("go")
            if (movetimeMs > 0) append(" movetime ").append(movetimeMs)
            if (depth > 0) append(" depth ").append(depth)
            if (movetimeMs <= 0 && depth <= 0) append(" depth 12")
        }
        send(go)
        try {
            deferred.await()
        } catch (e: CancellationException) {
            send("stop")
            var finished = false
            withContext(NonCancellable) {
                finished = withTimeoutOrNull(2_000) { deferred.await(); true } ?: false
            }
            if (!finished) {
                // Движок не ответил на stop — перезапускаем процесс, чтобы не получить чужой bestmove.
                withContext(NonCancellable) { startMutex.withLock { destroyProcess() } }
            }
            throw e
        } finally {
            if (pending === deferred) pending = null
            if (onLineCb === onLine) onLineCb = null
            if (_status.value == "thinking") _status.value = "ready"
        }
    }

    override fun stop() {
        if (_status.value == "thinking") send("stop")
    }

    override suspend fun quit() = withContext(Dispatchers.IO) {
        val p = process
        if (p != null && p.isAlive) {
            stop()
            send("quit")
            val exited = withTimeoutOrNull(1_000) {
                while (p.isAlive) kotlinx.coroutines.delay(25)
                true
            } != null
            if (!exited) runCatching { p.destroy() }
        }
        process = null
        writer = null
        readerJob?.cancel()
        readerJob = null
        pending?.complete(EngineSearchResult(null, error = "движок остановлен"))
        pending = null
        onLineCb = null
        _status.value = "idle"
    }

    companion object {
        private const val TAG = "HighChess.Engine"
    }
}

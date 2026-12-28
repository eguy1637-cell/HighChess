package com.zetro.highchess.core

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import com.zetro.highchess.R

/** Звуковые эффекты шахматной партии (синтезированные WAV в res/raw). */
enum class Sfx(val res: Int) {
    Move(R.raw.sfx_move),
    Capture(R.raw.sfx_capture),
    Castle(R.raw.sfx_castle),
    Check(R.raw.sfx_check),
    End(R.raw.sfx_end),
    Promote(R.raw.sfx_promote),
}

class SoundPlayer(context: Context) {
    private val appContext = context.applicationContext
    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(4)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build(),
        )
        .build()
    private val ids = mutableMapOf<Sfx, Int>()
    private val loaded = mutableSetOf<Int>()

    init {
        pool.setOnLoadCompleteListener { _, sampleId, status ->
            if (status == 0) synchronized(loaded) { loaded.add(sampleId) }
        }
        for (s in Sfx.values()) ids[s] = pool.load(appContext, s.res, 1)
    }

    fun play(sfx: Sfx, volume: Float) {
        if (volume <= 0.001f) return
        val id = ids[sfx] ?: return
        val ok = synchronized(loaded) { loaded.contains(id) }
        if (!ok) return
        val v = volume.coerceIn(0f, 1f)
        pool.play(id, v, v, 1, 0, 1f)
    }

    fun release() {
        runCatching { pool.release() }
    }

    /** Подбирает звук для только что сыгранного хода. */
    fun forMove(move: LocalMoveSound, volume: Float) {
        val sfx = when {
            move.isEnd -> Sfx.End
            move.isCheck -> Sfx.Check
            move.isCastle -> Sfx.Castle
            move.isPromotion -> Sfx.Promote
            move.isCapture -> Sfx.Capture
            else -> Sfx.Move
        }
        play(sfx, volume)
    }
}

data class LocalMoveSound(
    val isCapture: Boolean = false,
    val isCastle: Boolean = false,
    val isPromotion: Boolean = false,
    val isCheck: Boolean = false,
    val isEnd: Boolean = false,
)

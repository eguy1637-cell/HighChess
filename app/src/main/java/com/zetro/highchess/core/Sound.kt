package com.zetro.highchess.core

import android.content.Context
import android.media.AudioManager

object Sound {
    fun move(context: Context) {
        try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.playSoundEffect(AudioManager.FX_KEY_CLICK, 0.35f)
        } catch (e: Exception) {
            // звук недоступен — игнорируем
        }
    }
}

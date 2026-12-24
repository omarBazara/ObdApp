package com.example.obdapp.ui

import android.content.Context
import android.speech.tts.TextToSpeech
import java.util.Locale

class VoiceAlertManager(context: Context) {
    private var lastSpokenAt = 0L
    private var tts: TextToSpeech? = null

    init {
        tts = TextToSpeech(context.applicationContext) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale("ar")
        }
    }

    fun speakIfReady(message: String, cooldownMs: Long = 10_000L) {
        val now = System.currentTimeMillis()
        if (now - lastSpokenAt < cooldownMs) return
        lastSpokenAt = now
        tts?.speak(message, TextToSpeech.QUEUE_FLUSH, null, "obd_alert")
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
    }
}

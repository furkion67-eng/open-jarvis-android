package com.openjarvis.voice

import android.content.Context
import android.os.Handler
import android.os.Looper
import java.util.concurrent.ConcurrentHashMap
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale
import java.util.UUID

class AndroidTTSEngine(private val context: Context) {

    private var tts: TextToSpeech? = null
    private var isReady = false
    private var speechRate = 0.96f
    private var pitch = 1.0f
    private val callbacks = ConcurrentHashMap<String, () -> Unit>()

    init {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                isReady = true
                val turkish = Locale.forLanguageTag("tr-TR")
                val languageResult = tts?.setLanguage(turkish) ?: TextToSpeech.LANG_NOT_SUPPORTED
                if (languageResult == TextToSpeech.LANG_MISSING_DATA || languageResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                    isReady = false
                }
                tts?.voices?.filter { it.locale.language.equals("tr", ignoreCase = true) }
                    ?.maxByOrNull { voice -> (if ("network" !in voice.features) 100 else 0) + voice.quality }
                    ?.let { tts?.voice = it }
                tts?.setSpeechRate(speechRate)
                tts?.setPitch(pitch)
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {}
                    override fun onDone(utteranceId: String?) {
                        utteranceId?.let { id -> callbacks.remove(id)?.let { cb -> Handler(Looper.getMainLooper()).post { cb() } } }
                    }
                    override fun onError(utteranceId: String?) {
                        utteranceId?.let { id -> callbacks.remove(id)?.let { cb -> Handler(Looper.getMainLooper()).post { cb() } } }
                    }
                })
            }
        }
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        if (!isReady) {
            onDone?.invoke()
            return
        }

        val clean = text
            .replace(Regex("\\[\\{.*?\\}\\]"), "")
            .replace(Regex("[\\[\\]{}\":]"), " ")
            .trim()
        
        if (clean.isBlank()) return
        
        val utteranceId = "jarvis_" + UUID.randomUUID().toString()
        if (onDone != null) callbacks[utteranceId] = onDone
        val result = tts?.speak(clean, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
        if (result == TextToSpeech.ERROR && onDone != null) {
            callbacks.remove(utteranceId)
            Handler(Looper.getMainLooper()).post { onDone() }
        }
    }

    fun speakQueued(text: String) {
        if (!isReady) return

        val clean = text
            .replace(Regex("\\[\\{.*?\\}\\]"), "")
            .replace(Regex("[\\[\\]{}\":]"), " ")
            .trim()
        
        if (clean.isBlank()) return
        
        val utteranceId = "jarvis_${UUID.randomUUID()}"
        tts?.speak(clean, TextToSpeech.QUEUE_ADD, null, utteranceId)
    }

    fun stop() {
        tts?.stop()
        callbacks.clear()
    }

    fun setSpeechRate(rate: Float) {
        speechRate = rate.coerceIn(0.5f, 2.0f)
        tts?.setSpeechRate(speechRate)
    }

    fun setPitch(pitchValue: Float) {
        pitch = pitchValue.coerceIn(0.5f, 2.0f)
        tts?.setPitch(pitch)
    }

    fun getSpeechRate(): Float = speechRate
    fun getPitch(): Float = pitch

    fun isSpeaking(): Boolean = tts?.isSpeaking ?: false

    fun release() {
        tts?.stop()
        callbacks.clear()
        tts?.shutdown()
        tts = null
    }
}
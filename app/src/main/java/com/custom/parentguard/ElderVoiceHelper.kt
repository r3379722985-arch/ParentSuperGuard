package com.custom.parentguard

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * 离线中文语音播报 v7.5（零联网、零权限、零震动）：
 * - 通过 UtteranceProgressListener 播完即释放，附 12 秒安全兜底防泄漏；
 * - 连续触发时自动停止上一次未结束的 TTS 实例，防止重叠串音。
 */
object ElderVoiceHelper {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTts: TextToSpeech? = null
    private var fallbackShutdownRunnable: Runnable? = null

    fun speakIfEnabled(context: Context, message: String) {
        if (!GuardStore.config.value.voiceAnnounceOnFinish) return
        speakNow(context, message)
    }

    private fun releaseActiveTts() {
        fallbackShutdownRunnable?.let { mainHandler.removeCallbacks(it) }
        fallbackShutdownRunnable = null
        val prev = activeTts
        activeTts = null
        if (prev != null) {
            try { prev.stop() } catch (_: Exception) {}
            try { prev.shutdown() } catch (_: Exception) {}
        }
    }

    fun speakNow(context: Context, message: String) {
        val appCtx = context.applicationContext ?: context
        mainHandler.post {
            releaseActiveTts()
            var created: TextToSpeech? = null
            try {
                created = TextToSpeech(appCtx) { status ->
                    val tts = created ?: return@TextToSpeech
                    if (tts !== activeTts) {
                        try { tts.shutdown() } catch (_: Exception) {}
                        return@TextToSpeech
                    }
                    if (status == TextToSpeech.SUCCESS) {
                        try {
                            tts.language = Locale.CHINA
                            tts.setSpeechRate(0.92f)
                            tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                                override fun onStart(utteranceId: String?) = Unit
                                override fun onDone(utteranceId: String?) {
                                    mainHandler.post { if (activeTts === tts) releaseActiveTts() }
                                }
                                @Deprecated("Deprecated in Java")
                                override fun onError(utteranceId: String?) {
                                    mainHandler.post { if (activeTts === tts) releaseActiveTts() }
                                }
                                override fun onError(utteranceId: String?, errorCode: Int) {
                                    mainHandler.post { if (activeTts === tts) releaseActiveTts() }
                                }
                            })
                            tts.speak(message, TextToSpeech.QUEUE_FLUSH, null, "psg_voice_done")
                            val r = Runnable {
                                if (activeTts === tts) releaseActiveTts()
                            }
                            fallbackShutdownRunnable = r
                            mainHandler.postDelayed(r, 12_000L)
                        } catch (_: Exception) {
                            releaseActiveTts()
                        }
                    } else {
                        releaseActiveTts()
                    }
                }
                activeTts = created
            } catch (_: Exception) {
                try { created?.shutdown() } catch (_: Exception) {}
                activeTts = null
            }
        }
    }
}

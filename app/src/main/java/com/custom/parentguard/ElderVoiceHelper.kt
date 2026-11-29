package com.custom.parentguard

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.Locale

/**
 * 离线中文语音播报（零联网、零权限、零震动）：
 * - [F5/N3] 通过 holder + mainHandler.post 将播报文本与当前 TTS 实例一并传给 onTtsReady，
 *   既避免同步构造回调自引用为 null，又彻底消除并发调用共享字段串音；
 * - [F6] 校验 setLanguage(Locale.CHINA) 返回值，缺少离线中文语音包时友好提示一次；
 * - 播完通过 UtteranceProgressListener 自动释放资源，附 12 秒安全兜底。
 */
object ElderVoiceHelper {

    private val mainHandler = Handler(Looper.getMainLooper())
    private var activeTts: TextToSpeech? = null
    private var fallbackShutdownRunnable: Runnable? = null
    @Volatile
    private var missingChineseWarned: Boolean = false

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

    private fun onTtsReady(status: Int, tts: TextToSpeech, message: String) {
        if (activeTts !== tts) {
            try { tts.shutdown() } catch (_: Exception) {}
            return
        }
        if (status != TextToSpeech.SUCCESS) {
            releaseActiveTts()
            return
        }
        try {
            val lang = tts.setLanguage(Locale.CHINA)
            if (lang == TextToSpeech.LANG_MISSING_DATA || lang == TextToSpeech.LANG_NOT_SUPPORTED) {
                releaseActiveTts()
                if (!missingChineseWarned) {
                    missingChineseWarned = true
                    GuardStore.postBanner("这台手机没有离线中文语音包，语音播报暂时用不了（可在系统设置→无障碍→文字转语音里安装）。", clearCleanSummary = false)
                }
                return
            }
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
    }

    fun speakNow(context: Context, message: String) {
        val appCtx = context.applicationContext ?: context
        mainHandler.post {
            releaseActiveTts()
            val holder = arrayOfNulls<TextToSpeech>(1)
            try {
                val tts = TextToSpeech(appCtx) { status ->
                    // 先 post 到下一轮主线程，再读取 holder[0]，保证即使构造器内同步回调也能拿到有效实例
                    mainHandler.post {
                        val self = holder[0] ?: return@post
                        onTtsReady(status, self, message)
                    }
                }
                holder[0] = tts
                activeTts = tts
            } catch (_: Exception) {
                releaseActiveTts()
            }
        }
    }
}

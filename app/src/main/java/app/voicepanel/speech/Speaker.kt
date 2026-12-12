package app.voicepanel.speech

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import java.util.Locale
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.coroutines.resume

/** Text-to-speech with a suspending [say] that returns when speaking is finished. */
class Speaker(context: Context) {
    private val ready = CompletableDeferred<Boolean>()
    private val waiting = ConcurrentHashMap<String, (Unit) -> Unit>()

    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready.complete(status == TextToSpeech.SUCCESS)
    }

    init {
        tts.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {}
            override fun onDone(utteranceId: String?) { finish(utteranceId) }
            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) { finish(utteranceId) }
            override fun onError(utteranceId: String?, errorCode: Int) { finish(utteranceId) }
            override fun onStop(utteranceId: String?, interrupted: Boolean) { finish(utteranceId) }
        })
    }

    private fun finish(id: String?) { id?.let { waiting.remove(it)?.invoke(Unit) } }

    fun setLanguage(tag: String) {
        tts.setLanguage(Locale.forLanguageTag(tag))
    }

    var rate: Float = 1.0f
        set(value) { field = value; tts.setSpeechRate(value) }

    /** Speak [text] (interrupting anything else) and suspend until done. */
    suspend fun say(text: String) {
        if (text.isBlank() || !ready.await()) return
        val id = UUID.randomUUID().toString()
        suspendCancellableCoroutine { cont ->
            waiting[id] = { if (cont.isActive) cont.resume(Unit) }
            cont.invokeOnCancellation { waiting.remove(id); tts.stop() }
            val r = tts.speak(text, TextToSpeech.QUEUE_FLUSH, null, id)
            if (r != TextToSpeech.SUCCESS) finish(id)
        }
    }

    fun stop() {
        tts.stop()
        waiting.keys.toList().forEach { finish(it) }
    }

    fun shutdown() {
        stop()
        tts.shutdown()
    }
}

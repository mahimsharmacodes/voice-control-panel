package app.voicepanel.speech

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer

/**
 * Thin wrapper over Android's SpeechRecognizer. Listens once per [start] call
 * (no background listening). Must be used from the main thread.
 */
class SpeechInput(
    private val context: Context,
    private val listener: Listener,
) {
    interface Listener {
        fun onReady() {}
        fun onPartial(text: String) {}
        fun onLevel(rmsDb: Float) {}
        /** Alternatives, best first. Never empty. */
        fun onResults(alternatives: List<String>)
        fun onError(message: String, code: Int)
    }

    private var recognizer: SpeechRecognizer? = null
    var isListening = false
        private set

    val isAvailable: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    /** @param languageTag e.g. "en-IN", "hi-IN"; null = device default. */
    fun start(languageTag: String? = null, preferOffline: Boolean = false) {
        if (!isAvailable) {
            listener.onError("Speech recognition isn't available. Install or enable the Google app.", -1)
            return
        }
        stop()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) { isListening = true; listener.onReady() }
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) { listener.onLevel(rmsdB) }
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onEvent(eventType: Int, params: Bundle?) {}

            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()?.let { listener.onPartial(it) }
            }

            override fun onResults(results: Bundle?) {
                isListening = false
                val list = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.filter { it.isNotBlank() }.orEmpty()
                release()
                if (list.isEmpty()) listener.onError("I didn't catch that.", SpeechRecognizer.ERROR_NO_MATCH)
                else listener.onResults(list)
            }

            override fun onError(error: Int) {
                isListening = false
                release()
                listener.onError(describe(error), error)
            }
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            if (!languageTag.isNullOrBlank()) putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
        }
        r.startListening(intent)
    }

    /** Stop listening and process what was heard so far. */
    fun finish() { recognizer?.stopListening() }

    /** Abort without results. */
    fun stop() {
        recognizer?.cancel()
        isListening = false
        release()
    }

    private fun release() {
        recognizer?.destroy()
        recognizer = null
    }

    companion object {
        fun describe(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "I didn't catch that."
            SpeechRecognizer.ERROR_AUDIO -> "Microphone error."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "I need the microphone permission."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "Network problem. Try again, or download the offline speech language in Google settings."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "The recognizer is busy, try again."
            SpeechRecognizer.ERROR_CLIENT -> "Listening was cancelled."
            SpeechRecognizer.ERROR_SERVER -> "Speech service error, try again."
            else -> "Speech error ($error)."
        }
    }
}

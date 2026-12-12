package app.voicepanel.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.KeyEvent
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import app.voicepanel.Prefs
import app.voicepanel.R
import app.voicepanel.VoicePanelApp
import app.voicepanel.accessibility.ControlAccessibilityService
import app.voicepanel.core.CommandResult
import app.voicepanel.speech.Speaker
import app.voicepanel.speech.SpeechInput
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** The one screen: tap the mic, speak, hear the answer. A text box allows typed commands. */
class MainActivity : ComponentActivity(), SpeechInput.Listener {

    private val app get() = application as VoicePanelApp
    private val prefs get() = app.handlerContext.prefs

    private lateinit var speech: SpeechInput
    private lateinit var speaker: Speaker

    private lateinit var mic: ImageButton
    private lateinit var status: TextView
    private lateinit var transcript: TextView
    private lateinit var reply: TextView
    private lateinit var banner: TextView
    private lateinit var input: EditText
    private lateinit var log: TextView
    private lateinit var logScroll: ScrollView

    private var job: Job? = null

    private val micPermission = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) startListening() else setStatus(getString(R.string.need_mic))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!prefs.getBoolean(Prefs.ONBOARDING_DONE, false)) {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }
        setContentView(R.layout.activity_main)
        mic = findViewById(R.id.mic)
        status = findViewById(R.id.status)
        transcript = findViewById(R.id.transcript)
        reply = findViewById(R.id.reply)
        banner = findViewById(R.id.banner)
        input = findViewById(R.id.input)
        log = findViewById(R.id.log)
        logScroll = findViewById(R.id.logScroll)

        speaker = Speaker(this)
        speech = SpeechInput(this, this)
        language()?.let { speaker.setLanguage(it) }

        mic.setOnClickListener { onMicTapped() }
        findViewById<Button>(R.id.send).setOnClickListener { submitTyped() }
        input.setOnEditorActionListener { _, actionId, event ->
            val enter = event?.keyCode == KeyEvent.KEYCODE_ENTER && event.action == KeyEvent.ACTION_DOWN
            if (actionId == EditorInfo.IME_ACTION_SEND || enter) { submitTyped(); true } else false
        }
        findViewById<Button>(R.id.setup).setOnClickListener {
            startActivity(Intent(this, OnboardingActivity::class.java))
        }
        banner.setOnClickListener { startActivity(Intent(this, OnboardingActivity::class.java)) }
        setStatus(getString(R.string.tap_to_speak))
    }

    override fun onResume() {
        super.onResume()
        app.handlerContext.activityContext = this
        val a11yOff = !ControlAccessibilityService.isEnabled(this)
        banner.visibility = if (a11yOff) View.VISIBLE else View.GONE
    }

    override fun onPause() {
        if (app.handlerContext.activityContext === this) app.handlerContext.activityContext = null
        super.onPause()
    }

    override fun onDestroy() {
        speech.stop()
        speaker.shutdown()
        super.onDestroy()
    }

    private fun language(): String? = prefs.getString(Prefs.LANGUAGE, "")?.takeIf { it.isNotBlank() }

    // ---- input ----------------------------------------------------------------------

    private fun onMicTapped() {
        if (speech.isListening) { speech.finish(); return }
        startListening()
    }

    private fun startListening() {
        speaker.stop()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            micPermission.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        setStatus(getString(R.string.starting))
        speech.start(language(), prefs.getBoolean(Prefs.PREFER_OFFLINE, false))
    }

    private fun submitTyped() {
        val text = input.text.toString().trim()
        if (text.isEmpty()) return
        input.setText("")
        handle(listOf(text))
    }

    // ---- SpeechInput.Listener -------------------------------------------------------

    override fun onReady() {
        setStatus(getString(R.string.listening))
        mic.isActivated = true
    }

    override fun onPartial(text: String) { transcript.text = text }

    override fun onLevel(rmsDb: Float) {
        val s = 1f + (rmsDb.coerceIn(0f, 10f) / 40f)
        mic.scaleX = s; mic.scaleY = s
    }

    override fun onResults(alternatives: List<String>) {
        resetMic()
        handle(alternatives)
    }

    override fun onError(message: String, code: Int) {
        resetMic()
        setStatus(message)
        if (app.router.isAwaitingAnswer) {
            // Keep the question open: the user can tap the mic to answer.
            setStatus("$message ${getString(R.string.tap_to_answer)}")
        }
    }

    private fun resetMic() {
        mic.isActivated = false
        mic.scaleX = 1f; mic.scaleY = 1f
    }

    // ---- routing --------------------------------------------------------------------

    private fun handle(alternatives: List<String>) {
        job?.cancel()
        transcript.text = alternatives.first()
        setStatus(getString(R.string.working))
        job = lifecycleScope.launch {
            val result = app.router.route(alternatives)
            reply.text = result.display
            appendLog(alternatives.first(), result)
            setStatus(
                when (result) {
                    is CommandResult.FollowUp -> getString(R.string.waiting_answer)
                    else -> getString(R.string.tap_to_speak)
                }
            )
            speaker.say(result.speech)
            if (result is CommandResult.FollowUp && !isFinishing) startListening()
        }
    }

    private fun appendLog(heard: String, result: CommandResult) {
        val time = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val mark = when (result) {
            is CommandResult.Success -> "✓"
            is CommandResult.Failure -> "✗"
            is CommandResult.FollowUp -> "?"
        }
        val line = "$time  “$heard”\n      $mark ${result.display.replace("\n", "\n      ")}\n"
        // Keep the log short so the TextView stays cheap on slow phones.
        val lines = (log.text.toString() + line).lines().takeLast(120).joinToString("\n")
        log.text = lines
        logScroll.post { logScroll.fullScroll(View.FOCUS_DOWN) }
    }

    private fun setStatus(s: String) { status.text = s }
}

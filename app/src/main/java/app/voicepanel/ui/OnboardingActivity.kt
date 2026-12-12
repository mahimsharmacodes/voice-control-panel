package app.voicepanel.ui

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Typeface
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import app.voicepanel.Prefs
import app.voicepanel.R
import app.voicepanel.VoicePanelApp
import app.voicepanel.accessibility.ControlAccessibilityService
import app.voicepanel.notifications.PanelNotificationListener

/**
 * First-launch setup: grant everything once. Runtime permissions are requested together
 * with one button; special accesses (Accessibility, notification access...) each open
 * the right Settings page. Re-open any time from "Setup" on the main screen.
 */
class OnboardingActivity : ComponentActivity() {

    /** A row in the checklist. */
    private class Step(
        val title: String,
        val description: String,
        val isGranted: (Context) -> Boolean,
        val action: (() -> Unit)?,
        val required: Boolean = false,
    )

    private lateinit var list: LinearLayout

    private val requestRuntime =
        registerForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { render() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_onboarding)
        list = findViewById(R.id.steps)
        findViewById<Button>(R.id.grantAll).setOnClickListener { requestAllRuntime() }
        findViewById<Button>(R.id.done).setOnClickListener {
            (application as VoicePanelApp).handlerContext.prefs.edit()
                .putBoolean(Prefs.ONBOARDING_DONE, true).apply()
            finish()
        }
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun granted(p: String) =
        ContextCompat.checkSelfPermission(this, p) == PackageManager.PERMISSION_GRANTED

    private fun missingRuntime(): List<String> = runtimePermissions().filter { !granted(it.first) }.map { it.first }

    private fun requestAllRuntime() {
        val missing = missingRuntime()
        if (missing.isEmpty()) render() else requestRuntime.launch(missing.toTypedArray())
    }

    private fun openSettings(action: String, withPackage: Boolean = false) {
        val i = Intent(action)
        if (withPackage) i.data = Uri.parse("package:$packageName")
        try { startActivity(i) } catch (e: Exception) {
            startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    private fun steps(): List<Step> {
        val s = mutableListOf<Step>()
        for ((perm, label) in runtimePermissions()) {
            s += Step(label, "", { granted(perm) }, { requestRuntime.launch(arrayOf(perm)) },
                required = perm == Manifest.permission.RECORD_AUDIO)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            s += Step(
                getString(R.string.step_restricted_title),
                getString(R.string.step_restricted_desc),
                { ControlAccessibilityService.isEnabled(it) && PanelNotificationListener.isEnabled(it) },
                { openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, withPackage = true) },
            )
        }
        s += Step(
            getString(R.string.step_a11y_title), getString(R.string.step_a11y_desc),
            { ControlAccessibilityService.isEnabled(it) },
            { openSettings(Settings.ACTION_ACCESSIBILITY_SETTINGS) },
        )
        s += Step(
            getString(R.string.step_notif_title), getString(R.string.step_notif_desc),
            { PanelNotificationListener.isEnabled(it) },
            { openSettings(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS) },
        )
        s += Step(
            getString(R.string.step_write_title), getString(R.string.step_write_desc),
            { Settings.System.canWrite(it) },
            { openSettings(Settings.ACTION_MANAGE_WRITE_SETTINGS, withPackage = true) },
        )
        s += Step(
            getString(R.string.step_dnd_title), getString(R.string.step_dnd_desc),
            { (it.getSystemService(NotificationManager::class.java)).isNotificationPolicyAccessGranted },
            { openSettings(Settings.ACTION_NOTIFICATION_POLICY_ACCESS_SETTINGS) },
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            s += Step(
                getString(R.string.step_alarm_title), getString(R.string.step_alarm_desc),
                { (it.getSystemService(AlarmManager::class.java)).canScheduleExactAlarms() },
                { openSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, withPackage = true) },
            )
        }
        return s
    }

    private fun render() {
        list.removeAllViews()
        val pad = (12 * resources.displayMetrics.density).toInt()
        for (step in steps()) {
            val ok = step.isGranted(this)
            val row = LinearLayout(this).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, pad / 2, 0, pad / 2)
            }
            val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
            texts.addView(TextView(this).apply {
                text = (if (ok) "✓  " else "•  ") + step.title + if (step.required) " *" else ""
                textSize = 16f
                setTypeface(typeface, Typeface.BOLD)
            })
            if (step.description.isNotEmpty()) texts.addView(TextView(this).apply {
                text = step.description
                textSize = 13f
                alpha = 0.75f
            })
            row.addView(texts, LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f))
            if (!ok && step.action != null) {
                row.addView(Button(this).apply {
                    text = getString(R.string.open)
                    setOnClickListener { step.action?.invoke() }
                })
            }
            list.addView(row)
        }
        findViewById<View>(R.id.grantAll).isEnabled = missingRuntime().isNotEmpty()
    }

    private fun runtimePermissions(): List<Pair<String, String>> = buildList {
        add(Manifest.permission.RECORD_AUDIO to getString(R.string.perm_mic))
        add(Manifest.permission.READ_CONTACTS to getString(R.string.perm_contacts))
        add(Manifest.permission.CALL_PHONE to getString(R.string.perm_call))
        add(Manifest.permission.READ_PHONE_STATE to getString(R.string.perm_phone_state))
        add(Manifest.permission.ANSWER_PHONE_CALLS to getString(R.string.perm_answer))
        add(Manifest.permission.READ_CALL_LOG to getString(R.string.perm_call_log))
        add(Manifest.permission.SEND_SMS to getString(R.string.perm_sms_send))
        add(Manifest.permission.READ_SMS to getString(R.string.perm_sms_read))
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            add(Manifest.permission.POST_NOTIFICATIONS to getString(R.string.perm_notifications))
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            add(Manifest.permission.BLUETOOTH_CONNECT to getString(R.string.perm_bluetooth))
        }
    }
}

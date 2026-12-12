package app.voicepanel.core

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.content.pm.PackageManager
import android.net.Uri
import androidx.core.content.ContextCompat
import app.voicepanel.accessibility.ControlAccessibilityService
import app.voicepanel.accessibility.UiAutomator

/**
 * Everything a handler may need. One instance per app (see [app.voicepanel.VoicePanelApp]).
 *
 * [activityContext] is the visible activity while the app is in the foreground; use it
 * to start activities so they open on top. Falls back to the application context
 * (with FLAG_ACTIVITY_NEW_TASK).
 */
class HandlerContext(
    val appContext: Context,
    val contacts: ContactsResolver,
    val prefs: SharedPreferences,
) {
    @Volatile var activityContext: Context? = null

    val context: Context get() = activityContext ?: appContext

    /** Screen automation, or null if the Accessibility Service is not enabled/connected. */
    val automator: UiAutomator? get() = ControlAccessibilityService.instance?.automator

    /** Like [automator] but throws [HandlerException] with a spoken hint when it is off. */
    fun requireAutomator(): UiAutomator = automator ?: throw HandlerException(
        "Screen control is off. Please enable Voice Panel in Accessibility settings."
    )

    fun hasPermission(permission: String): Boolean =
        ContextCompat.checkSelfPermission(appContext, permission) == PackageManager.PERMISSION_GRANTED

    /** Throws [HandlerException] with [spokenName] in the message if [permission] isn't granted. */
    fun requirePermission(permission: String, spokenName: String) {
        if (!hasPermission(permission)) throw HandlerException(
            "I need the $spokenName permission. Open setup from the main screen to grant it."
        )
    }

    /** Start an activity. Returns false (never throws) if nothing can handle it. */
    fun launch(intent: Intent): Boolean {
        val ctx = context
        if (ctx === appContext) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            ctx.startActivity(intent); true
        } catch (e: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            false
        }
    }

    fun launchUri(uri: String, packageName: String? = null): Boolean =
        launch(Intent(Intent.ACTION_VIEW, Uri.parse(uri)).apply { packageName?.let { setPackage(it) } })

    /** Open an installed app by package name. */
    fun launchPackage(packageName: String): Boolean {
        val intent = appContext.packageManager.getLaunchIntentForPackage(packageName) ?: return false
        return launch(intent)
    }

    fun isInstalled(packageName: String): Boolean = try {
        appContext.packageManager.getPackageInfo(packageName, 0); true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }
}

/** Throw from a handler to fail with a spoken message. The router catches it. */
class HandlerException(val spoken: String) : Exception(spoken)

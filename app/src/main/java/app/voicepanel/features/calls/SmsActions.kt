package app.voicepanel.features.calls

import android.Manifest
import android.app.Activity
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.provider.CallLog
import android.provider.Telephony
import android.telephony.SmsManager
import androidx.core.content.ContextCompat
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.resume

/** Sending and reading SMS, and reading the call log. */
internal object SmsActions {

    private const val ACTION_SENT = "app.voicepanel.calls.SMS_SENT"
    private val requestCodes = AtomicInteger(0)

    /** Sends [text] to [target] directly (no SMS app screen) and waits briefly for the result. */
    suspend fun send(ctx: HandlerContext, target: CallActions.Target, text: String): CommandResult {
        ctx.requirePermission(Manifest.permission.SEND_SMS, "send SMS")
        val app = ctx.appContext
        val sms: SmsManager = if (Build.VERSION.SDK_INT >= 31) app.getSystemService(SmsManager::class.java)
        else @Suppress("DEPRECATION") SmsManager.getDefault()
        val parts = sms.divideMessage(text)
        val code = requestCodes.incrementAndGet()
        val action = "$ACTION_SENT.$code"

        val result = withTimeoutOrNull(15_000) {
            suspendCancellableCoroutine { cont ->
                var pending = parts.size
                var failed = false
                val receiver = object : BroadcastReceiver() {
                    override fun onReceive(c: Context, i: Intent) {
                        if (resultCode != Activity.RESULT_OK) failed = true
                        if (--pending <= 0 && cont.isActive) {
                            runCatching { app.unregisterReceiver(this) }
                            cont.resume(!failed)
                        }
                    }
                }
                ContextCompat.registerReceiver(app, receiver, IntentFilter(action), ContextCompat.RECEIVER_NOT_EXPORTED)
                cont.invokeOnCancellation { runCatching { app.unregisterReceiver(receiver) } }
                val sent = ArrayList(parts.indices.map {
                    PendingIntent.getBroadcast(
                        app, code * 16 + it,
                        Intent(action).setPackage(app.packageName),
                        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_ONE_SHOT,
                    )
                })
                try {
                    if (parts.size == 1) sms.sendTextMessage(target.number, null, text, sent[0], null)
                    else sms.sendMultipartTextMessage(target.number, null, parts, sent, null)
                } catch (e: Exception) {
                    runCatching { app.unregisterReceiver(receiver) }
                    if (cont.isActive) cont.resume(false)
                }
            }
        }
        return when (result) {
            true -> CommandResult.Success("Sent to ${target.name}.", "Sent to ${target.name}: $text")
            false -> CommandResult.Failure("The message to ${target.name} didn't go through. Check your signal or SIM.")
            null -> CommandResult.Success("Sending to ${target.name}.", "Sending to ${target.name}: $text")
        }
    }

    data class Sms(val address: String, val body: String, val date: Long, val read: Boolean)

    /** Newest inbox messages first, optionally only unread or only from numbers with these [keys]. */
    suspend fun inbox(ctx: HandlerContext, limit: Int, unreadOnly: Boolean = false, fromKeys: Set<String>? = null): List<Sms> {
        ctx.requirePermission(Manifest.permission.READ_SMS, "read SMS")
        return withContext(Dispatchers.IO) {
            val out = ArrayList<Sms>()
            ctx.appContext.contentResolver.query(
                Telephony.Sms.Inbox.CONTENT_URI,
                arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY, Telephony.Sms.DATE, Telephony.Sms.READ),
                if (unreadOnly) "${Telephony.Sms.READ} = 0" else null, null,
                "${Telephony.Sms.DATE} DESC",
            )?.use { c ->
                var scanned = 0
                while (c.moveToNext() && out.size < limit && scanned++ < 500) {
                    val address = c.getString(0) ?: continue
                    if (fromKeys != null && CallText.numberKey(address) !in fromKeys) continue
                    out += Sms(address, c.getString(1) ?: "", c.getLong(2), c.getInt(3) != 0)
                }
            }
            out
        }
    }

    data class CallEntry(val number: String, val cachedName: String?, val type: Int, val date: Long)

    /** Newest call-log entry whose type is in [types]. */
    suspend fun lastCall(ctx: HandlerContext, vararg types: Int): CallEntry? {
        ctx.requirePermission(Manifest.permission.READ_CALL_LOG, "call log")
        return withContext(Dispatchers.IO) {
            ctx.appContext.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                arrayOf(CallLog.Calls.NUMBER, CallLog.Calls.CACHED_NAME, CallLog.Calls.TYPE, CallLog.Calls.DATE),
                "${CallLog.Calls.TYPE} IN (${types.joinToString(",")})", null,
                "${CallLog.Calls.DATE} DESC",
            )?.use { c ->
                while (c.moveToNext()) {
                    val number = c.getString(0)
                    if (number.isNullOrBlank()) continue   // private / unknown caller
                    return@use CallEntry(number, c.getString(1), c.getInt(2), c.getLong(3))
                }
                null
            }
        }
    }
}

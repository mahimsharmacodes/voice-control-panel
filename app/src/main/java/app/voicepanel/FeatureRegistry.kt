package app.voicepanel

import app.voicepanel.core.CommandHandler
import app.voicepanel.core.Feature
import app.voicepanel.core.builtin.BuiltinFeature
import app.voicepanel.features.alarms.AlarmsFeature
import app.voicepanel.features.calls.CallsFeature
import app.voicepanel.features.media.MediaFeature
import app.voicepanel.features.notifications.NotificationsFeature
import app.voicepanel.features.phonecontrol.PhoneControlFeature
import app.voicepanel.features.whatsapp.WhatsAppFeature

/**
 * Every feature is already listed here. To add commands, edit your feature's
 * `XxxFeature.handlers()`; you should not need to touch this file.
 * (A brand-new feature folder adds exactly one line below.)
 */
object FeatureRegistry {
    val features: List<Feature> = listOf(
        BuiltinFeature,
        CallsFeature,
        WhatsAppFeature,
        MediaFeature,
        AlarmsFeature,
        PhoneControlFeature,
        NotificationsFeature,
    )

    fun allHandlers(): List<CommandHandler> = features.flatMap { it.handlers() }
}

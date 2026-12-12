package app.voicepanel

import android.app.Application
import android.content.Context
import app.voicepanel.core.CommandRouter
import app.voicepanel.core.ContactsResolver
import app.voicepanel.core.HandlerContext

class VoicePanelApp : Application() {
    lateinit var handlerContext: HandlerContext
        private set
    lateinit var router: CommandRouter
        private set

    override fun onCreate() {
        super.onCreate()
        val prefs = getSharedPreferences(Prefs.FILE, Context.MODE_PRIVATE)
        handlerContext = HandlerContext(this, ContactsResolver(this), prefs)
        router = CommandRouter(FeatureRegistry.allHandlers(), handlerContext)
    }
}

/** Shared preference keys. Features may add their own keys prefixed with their name. */
object Prefs {
    const val FILE = "voicepanel"
    const val ONBOARDING_DONE = "onboarding_done"
    /** BCP-47 tag for recognition and TTS, e.g. "en-IN". Empty = device default. */
    const val LANGUAGE = "language"
    const val PREFER_OFFLINE = "prefer_offline"
}

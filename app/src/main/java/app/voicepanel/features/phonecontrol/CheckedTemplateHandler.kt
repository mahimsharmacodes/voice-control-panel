package app.voicepanel.features.phonecontrol

import app.voicepanel.core.Command
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler

/**
 * A [TemplateHandler] whose slot values must pass [accept]. Every template is tried,
 * so "wifi off" can't get stuck on "{state} {setting}" (state=wifi) and fail.
 */
abstract class CheckedTemplateHandler(vararg patterns: String) : TemplateHandler(*patterns) {
    protected abstract fun accept(slots: Map<String, String>): Boolean

    override fun match(command: Command): Match? {
        for (t in templates.all) {
            val slots = t.match(command.text) ?: continue
            if (accept(slots)) return Match(1.0, slots)
        }
        return null
    }

    /** True if there's no state slot or it is an on/off word. */
    protected fun stateOk(slots: Map<String, String>) = slots["state"]?.let { PhoneParsing.onOff(it) != null } ?: true
}

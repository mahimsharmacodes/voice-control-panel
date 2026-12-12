package app.voicepanel.features.alarms

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.TextNormalizer
import org.junit.Assert.assertEquals
import org.junit.Test

/** Every phrase should be claimed by exactly the expected handler of this feature. */
class AlarmHandlersMatchTest {
    private fun cmd(s: String) = TextNormalizer.normalize(s).let { Command(s, it) }

    private fun winners(s: String): List<String> =
        AlarmsFeature.handlers().filter { it.match(cmd(s)) != null }.map(CommandHandler::id)

    private fun expect(id: String, vararg phrases: String) {
        for (p in phrases) assertEquals("for \"$p\"", listOf(id), winners(p))
    }

    @Test fun routing() {
        expect("alarms.set", "alarm 6 am", "set an alarm", "wake me up at 7:30", "subah 6 baje ka alarm laga do",
            "set an alarm for 6 every weekday")
        expect("alarms.timer", "timer 10 minutes", "set a timer", "start a 5 minute timer", "10 minute ka timer laga do")
        expect("alarms.remind", "remind me at 8 to drink water", "remind me to call mom",
            "set a reminder for tomorrow at 9 to pay the bill", "remind me")
        expect("alarms.event", "add a meeting with Rahul tomorrow at 5 pm", "schedule a meeting",
            "add mom's birthday to my calendar on 25th december", "schedule a call with the bank tomorrow at 4")
        expect("alarms.show", "show my alarms")
        expect("alarms.showTimers", "show my timers")
        expect("alarms.stopTimer", "stop the timer", "cancel timer")
        expect("alarms.cancel", "cancel the 6 am alarm", "turn off all alarms", "delete alarm", "cancel alarm for 7")
    }

    @Test fun ignoresOtherCommands() {
        for (p in listOf("call mom", "play lofi on youtube", "send hi to rahul on whatsapp", "what time is it",
                "turn on wifi", "open camera")) {
            assertEquals("for \"$p\"", emptyList<String>(), winners(p))
        }
    }
}

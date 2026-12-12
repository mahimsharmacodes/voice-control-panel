package app.voicepanel.core

import android.util.Log
import kotlinx.coroutines.CancellationException

/**
 * Picks the best handler for a command and runs it.
 *
 * For each recognizer alternative (best first) every handler's [CommandHandler.match]
 * is asked. Highest confidence wins; later alternatives get a small penalty, ties go
 * to higher [CommandHandler.priority]. Handles follow-up questions and errors so
 * handlers stay simple.
 */
class CommandRouter(
    handlers: List<CommandHandler>,
    private val ctx: HandlerContext,
) {
    val handlers: List<CommandHandler> = handlers.toList()
    private var pending: CommandResult.FollowUp? = null

    val isAwaitingAnswer: Boolean get() = pending != null

    fun cancelPending() { pending = null }

    data class Choice(val handler: CommandHandler, val command: Command, val match: Match, val score: Double)

    /** Pure matching, no side effects. Public for tests and the debug log. */
    fun choose(rawAlternatives: List<String>): Choice? {
        val normalized = rawAlternatives.map { TextNormalizer.normalize(it) }
        var best: Choice? = null
        normalized.forEachIndexed { i, text ->
            if (text.isEmpty()) return@forEachIndexed
            val cmd = Command(rawAlternatives[i], text, normalized)
            for (h in handlers) {
                val m = try { h.match(cmd) } catch (e: Exception) {
                    Log.w(TAG, "match() crashed in ${h.id}", e); null
                } ?: continue
                val score = m.confidence - i * 0.05
                val b = best
                if (b == null || score > b.score ||
                    (score == b.score && h.priority > b.handler.priority)
                ) best = Choice(h, cmd, m, score)
            }
        }
        return best
    }

    suspend fun route(rawAlternatives: List<String>): CommandResult {
        val alts = rawAlternatives.filter { it.isNotBlank() }
        if (alts.isEmpty()) return CommandResult.Failure("I didn't hear anything.")

        pending?.let { followUp ->
            pending = null
            val text = TextNormalizer.normalize(alts.first())
            if (text in CANCEL_WORDS) return CommandResult.Success("Okay, cancelled.")
            val cmd = Command(alts.first(), text, alts.map { TextNormalizer.normalize(it) })
            return run("follow-up") { followUp.onAnswer(cmd, ctx) }
        }

        val choice = choose(alts)
            ?: return CommandResult.Failure("Sorry, I don't know how to do that: ${alts.first()}")
        if (choice.score < MIN_SCORE) {
            return CommandResult.Failure("Sorry, I'm not sure what you meant by: ${alts.first()}")
        }
        Log.i(TAG, "'${choice.command.text}' -> ${choice.handler.id} ${choice.match.slots}")
        return run(choice.handler.id) { choice.handler.execute(choice.command, choice.match, ctx) }
    }

    private suspend fun run(id: String, block: suspend () -> CommandResult): CommandResult {
        val result = try {
            block()
        } catch (e: CancellationException) {
            throw e
        } catch (e: HandlerException) {
            CommandResult.Failure(e.spoken)
        } catch (e: SecurityException) {
            Log.w(TAG, "$id: missing permission", e)
            CommandResult.Failure("I don't have permission to do that. Open setup to grant it.")
        } catch (e: Exception) {
            Log.e(TAG, "$id crashed", e)
            CommandResult.Failure("Something went wrong with that command.", "Error in $id: ${e.message}")
        }
        if (result is CommandResult.FollowUp) pending = result
        return result
    }

    companion object {
        private const val TAG = "CommandRouter"
        const val MIN_SCORE = 0.5
        val CANCEL_WORDS = setOf("cancel", "stop", "never mind", "nevermind", "no", "nothing", "forget it", "rehne do")
    }
}

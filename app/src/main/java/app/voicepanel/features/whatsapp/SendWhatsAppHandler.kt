package app.voicepanel.features.whatsapp

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.ContactsResolver
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.NameMatcher

/**
 * "WhatsApp Rahul I'm running late", "send hi to mom on WhatsApp", "open WhatsApp chat with Priya",
 * "Rahul ko WhatsApp karo ki main late hoon", "... on WhatsApp Business".
 */
object SendWhatsAppHandler : CommandHandler {
    override val id = "whatsapp.send"
    override val examples = listOf(
        "WhatsApp Rahul I'm running late",
        "send good morning to mom on WhatsApp",
        "open WhatsApp chat with Priya",
    )

    /** Beats the generic SMS phrasing ("send {message} to {name}") when "on WhatsApp" is said. */
    override val priority = 10

    private const val SLOT_KIND = "kind"
    private const val SLOT_TARGET = "target"
    private const val SLOT_MESSAGE = "message"
    private const val SLOT_BUSINESS = "business"
    private const val SLOT_LAST = "messageIsLast"

    override fun match(command: Command): Match? {
        val p = WhatsAppCommand.parse(command.text) ?: return null
        val slots = linkedMapOf(
            SLOT_KIND to p.kind.name,
            SLOT_TARGET to p.target,
            SLOT_BUSINESS to p.business.toString(),
            SLOT_LAST to p.messageIsLast.toString(),
        )
        p.message?.let { slots[SLOT_MESSAGE] = it }
        return Match(1.0, slots)
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val kind = WhatsAppCommand.Kind.valueOf(match[SLOT_KIND]!!)
        val business = match[SLOT_BUSINESS] == "true"
        val (pkg, appName) = WhatsAppSender.pickPackage(ctx, business)
        if (pkg == null) return CommandResult.Failure(appName)

        var name = match[SLOT_TARGET]!!
        var message = match[SLOT_MESSAGE]
        if (kind == WhatsAppCommand.Kind.SEND_SPLIT && !WaNumbers.looksLikeNumber(name)) {
            // A leading spoken number needs no contacts (or the contacts permission).
            val startsWithNumber = name.first().isDigit() || name.first() == '+'
            val names = if (startsWithNumber) emptyList() else ctx.contacts.all().map { it.name }
            val split = NameSplitter.split(name, names)
                ?: return CommandResult.Failure("I couldn't find a contact in: $name")
            name = split.name
            message = split.message.ifBlank { null }
        }
        val text = message?.let {
            MessageText.polish(MessageText.original(command.raw, it, toEnd = match[SLOT_LAST] == "true"))
        }

        val sendTo: suspend (String, String, HandlerContext) -> CommandResult = { number, who, c ->
            when {
                kind == WhatsAppCommand.Kind.OPEN_CHAT ->
                    if (WhatsAppSender.openChat(c, pkg, number, null)) CommandResult.Success("Opening $who on $appName.")
                    else CommandResult.Failure("I couldn't open $appName.")
                text == null -> CommandResult.FollowUp("What should I say to $who?") { answer, c2 ->
                    val said = MessageText.polish(answer.raw.trim())
                    if (said.isEmpty()) CommandResult.Failure("I didn't hear a message.")
                    else WhatsAppSender.send(c2, pkg, appName, number, who, said)
                }
                else -> WhatsAppSender.send(c, pkg, appName, number, who, text)
            }
        }

        val callingCode = WhatsAppSender.defaultCallingCode(ctx)

        // A spoken number instead of a name.
        if (WaNumbers.looksLikeNumber(name)) {
            val number = WaNumbers.toInternational(name, callingCode)
                ?: return CommandResult.Failure("That number looks too short.")
            return sendTo(number, name, ctx)
        }

        val candidates = ctx.contacts.find(name)
        val people = ctx.contacts.people(candidates)
        if (people.isEmpty()) return CommandResult.Failure("I couldn't find $name in your contacts.")

        val pick = clearWinner(people)
        if (pick != null) return toContact(pick.contact, callingCode, ctx, sendTo)

        val options = people.take(3)
        return CommandResult.FollowUp(
            "Which one? " + options.joinToString(", or ") { it.contact.name }
        ) { answer, c ->
            val chosen = chooseAnswer(answer.text, options)
            if (chosen == null) CommandResult.Failure("Sorry, I didn't get which one.")
            else toContact(chosen.contact, callingCode, c, sendTo)
        }
    }

    /** The top person when they clearly beat the rest (unique, or 0.1 ahead). */
    private fun clearWinner(people: List<ContactsResolver.Candidate>): ContactsResolver.Candidate? {
        val top = people.first()
        val second = people.getOrNull(1) ?: return top
        return if (top.score - second.score >= 0.1) top else null
    }

    /** "the second one", "first", or a name among [options]. */
    private fun chooseAnswer(answer: String, options: List<ContactsResolver.Candidate>): ContactsResolver.Candidate? {
        val ordinals = listOf(
            listOf("first", "1", "one", "pehla", "pehle"),
            listOf("second", "2", "two", "dusra", "doosra"),
            listOf("third", "3", "three", "teesra", "tisra"),
        )
        val words = answer.split(' ')
        ordinals.forEachIndexed { i, keys ->
            if (i < options.size && words.any { it in keys }) return options[i]
        }
        val q = NameMatcher.norm(answer)
        return options.map { it to NameMatcher.score(q, NameMatcher.norm(it.contact.name)) }
            .filter { it.second >= 0.6 }
            .maxByOrNull { it.second }?.first
    }

    private suspend fun toContact(
        person: ContactsResolver.Contact,
        callingCode: String,
        ctx: HandlerContext,
        sendTo: suspend (String, String, HandlerContext) -> CommandResult,
    ): CommandResult {
        val numbers = ctx.contacts.all().filter { it.id == person.id }
        val best = WaContacts.bestNumber(numbers) ?: person
        val number = WaNumbers.toInternational(best.number, callingCode)
            ?: return CommandResult.Failure("${person.name}'s number looks incomplete.")
        return sendTo(number, person.name, ctx)
    }
}

/** Picks which of a contact's numbers is most likely on WhatsApp. */
object WaContacts {
    fun bestNumber(numbers: List<ContactsResolver.Contact>): ContactsResolver.Contact? =
        numbers.firstOrNull { it.label?.contains("whatsapp", ignoreCase = true) == true }
            ?: numbers.firstOrNull { it.isPrimary }
            ?: numbers.firstOrNull { it.label?.contains("mobile", ignoreCase = true) == true }
            ?: numbers.firstOrNull()
}

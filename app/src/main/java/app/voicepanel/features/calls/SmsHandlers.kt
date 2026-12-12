package app.voicepanel.features.calls

import app.voicepanel.core.Command
import app.voicepanel.core.CommandHandler
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.Templates

/**
 * "text mom I'm running late", "send a message to Rahul saying see you at 5",
 * "send happy birthday to Priya", "message 98765 43210 call me", "papa ko message bhejo ki ghar aa raha hoon".
 * Sends the SMS directly. A missing message or an unclear name gets a follow-up question.
 */
object SendSmsHandler : CommandHandler {
    private const val SMS = "(message|sms|text|msg|text message)"

    /** Templates that say exactly where the name ends: slots "name" and "message". */
    private val explicit = Templates(
        // Not "that": it shows up inside messages too ("text rahul I think that works").
        "(send|write) [a] [new] $SMS to {name} (saying|that says) {message}",
        "(text|message|sms|msg) {name} (saying|that says) {message}",
        "{name} ko $SMS (bhejo|karo|kar do|bhej do) [ki] {message}",
        "{name} ko {message} (likh ke|likhkar) (bhejo|bhej do)",
    )

    /** Templates where name and message run together: slot "rest" is split using the contacts. */
    private val joined = Templates(
        "(send|write) [a] [new] $SMS to {rest}",
        "(text|message|sms|msg) [to] {rest}",
        "{rest} ko $SMS (bhejo|karo|kar do|bhej do)",
    )

    /** "send hi to rahul": message first. Checked after [joined] so "send a message to x" is not a message. */
    private val messageFirst = Templates(
        "send {message} to {name} [(by|as|via) (sms|text|message)]",
    )

    /** No name at all: "send a message", "send an sms". */
    private val bare = Templates("(send|write) [(a|an)] [new] $SMS", "$SMS (bhejo|karo)")

    override val id = "calls.sms.send"
    override val priority = 5
    override val examples = listOf("text mom I'm running late", "send a message to Rahul saying see you at 5")

    override fun match(command: Command): Match? {
        val t = command.text
        if (OTHER_APPS.containsMatchIn(t)) return null
        explicit.match(t)?.let { return Match(1.0, it) }
        joined.match(t)?.let { return Match(1.0, it) }
        messageFirst.match(t)?.let { return Match(0.9, it) }
        bare.match(t)?.let { return Match(1.0, emptyMap()) }
        return null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val name = match["name"]
        val rest = match["rest"]
        return when {
            name != null -> {
                val msg = match["message"]?.let { CallText.original(command.raw, it, isLast = command.text.endsWith(it)) }
                withRecipient(name, msg, ctx)
            }
            rest != null -> splitAndSend(command, rest, ctx)
            else -> CommandResult.FollowUp("Who should I text?") { answer, c -> withRecipient(answer.text, null, c) }
        }
    }

    /** Picks where the name ends in "rahul sharma i'm late" by trying each split against the contacts. */
    private suspend fun splitAndSend(command: Command, rest: String, ctx: HandlerContext): CommandResult {
        val words = rest.split(' ')
        val splits = CallText.nameMessageSplits(rest) + (rest to "")
        val scores = splits.map { (n, _) ->
            if (CallText.parseNumber(n) != null) 1.0
            else ctx.contacts.find(CallText.splitLabel(n).first, limit = 1).firstOrNull()?.score ?: 0.0
        }
        val i = CallText.bestSplit(scores, splits.map { it.first.split(' ').size })
            // Nobody matched: guess the first word is the name, so the "not found" message names it.
            ?: return withRecipient(words.first(), null, ctx)
        val (name, message0) = splits[i]
        val message = message0.replace(Regex("^(that says|saying|that|with|ki) "), "")
        val msg = message.takeIf { it.isNotBlank() }
            ?.let { CallText.original(command.raw, it, isLast = command.text.endsWith(it)) }
        return withRecipient(name, msg, ctx)
    }

    private suspend fun withRecipient(name: String, message: String?, ctx: HandlerContext): CommandResult =
        CallActions.resolve(name, ctx) { target, c ->
            if (message != null) SmsActions.send(c, target, message)
            else CommandResult.FollowUp("What should the message to ${target.name} say?") { answer, c2 ->
                SmsActions.send(c2, target, answer.raw.trim().ifEmpty { answer.text })
            }
        }
}

/**
 * "read my last message", "any new messages", "read messages from mom", "what did Rahul text me",
 * "last message padho". Offers to reply to a single message.
 */
object ReadSmsHandler : CommandHandler {
    private const val SMS = "(message|messages|sms|text|texts|msg|text message|text messages)"

    private val last = Templates(
        "read [me] [my] [the] (last|latest|recent|newest|most recent) $SMS",
        "(what is|what was|who sent) [my] [the] (last|latest) $SMS",
        "[(mera|meri)] (last|latest|aakhri|akhri) $SMS (padho|sunao|batao|padh ke sunao)",
    )
    private val unread = Templates(
        "read [me] [my] [all] [the] (unread|new) $SMS",
        "read [me] [my] $SMS",
        "(any|do i have any|did i get any|are there any) [(new|unread)] $SMS",
        "(do i have|did i get) [(a|any)] new $SMS",
        "(naye|nae) $SMS (padho|sunao|batao)",
        "$SMS (padho|sunao)",
    )
    private val from = Templates(
        "read [me] [my] [the] [(last|latest)] $SMS from {name}",
        "(what is|what was) [the] (last|latest) $SMS from {name}",
        "(last|latest) $SMS from {name}",
        "what did {name} (text|message|sms|send|write) [me]",
        "did {name} (text|message|sms) [me]",
        "{name} ka [(last|latest)] $SMS (padho|sunao|batao)",
    )

    override val id = "calls.sms.read"
    override val examples = listOf("read my last message", "any new messages", "read messages from mom")

    override fun match(command: Command): Match? {
        val t = command.text
        if (OTHER_APPS.containsMatchIn(t) || t.contains("notification")) return null
        from.match(t)?.let { return Match(1.0, it + ("mode" to "from")) }
        last.match(t)?.let { return Match(1.0, mapOf("mode" to "last")) }
        unread.match(t)?.let { return Match(1.0, mapOf("mode" to "unread")) }
        return null
    }

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult =
        when (match["mode"]) {
            "from" -> fromPerson(match["name"]!!, ctx)
            "unread" -> unread(ctx)
            else -> SmsActions.inbox(ctx, limit = 1).firstOrNull()?.let { readOne(it, ctx) }
                ?: CommandResult.Success("You have no text messages.")
        }

    private suspend fun fromPerson(name: String, ctx: HandlerContext): CommandResult {
        val keys: Set<String>
        val who: String
        val number = CallText.parseNumber(name)
        if (number != null) {
            keys = setOf(CallText.numberKey(number)); who = CallText.spokenNumber(number)
        } else {
            val found = ctx.contacts.find(name, limit = 20)
            if (found.isEmpty()) return CommandResult.Failure("I couldn't find $name in your contacts.")
            val top = found.first().score
            val ids = found.filter { it.score >= top - 0.02 }.map { it.contact.id }.toSet()
            keys = ctx.contacts.all().filter { it.id in ids }.map { CallText.numberKey(it.number) }.toSet()
            who = found.first().contact.name
        }
        val sms = SmsActions.inbox(ctx, limit = 1, fromKeys = keys).firstOrNull()
            ?: return CommandResult.Success("No messages from $who.")
        return readOne(sms, ctx)
    }

    private suspend fun unread(ctx: HandlerContext): CommandResult {
        val list = SmsActions.inbox(ctx, limit = 6, unreadOnly = true)
        if (list.isEmpty()) return CommandResult.Success("No new text messages.")
        if (list.size == 1) return readOne(list[0], ctx, prefix = "One new message. ")
        val now = System.currentTimeMillis()
        val shown = list.take(3).map { m ->
            "From ${CallActions.displayName(m.address, ctx)}, ${CallText.spokenWhen(m.date, now)}: ${CallText.forSpeech(m.body, 160)}"
        }
        val count = if (list.size > 5) "more than 5" else list.size.toString()
        val speech = "You have $count new messages. " + shown.joinToString(". ") + "."
        return CommandResult.Success(speech, "$count new messages\n\n" + shown.joinToString("\n\n"))
    }

    private suspend fun readOne(m: SmsActions.Sms, ctx: HandlerContext, prefix: String = ""): CommandResult {
        val who = CallActions.displayName(m.address, ctx)
        val text = "${prefix}From $who, ${CallText.spokenWhen(m.date, System.currentTimeMillis())}: ${CallText.forSpeech(m.body)}"
        if (!CallText.isDialable(m.address)) return CommandResult.Success(text, "$prefix$who: ${m.body}")
        val target = CallActions.Target(who, m.address)
        return CommandResult.FollowUp("$text. Reply?") { answer, c -> reply(answer, target, c) }
    }

    private val REPLY = Templates(
        "[(yes|yeah|haan|ok|okay)] (reply|say|send|write|answer|tell (him|her|them)|bolo|likho) [(with|that|saying|ki)] {message}",
        "(yes|yeah|haan|ok|okay) {message}",
    )

    private suspend fun reply(answer: Command, target: CallActions.Target, ctx: HandlerContext): CommandResult {
        val slots = REPLY.match(answer.text)
        if (slots != null) {
            val msg = CallText.original(answer.raw, slots.getValue("message"), isLast = true)
            return SmsActions.send(ctx, target, msg)
        }
        if (answer.text.matches(YES) || answer.text == "reply") {
            return CommandResult.FollowUp("What should I say to ${target.name}?") { a, c ->
                SmsActions.send(c, target, a.raw.trim().ifEmpty { a.text })
            }
        }
        if (answer.text.matches(Regex("^(call|call (him|her|them)|call back)( on speaker)?$"))) {
            return CallActions.placeCall(ctx, target.number, target.name, answer.text.contains("speaker"))
        }
        return CommandResult.Success("Okay, no reply.")
    }
}

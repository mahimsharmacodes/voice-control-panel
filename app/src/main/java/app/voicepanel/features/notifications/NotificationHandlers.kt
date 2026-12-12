package app.voicepanel.features.notifications

import app.voicepanel.core.Command
import app.voicepanel.core.CommandResult
import app.voicepanel.core.HandlerContext
import app.voicepanel.core.Match
import app.voicepanel.core.TemplateHandler
import app.voicepanel.notifications.PanelNotificationListener

/** "read my notifications", "read my WhatsApp notifications", "any new notifications". */
object ReadNotificationsHandler : TemplateHandler(
    "(read|check|tell me|say) [out] [all] [my] [(new|latest|recent|unread)] notifications",
    "(what are|show) [all] [my] [(new|latest|recent|unread)] notifications",
    "[(are there|do i have)] any [new] notifications",
    "do i have [any] [new] notifications",
    "what notifications do i have",
    "[mere] [saare] notifications (padho|sunao|batao|dikhao)",
    "(read|check|tell me) [my] [(new|latest|recent|unread)] notifications from {app}",
    "(read|check|tell me) [my] [(new|latest|recent|unread)] {app} notifications",
    "any [new] {app} notifications",
    "{app} [ke] notifications (padho|sunao|batao)",
) {
    override val id = "notifications.read"
    override val examples = listOf("read my notifications", "read my WhatsApp notifications")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val all = NotificationSource.read(ctx)
        val app = match["app"]
        val notes = all.map { it.first }.let { if (app != null) Notes.fromApp(it, app) else it }
        val what = if (app != null) "$app notifications" else "notifications"
        val summary = Notes.summary(notes, what)
        val shown = if (notes.isEmpty()) summary
        else Notes.dedupe(notes).joinToString("\n") { "• " + Notes.line(it) }

        val replyable = Notes.dedupe(notes.filter { it.canReply }).take(Notes.MAX_READ)
        if (replyable.isEmpty()) return CommandResult.Success(summary, shown)
        val items = all.toMap()
        return CommandResult.FollowUp("$summary Want to reply? Say a name and your message, or say no.") { answer, c ->
            val target = Notes.splitReply(Notes.stripReplyWords(answer.text), replyable)
            when {
                target == null -> CommandResult.Failure("Sorry, I didn't catch who to reply to.")
                target.message.isEmpty() -> askMessage(target.note, items.getValue(target.note))
                else -> send(c, target.note, items.getValue(target.note), target.message)
            }
        }
    }
}

/** "reply to Rahul I'm on my way", "reply to mom saying ok", "rahul ko reply karo". */
object ReplyHandler : TemplateHandler(
    "(reply|respond|answer) [back] to {rest}",
    "(reply|respond) [back]",
    "{name} ko reply (karo|kar do|bhejo|do) [{message}]",
) {
    override val id = "notifications.reply"
    override val examples = listOf("reply to Rahul I'm on my way")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val pairs = NotificationSource.read(ctx).filter { it.first.canReply }
        if (pairs.isEmpty()) return CommandResult.Failure("There's no message I can reply to right now.")
        val items = pairs.toMap()
        val replyable = Notes.dedupe(pairs.map { it.first })

        val name = match["name"]
        val rest = match["rest"]
        val target: Notes.Target? = when {
            name != null -> Notes.findByName(name, replyable)?.let { Notes.Target(it, match["message"].orEmpty(), 1.0) }
            rest != null -> Notes.splitReply(rest, replyable)?.let { it.copy(message = Notes.stripConnector(it.message)) }
            else -> Notes.Target(replyable.first(), "", 1.0) // "reply": newest message
        }
        if (target == null) {
            val who = name ?: rest!!.split(' ').first()
            val options = replyable.take(3).joinToString(", or ") { Notes.cleanTitle(it.title) }
            return CommandResult.Failure("I couldn't find a message from $who. You can reply to $options.")
        }
        val item = items.getValue(target.note)
        return if (target.message.isBlank()) askMessage(target.note, item)
        else send(ctx, target.note, item, target.message)
    }
}

/** "clear my notifications", "clear WhatsApp notifications". */
object ClearNotificationsHandler : TemplateHandler(
    "(clear|dismiss|remove|delete) [all] [my] notifications",
    "(clear|dismiss|remove|delete) [all] [my] {app} notifications",
    "[saare] notifications (clear|hata) (karo|do)",
) {
    override val id = "notifications.clear"
    override val examples = listOf("clear my notifications")

    override suspend fun execute(command: Command, match: Match, ctx: HandlerContext): CommandResult {
        val app = match["app"] ?: run {
            NotificationSource.dismissAll(ctx)
            return CommandResult.Success("Cleared your notifications.")
        }
        val notes = Notes.fromApp(NotificationSource.read(ctx).map { it.first }, app)
        if (notes.isEmpty()) return CommandResult.Failure("You have no $app notifications.")
        NotificationSource.dismiss(ctx, notes.map { it.key })
        return CommandResult.Success("Cleared ${notes.size} ${notes.first().app} notifications.")
    }
}

private fun askMessage(note: Note, item: PanelNotificationListener.Item): CommandResult {
    val who = Notes.cleanTitle(note.title)
    return CommandResult.FollowUp("What should I say to $who?") { answer, c ->
        send(c, note, item, answer.raw.trim())
    }
}

private fun send(ctx: HandlerContext, note: Note, item: PanelNotificationListener.Item, message: String): CommandResult {
    val who = Notes.cleanTitle(note.title)
    if (message.isBlank()) return CommandResult.Failure("I didn't hear a message, so nothing was sent.")
    return if (NotificationSource.reply(ctx, item, message)) {
        CommandResult.Success("Replied to $who on ${note.app}.", "Replied to $who (${note.app}): $message")
    } else {
        CommandResult.Failure("I couldn't reply to $who. The message may have been dismissed.")
    }
}

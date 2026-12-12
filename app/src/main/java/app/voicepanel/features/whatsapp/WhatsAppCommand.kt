package app.voicepanel.features.whatsapp

import app.voicepanel.core.Templates

/**
 * Pure text parsing for WhatsApp commands (no Android calls, unit-tested).
 *
 * Three shapes:
 *  - [Kind.SEND] with separate name and message slots ("send hi to rahul on whatsapp").
 *  - [Kind.SEND_SPLIT] where the name and message run together ("whatsapp rahul i am late").
 *    The split is decided later against the contact list, see [NameSplitter].
 *  - [Kind.OPEN_CHAT]: just open the chat ("open whatsapp chat with rahul").
 */
data class WhatsAppCommand(
    val kind: Kind,
    /** Contact name (SEND, OPEN_CHAT) or name + message words (SEND_SPLIT). */
    val target: String,
    /** Normalized message, null when it still has to be asked for or split off. */
    val message: String?,
    /** True when the user said "WhatsApp Business". */
    val business: Boolean,
    /** True when [message] is the last slot of the phrase (its tail can be taken from the raw text). */
    val messageIsLast: Boolean,
) {
    enum class Kind { SEND, SEND_SPLIT, OPEN_CHAT }

    companion object {
        // "whatsapp" as the recognizer tends to write it. TextNormalizer already joins "whats app".
        private const val WA = "(whatsapp|whatsup|watsapp|watsup)"
        private const val ON = "(on|via|through|over|in|using|by)"
        // Separators between name and message. Words that often occur inside a message ("that",
        // "says") are left out so the name slot can't swallow part of the message.
        private const val SAYING = "(saying|that says|which says|and say|and tell (him|her|them)|to say)"

        /** Name and message in separate slots; message is the last slot. */
        private val sendNameFirst = Templates(
            "(send|write) [a] $WA [(message|text|msg)] to {name} $SAYING {message}",
            "$WA {name} $SAYING {message}",
            "(tell|ask|message|text) {name} $ON $WA [that] {message}",
            "$ON $WA (tell|ask|message|text) {name} [that] {message}",
            // Hinglish (Roman script): "rahul ko whatsapp karo ki main late hoon"
            "{name} ko $WA (karo|kar do|bhejo|bhej do|pe bolo|par bolo|pe likho|par likho|pe bhejo|par bhejo) [(ki|ke)] {message}",
            "$WA (pe|par) {name} ko [(bolo|likho|bhejo)] [(ki|ke)] {message}",
        )

        /** Message before name ("send hi to rahul on whatsapp"). */
        private val sendMessageFirst = Templates(
            "(send|text|write|message) {message} to {name} $ON $WA",
            "$ON $WA (send|text|write) {message} to {name}",
            "{name} ko $WA (pe|par) {message} (bhejo|bhej do|likho|bolo|bol do)",
        )

        /** One slot holding name + message, split against contacts later. */
        private val sendSplit = Templates(
            "(send|write) [a] $WA [(message|text|msg)] to {rest}",
            "(send|write) [a] $WA [(message|text|msg)] {rest}",
            "(message|text|msg) {rest} $ON $WA",
            "$WA [(message|text|msg)] [to] {rest}",
        )

        private val openChat = Templates(
            "open [(the|a|my)] $WA (chat|conversation) (with|of|for) {name}",
            "open [(the|a|my)] (chat|conversation) (with|of|for) {name} $ON $WA",
            "open {name} [(chat|conversation)] $ON $WA",
            "{name} ka $WA chat (kholo|khol do|open karo)",
        )

        /** Words right after "whatsapp" that belong to other commands (calls, opening the app). */
        private val notOurs = listOf("call ", "voice call", "video call", "status", "web", "settings")

        private val businessWords = Regex("\\b(whatsapp|whatsup|watsapp) business\\b|\\bbusiness (whatsapp|whatsup|watsapp)\\b")

        /** Parse a normalized command; null when it isn't a WhatsApp message/chat command. */
        fun parse(text: String): WhatsAppCommand? {
            val business = businessWords.containsMatchIn(text)
            val t = if (business) text.replace(businessWords, "whatsapp") else text

            openChat.match(t)?.let { s ->
                return WhatsAppCommand(Kind.OPEN_CHAT, s.getValue("name"), null, business, false)
            }
            sendNameFirst.match(t)?.let { s ->
                return WhatsAppCommand(Kind.SEND, s.getValue("name"), s.getValue("message"), business, true)
            }
            sendMessageFirst.match(t)?.let { s ->
                return WhatsAppCommand(Kind.SEND, s.getValue("name"), s.getValue("message"), business, false)
            }
            sendSplit.match(t)?.let { s ->
                val rest = s.getValue("rest")
                if (notOurs.any { rest == it.trim() || rest.startsWith(it) }) return null
                return WhatsAppCommand(Kind.SEND_SPLIT, rest, null, business, true)
            }
            return null
        }
    }
}

package com.spacegoose.carlauncher.notifications

/** A text message from a messaging app's notification, for a chip and read-aloud. */
data class IncomingMessage(
    /** The notification's key: replies and dismissals go through it. */
    val key: String,
    val packageName: String,
    val appLabel: String,
    val sender: String,
    val text: String,
    val postedAt: Long,
    /** Whether the app offers an inline reply, so quick replies can be sent. */
    val canReply: Boolean,
)

/** An incoming call, from the phone app's ringing notification. */
data class IncomingCall(val key: String, val caller: String, val appLabel: String, val canAnswer: Boolean)

/** Pure rules for messages and calls. */
object Messages {
    /** Short replies that are safe to send with one tap while driving. */
    val QUICK_REPLIES = listOf(
        "Driving, I'll reply soon.",
        "On my way!",
        "Can't talk, I'll call you back.",
        "👍",
    )

    /** A chip stays this long, unless the app removes the notification first. */
    const val SHOW_FOR_MS = 10 * 60_000L

    /** At most this many message chips at once, newest first. */
    const val MAX_SHOWN = 2

    val KNOWN_APPS = setOf(
        "com.google.android.apps.messaging",
        "com.android.mms",
        "com.samsung.android.messaging",
        "com.whatsapp",
        "com.whatsapp.w4b",
        "org.telegram.messenger",
        "org.thoughtcrime.securesms",
        "com.facebook.orca",
        "com.discord",
        "com.google.android.apps.googlevoice",
    )

    fun isMessage(packageName: String, category: String?): Boolean =
        category == android.app.Notification.CATEGORY_MESSAGE || packageName in KNOWN_APPS

    fun isCall(category: String?): Boolean = category == android.app.Notification.CATEGORY_CALL

    /** Group summaries like "3 new messages" carry no message of their own. */
    fun isSummaryText(text: String): Boolean =
        Regex("""^\d+\s+(new\s+)?messages?(\s+from\s+\d+\s+chats?)?$""", RegexOption.IGNORE_CASE).matches(text.trim())

    /** What the car says out loud. */
    fun spoken(m: IncomingMessage): String = "${m.sender} says: ${m.text}"

    /** Which of a call notification's buttons answers and which declines, by their labels. */
    fun callActionRole(title: String): CallRole? {
        val t = title.trim().lowercase()
        return when {
            t.startsWith("answer") || t == "accept" || t.startsWith("pick up") -> CallRole.ANSWER
            t.startsWith("decline") || t.startsWith("reject") || t.startsWith("hang up") || t == "end call" || t == "dismiss" -> CallRole.DECLINE
            else -> null
        }
    }

    /** Newest first, recent only, one chip per conversation, at most [MAX_SHOWN]. */
    fun forDisplay(all: List<IncomingMessage>, now: Long): List<IncomingMessage> =
        all.filter { now - it.postedAt < SHOW_FOR_MS }
            .sortedByDescending { it.postedAt }
            .distinctBy { it.packageName to it.sender }
            .take(MAX_SHOWN)
}

enum class CallRole { ANSWER, DECLINE }

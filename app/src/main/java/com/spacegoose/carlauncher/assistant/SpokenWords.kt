package com.spacegoose.carlauncher.assistant

/** Making sense of spoken names and answers. Pure, so it can be unit tested. */
object SpokenWords {
    private val YES = setOf("yes", "yeah", "yep", "yup", "sure", "ok", "okay", "confirm", "correct")
    private val YES_PHRASES = setOf("do it", "go ahead", "send it", "call them", "please do", "that's right", "sounds good")
    private val NO = setOf("no", "nope", "nah", "cancel", "stop", "don't", "dont", "not", "never", "wait", "wrong")

    /**
     * Whether [said] is a yes or a no; null when it's neither. Any word that could mean no wins, and a yes has to be
     * the first thing said, so a stray sentence never confirms anything.
     */
    fun yesOrNo(said: String): Boolean? {
        val clean = said.lowercase().replace('’', '\'').replace(Regex("[^\\p{L}\\p{N}' ]"), " ").replace(Regex("\\s+"), " ").trim()
        val words = clean.split(' ')
        return when {
            words.any { it in NO } -> false
            words.first() in YES || YES_PHRASES.any { clean == it || clean.startsWith("$it ") } -> true
            else -> null
        }
    }

    /**
     * The entries of [all] whose name best fits [said]: the same name, else names holding every word said, else none.
     * More than one means it isn't clear which was meant.
     */
    fun <T> match(said: String, all: List<T>, name: (T) -> String): List<T> {
        val wanted = words(said)
        if (wanted.isEmpty()) return emptyList()
        val same = all.filter { words(name(it)) == wanted }
        if (same.isNotEmpty()) return same
        return all.filter { words(name(it)).containsAll(wanted) }
    }

    /** [said] as a phone number to dial, or null when it's a name. */
    fun phoneNumber(said: String): String? {
        val compact = said.filterNot { it in " -().\u00A0" }
        return compact.takeIf { Regex("\\+?[0-9*#]{3,15}").matches(it) }
    }

    private fun words(s: String) = s.lowercase().split(Regex("[^\\p{L}\\p{N}]+")).filter { it.isNotEmpty() }
}

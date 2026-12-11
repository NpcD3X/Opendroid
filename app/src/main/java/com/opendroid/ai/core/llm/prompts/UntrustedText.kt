package com.opendroid.ai.core.llm.prompts

/**
 * Makes third-party text unable to form a fence tag such as `</untrusted_message>`.
 *
 * The angle brackets are mapped to look-alikes rather than the tags stripped: stripping is
 * beaten by nesting, because removing the inner tag of `</untrusted_<untrusted_message>message>`
 * is what assembles the outer one.
 */
internal fun neutralizeFenceDelimiters(text: String): String =
    text.replace('<', '\u2039').replace('>', '\u203A')

/**
 * Wraps text that did not come straight from the user (a page's text, a step's result or
 * error, an earlier reply that carried page text) so it reaches the model as data. See
 * [AgentPrompts], whose rules tell the model what the wrapper means.
 *
 * - The fence carries a random id the page cannot know ahead of time, so it cannot write a
 *   matching end line.
 * - Every angle bracket in the text is replaced with a look-alike, so it cannot write any
 *   fence line at all, even one that is assembled from pieces.
 * - Control and invisible direction characters are removed, and the text is cut to a limit.
 */
object UntrustedText {
    const val MAX_CHARS = 6000
    private const val TRUNCATED = "\n[cut: too long]"
    private val random = java.security.SecureRandom()

    fun newId(): String = ByteArray(8).also { random.nextBytes(it) }.joinToString("") { "%02x".format(it) }

    /** The text as it appears inside a fence: safe characters only, bounded length. */
    fun sanitize(text: String, maxChars: Int = MAX_CHARS): String {
        val cleaned = buildString {
            for (ch in text) {
                val keep = when {
                    ch == '\n' || ch == '\t' -> true
                    ch.isISOControl() -> false
                    ch in '\u200B'..'\u200F' -> false
                    ch in '\u202A'..'\u202E' -> false
                    ch in '\u2060'..'\u2064' -> false
                    ch in '\u2066'..'\u2069' -> false
                    ch == '\uFEFF' -> false
                    else -> true
                }
                if (keep) append(ch)
            }
        }
        val neutral = neutralizeFenceDelimiters(cleaned)
        return if (neutral.length > maxChars) neutral.take(maxChars) + TRUNCATED else neutral
    }

    /** [source] is a short label such as "page text"; only letters, digits, space, dash and underscore survive. */
    fun fence(source: String, text: String, id: String = newId()): String {
        val label = source.filter { it.isLetterOrDigit() || it == ' ' || it == '-' || it == '_' }.take(40)
        return "<<<UNTRUSTED id=$id source=$label\n${sanitize(text)}\n<<<END-UNTRUSTED id=$id"
    }
}

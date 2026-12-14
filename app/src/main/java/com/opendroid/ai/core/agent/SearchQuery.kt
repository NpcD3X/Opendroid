package com.opendroid.ai.core.agent

import com.opendroid.ai.data.models.PlanStep

/**
 * Rules for the SEARCH action. A search is words only, typed into Firefox's own field. It is
 * never a web address and never a way to launch anything, so anything that looks like an address
 * or a scheme is refused, and the step takes no parameter except the query.
 */
internal object SearchQuery {
    const val MAX_LENGTH = 200

    private val SCHEMES = listOf(
        "://", "javascript:", "data:", "file:", "about:", "content:", "view-source:", "intent:",
        "http:", "https:", "mailto:", "tel:", "sms:", "market:", "blob:", "ftp:", "chrome:", "moz-extension:"
    )

    // a.b.tld, with optional port or path, and bare IPv4 addresses
    private val BARE_ADDRESS = Regex(
        """(^|\s)(www\.|[a-z0-9-]+(\.[a-z0-9-]+)*\.[a-z]{2,})(:\d+)?(/\S*)?(\s|$)|(^|\s)\d{1,3}(\.\d{1,3}){3}(:\d+)?(/\S*)?(\s|$)""",
        RegexOption.IGNORE_CASE
    )

    /** Null when the query is acceptable, otherwise a plain sentence for the user. */
    fun validate(query: String?): String? {
        if (query == null || query.isBlank()) return "A search needs some words to search for."
        if (query.length > MAX_LENGTH) return "A search can be at most $MAX_LENGTH characters. This one is ${query.length}."
        if (query.any { it.isISOControl() }) return "A search cannot contain control characters or line breaks."
        if (query.any { isInvisibleFormatChar(it) }) {
            return "A search cannot contain hidden characters. This one contains: \"${visibleText(query)}\"."
        }
        val lower = query.lowercase()
        // Also with all spaces removed, so "java script :" cannot slip through as words.
        val squashed = lower.filterNot { it.isWhitespace() }
        if (SCHEMES.any { lower.contains(it) || squashed.contains(it) } || BARE_ADDRESS.containsMatchIn(lower)) {
            return "A search is words only. I won't type a web address or a link."
        }
        return null
    }

    /** A SEARCH step has exactly one parameter, the query. */
    fun validateParams(params: Map<String, String>): String? {
        val extra = params.keys - "query"
        if (extra.isNotEmpty()) return "A search takes only the words to search for."
        return validate(params["query"])
    }
}

/** What one task may do: enough for ten searches with an open, a wait and a summary, and no more. */
internal object PlanLimits {
    /** 12 searches: ten asked for, plus two spare for a retried phrase. */
    const val MAX_SEARCHES = 12

    /** 30 steps: 12 searches, an open, a wait and a summary use 15; the rest is room for scrolls, clicks and notes. */
    const val MAX_STEPS = 30

    /** The refusal for a plan that is too big or has a bad search, or null. Checked before the card exists. */
    fun refusal(steps: List<PlanStep>): String? {
        if (steps.size > MAX_STEPS) return "That's more than I do in one task. Try $MAX_STEPS steps or fewer."
        val searches = steps.filter { it.action.trim().equals("SEARCH", ignoreCase = true) }
        if (searches.size > MAX_SEARCHES) return "That's more than I do in one task. Try $MAX_SEARCHES searches or fewer."
        searches.forEach { step ->
            SearchQuery.validateParams(step.params)?.let { return "I won't run that plan. $it" }
        }
        return null
    }
}

/** What Firefox shows when a search cannot be read: a welcome screen, a cookie banner or an error page. */
internal object SearchPageCheck {
    enum class Problem(val message: String) {
        FIRST_RUN("Firefox is showing a welcome or restore-tabs screen. Close it yourself, then ask again. I did not tap anything for you."),
        COOKIE_BANNER("The page is asking about cookies. Deal with it yourself, then ask again. I did not tap anything for you."),
        ERROR_PAGE("Firefox could not load the page (an error page or no connection). Check the connection, then ask again."),
        NOTHING("I could not read any text from Firefox after the search.")
    }

    private val FIRST_RUN = listOf("welcome to firefox", "restore tabs", "restore your tabs", "restore previous session")
    private val COOKIES = listOf("accept all cookies", "reject all cookies", "cookie settings", "we use cookies", "manage cookies")
    private val ERRORS = listOf(
        "problem loading page", "server not found", "unable to connect", "can't connect to the server",
        "this site can't be reached", "secure connection failed", "the connection has timed out", "you're offline"
    )

    fun problemIn(text: String): Problem? {
        val t = text.trim().lowercase()
        if (t.isEmpty() || t == "no text visible on screen") return Problem.NOTHING
        return when {
            FIRST_RUN.any { t.contains(it) } -> Problem.FIRST_RUN
            ERRORS.any { t.contains(it) } -> Problem.ERROR_PAGE
            COOKIES.any { t.contains(it) } -> Problem.COOKIE_BANNER
            else -> null
        }
    }
}

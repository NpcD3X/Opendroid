package com.opendroid.ai.core.llm

/**
 * How much page text one page, and one whole task, may keep. Counted with [PromptBudget], the
 * same estimate used for everything sent to a model, so the text can never grow a prompt past what
 * was planned for. Text over the limit is cut and the result says so, so the model and the summary
 * both know the text is partial. Page text stays untrusted and live-only: it is never stored.
 */
class PageTextBudget(
    val perPageTokens: Int = PER_PAGE_TOKENS,
    val perTaskTokens: Int = PER_TASK_TOKENS
) {
    private var usedTokens = 0

    @Synchronized
    fun reset() {
        usedTokens = 0
    }

    /** What is kept of one page, with a sentence at the end when something was cut. */
    @Synchronized
    fun take(text: String): String {
        val allowed = minOf(perPageTokens, perTaskTokens - usedTokens)
        if (allowed <= 0) return OVER_TASK_NOTE
        val kept = PromptBudget.takeFirstTokens(text, allowed)
        usedTokens += PromptBudget.estimateTokens(kept)
        return if (kept.length < text.length) kept + "\n" + CUT_NOTE else kept
    }

    companion object {
        /** About 4,500 plain characters: a results page's useful part. */
        const val PER_PAGE_TOKENS = 1_500

        /** Room for twelve searches at roughly 670 tokens each. */
        const val PER_TASK_TOKENS = 8_000

        const val CUT_NOTE = "[Page text was cut to fit the limit; only the first part is kept.]"
        const val OVER_TASK_NOTE = "[Page text not kept: this task has used up its page text limit.]"
    }
}

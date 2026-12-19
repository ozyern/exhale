package com.ozyern.exhale.lyrics

/**
 * Finds the block some lyric files open with: the title, the writers, the label, the site they came
 * from. Only the run at the very top counts, so a sung line that happens to read like a credit is
 * safe further down.
 */
object OpeningCredits {
    /** How many of [lines] to leave off the front. Never all of them. */
    fun count(lines: List<String>): Int {
        val told = lines.withIndex().filter { (_, text) -> text.isNotBlank() && text.trim() != "♪" }
        fun credit(at: Int) = told.getOrNull(at)?.let { isCredit(it.value.trim()) } == true
        // A bare "Title - Artist" counts only with a credit right under it.
        var end = if (!credit(0) && credit(1) && TITLE.matches(told[0].value.trim())) 1 else 0
        while (credit(end)) end++
        return if (end == 0 || end >= told.size) 0 else told[end - 1].index + 1
    }

    private fun isCredit(line: String) = LABELLED.containsMatchIn(line) || BY.containsMatchIn(line) || TAG.matches(line)

    private const val ROLE =
        "lyrics?|lyricists?|songwriters?|writers?|composers?|music|music director|singers?|artists?|vocals?|vocalists?|" +
            "arrangers?|arrangement|(?:executive |co-?)?producers?|programming|label|music label|publishers?|" +
            "mix(?:ing|ed)?(?: engineer)?|master(?:ing|ed)?(?: engineer)?|song(?: name| title)?|title|track|album|movie|film|" +
            "starring|director|source|provider|isrc|copyright"

    private val TITLE = Regex(".+\\s[-–—|]\\s.+")
    private val LABELLED = Regex(
        "^(?:(?:$ROLE)(?:\\s*(?:&|and|,|/)\\s*(?:$ROLE))*|作?[词詞]|作?曲|[编編]曲|[词詞]曲|[制製]作人?|[监監][制製]|混音|母[带帶]|" +
            "[录錄]音|和[声聲]|吉他|[贝貝]斯|鼓|[发發]行|出品|演唱|原唱|歌手|OP|SP)\\s*[:：]",
        RegexOption.IGNORE_CASE,
    )
    private val BY = Regex(
        "^(?:(?:lyrics?|music|written|composed|arranged|produced|sung|performed|mixed|mastered|published|synced|transcribed)" +
            "(?:\\s*(?:&|and|,)\\s*(?:lyrics?|music|written|composed|arranged|produced))*\\s+by\\b|lyrics? (?:from|provided|powered|licensed)\\b|[©℗])",
        RegexOption.IGNORE_CASE,
    )
    private val TAG = Regex("\\[(?:ti|ar|al|au|by|re|ve|length|offset|id|la):.*]", RegexOption.IGNORE_CASE)
}

package com.ozyern.exhale.search

/** Titles and queries reduced to what people mean by them, so they can be compared. */
object SearchText {
    private val bracketed = Regex("""[(\[{][^)\]}]*[)\]}]""")
    private val trailingPart = Regex("""\s[-–—|]\s+(.+)$""")
    private val featuring = Regex("""\s(feat|ft|featuring)\b\.?.*$""", RegexOption.IGNORE_CASE)
    private val spaces = Regex("""\s+""")

    /** Words that describe a release without making it a different recording. */
    private val packaging = setOf(
        "official", "video", "audio", "music", "lyric", "lyrics", "lyrical", "visualizer", "visualiser", "mv",
        "hd", "hq", "4k", "remaster", "remastered", "full", "song", "explicit", "clean", "version", "original",
        "feat", "ft", "featuring", "with", "from", "prod", "bonus", "track", "deluxe", "single", "album",
    )

    private val folds: Map<Char, String> = buildMap {
        fun fold(from: String, to: String) = from.forEach { put(it, to) }
        fold("àáâãäåāăąǎ", "a"); fold("çćĉċč", "c"); fold("ďđð", "d"); fold("èéêëēĕėęě", "e")
        fold("ĝğġģ", "g"); fold("ĥħ", "h"); fold("ìíîïĩīĭįıǐ", "i"); fold("ĵ", "j"); fold("ķ", "k")
        fold("ĺļľŀł", "l"); fold("ñńņňŉ", "n"); fold("òóôõöøōŏőǒ", "o"); fold("ŕŗř", "r")
        fold("śŝşšș", "s"); fold("ţťŧț", "t"); fold("ùúûüũūŭůűųǔ", "u"); fold("ŵ", "w"); fold("ýÿŷ", "y")
        fold("źżž", "z"); fold("ß", "ss"); fold("æ", "ae"); fold("œ", "oe"); fold("þ", "th")
        fold("$", "s")
    }

    /** Lowercase, without accents or punctuation. Vowel signs of Indic scripts are letters here. */
    fun normalize(text: String): String {
        val out = StringBuilder(text.length)
        for (raw in text.lowercase()) {
            val folded = folds[raw]
            when {
                folded != null -> out.append(folded)
                raw == '&' -> out.append(" and ")
                raw == '\'' || raw == '’' || raw in '\u0300'..'\u036F' -> Unit
                raw.isLetterOrDigit() || raw.category in marks -> out.append(raw)
                else -> out.append(' ')
            }
        }
        return out.toString().replace(spaces, " ").trim()
    }

    private val marks = setOf(CharCategory.NON_SPACING_MARK, CharCategory.COMBINING_SPACING_MARK)

    fun tokens(text: String): List<String> = normalize(text).split(' ').filter { it.isNotEmpty() }

    /**
     * A title without its packaging: "Espresso (Official Video)" and "Espresso - Remastered 2011"
     * are both "espresso". What makes it another recording ("Slowed", "Live") stays.
     */
    fun coreTitle(title: String): String {
        var core = bracketed.replace(title) { if (isPackaging(it.value)) " " else it.value }
        trailingPart.find(core)?.let { if (isPackaging(it.groupValues[1])) core = core.removeRange(it.range) }
        core = featuring.replace(core, "")
        return normalize(core).ifEmpty { normalize(title) }
    }

    private fun isPackaging(part: String): Boolean {
        val words = tokens(part)
        if (words.isEmpty()) return true
        if (words.first() in setOf("feat", "ft", "featuring", "with", "from", "prod")) return true
        return words.any { it in packaging } && words.all { it in packaging || it.toIntOrNull() != null }
    }

    /** Optimal string alignment distance: a swapped pair of letters is one slip, not two. */
    fun distance(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty() || b.isEmpty()) return maxOf(a.length, b.length)
        var beforeLast = IntArray(b.length + 1)
        var last = IntArray(b.length + 1) { it }
        var row = IntArray(b.length + 1)
        for (i in 1..a.length) {
            row[0] = i
            for (j in 1..b.length) {
                val swap = if (a[i - 1] == b[j - 1]) 0 else 1
                row[j] = minOf(last[j] + 1, row[j - 1] + 1, last[j - 1] + swap)
                if (i > 1 && j > 1 && a[i - 1] == b[j - 2] && a[i - 2] == b[j - 1]) {
                    row[j] = minOf(row[j], beforeLast[j - 2] + 1)
                }
            }
            val spare = beforeLast
            beforeLast = last
            last = row
            row = spare
        }
        return last[b.length]
    }

    /** How surely [typed] means [word]: 1 the same, then a prefix, then a slip of the finger, else 0. */
    fun similarity(typed: String, word: String): Float {
        if (typed == word) return 1f
        if (word.startsWith(typed)) return 0.8f + 0.15f * typed.length / word.length
        if (typed.length < 4 || word.length < 3) return 0f
        val ratio = 1f - distance(typed, word).toFloat() / maxOf(typed.length, word.length)
        return if (ratio >= 0.7f) ratio * 0.9f else 0f
    }
}

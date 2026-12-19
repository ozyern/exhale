package com.ozyern.exhale.utils

import com.ozyern.exhale.lyrics.LyricsUtils
import java.text.Normalizer
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap

private val MARKS = Regex("\\p{M}+")
private val GAPS = Regex("[\\s\\p{Punct}]+")

/** [text] with case, accents and spacing taken out, so "beyonce" is Beyoncé and "nihao" is "ni hao". */
internal fun foldForSearch(text: String): String =
    Normalizer.normalize(text, Normalizer.Form.NFKD)
        .replace(MARKS, "")
        .lowercase(Locale.ROOT)
        .replace("ß", "ss").replace('ø', 'o').replace('ł', 'l').replace('đ', 'd').replace('ı', 'i')
        .replace(GAPS, "")

/** The ways a title may be typed: as written, and in Latin letters when it is Japanese, Korean or Chinese. */
internal object SearchSpellings {
    private val known = ConcurrentHashMap<String, List<String>>()

    suspend fun of(title: String): List<String> = known[title] ?: spell(title).also { known[title] = it }

    private suspend fun spell(title: String): List<String> = buildList {
        add(title)
        // Characters with no kana may be either language's, so both readings count.
        if (LyricsUtils.isChinese(title)) add(LyricsUtils.romanizeChinese(title))
        if (LyricsUtils.isJapanese(title)) add(LyricsUtils.romanizeJapanese(title))
        if (LyricsUtils.isKorean(title)) add(LyricsUtils.romanizeKorean(title))
    }.map(::foldForSearch).filter { it.isNotEmpty() }.distinct()
}

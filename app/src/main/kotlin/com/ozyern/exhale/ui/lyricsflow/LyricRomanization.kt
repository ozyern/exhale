/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.ui.lyricsflow

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import com.ozyern.exhale.constants.LyricsRomanizeAsMainKey
import com.ozyern.exhale.constants.LyricsRomanizeBelarusianKey
import com.ozyern.exhale.constants.LyricsRomanizeBulgarianKey
import com.ozyern.exhale.constants.LyricsRomanizeChineseKey
import com.ozyern.exhale.constants.LyricsRomanizeHindiKey
import com.ozyern.exhale.constants.LyricsRomanizeJapaneseKey
import com.ozyern.exhale.constants.LyricsRomanizeKoreanKey
import com.ozyern.exhale.constants.LyricsRomanizeKyrgyzKey
import com.ozyern.exhale.constants.LyricsRomanizeMacedonianKey
import com.ozyern.exhale.constants.LyricsRomanizePunjabiKey
import com.ozyern.exhale.constants.LyricsRomanizeRussianKey
import com.ozyern.exhale.constants.LyricsRomanizeSerbianKey
import com.ozyern.exhale.constants.LyricsRomanizeUkrainianKey
import com.ozyern.exhale.lyrics.LyricsUtils
import com.ozyern.exhale.utils.rememberPreference
import kotlinx.coroutines.CancellationException

/** Which scripts the reader wants in Latin letters (Settings → Lyrics → Romanization). */
internal data class RomanizationChoice(
    val japanese: Boolean,
    val korean: Boolean,
    val chinese: Boolean,
    val hindi: Boolean,
    val punjabi: Boolean,
    val russian: Boolean,
    val ukrainian: Boolean,
    val serbian: Boolean,
    val bulgarian: Boolean,
    val belarusian: Boolean,
    val kyrgyz: Boolean,
    val macedonian: Boolean,
)

@Composable
internal fun rememberRomanizationChoice(): RomanizationChoice {
    val japanese by rememberPreference(LyricsRomanizeJapaneseKey, true)
    val korean by rememberPreference(LyricsRomanizeKoreanKey, true)
    val chinese by rememberPreference(LyricsRomanizeChineseKey, true)
    val hindi by rememberPreference(LyricsRomanizeHindiKey, true)
    val punjabi by rememberPreference(LyricsRomanizePunjabiKey, true)
    val russian by rememberPreference(LyricsRomanizeRussianKey, true)
    val ukrainian by rememberPreference(LyricsRomanizeUkrainianKey, true)
    val serbian by rememberPreference(LyricsRomanizeSerbianKey, true)
    val bulgarian by rememberPreference(LyricsRomanizeBulgarianKey, true)
    val belarusian by rememberPreference(LyricsRomanizeBelarusianKey, true)
    val kyrgyz by rememberPreference(LyricsRomanizeKyrgyzKey, true)
    val macedonian by rememberPreference(LyricsRomanizeMacedonianKey, true)
    return RomanizationChoice(
        japanese, korean, chinese, hindi, punjabi,
        russian, ukrainian, serbian, bulgarian, belarusian, kyrgyz, macedonian,
    )
}

/** [text] in Latin letters, or null when it is in no script the reader asked to romanize. */
internal suspend fun romanizeLine(text: String, choice: RomanizationChoice): String? = with(LyricsUtils) {
    when {
        text.isBlank() -> null
        choice.japanese && isJapanese(text) && !isChinese(text) -> romanizeJapanese(text)
        choice.korean && isKorean(text) -> romanizeKorean(text)
        choice.chinese && isChinese(text) -> romanizeChinese(text)
        choice.hindi && isHindi(text) -> romanizeHindi(text)
        choice.punjabi && isPunjabi(text) -> romanizePunjabi(text)
        (choice.russian && isRussian(text)) ||
            (choice.ukrainian && isUkrainian(text)) ||
            (choice.serbian && isSerbian(text)) ||
            (choice.bulgarian && isBulgarian(text)) ||
            (choice.belarusian && isBelarusian(text)) ||
            (choice.kyrgyz && isKyrgyz(text)) ||
            (choice.macedonian && isMacedonian(text)) -> romanizeCyrillic(text)
        else -> null
    }?.takeIf { it.isNotBlank() && it != text }
}

/**
 * The lines to draw and what to hang under them, with romanization applied: by default the Latin
 * reading leads and the original script sits small beneath it; with "romanize as main" off, the
 * original leads. Lines in no romanized script are unchanged. Null subLines when nothing was romanized.
 */
@Composable
internal fun rememberRomanizedLines(lines: List<LyricLine>): Pair<List<LyricLine>, List<LyricLine>?> {
    val choice = rememberRomanizationChoice()
    val asMain by rememberPreference(LyricsRomanizeAsMainKey, true)
    val romanized by produceState<List<String?>?>(null, lines, choice) {
        value = null
        value = try {
            lines.map { romanizeLine(it.text, choice) }.takeIf { list -> list.any { it != null } }
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            // A romanizer that fails leaves the lyrics as they are rather than taking them away.
            null
        }
    }
    val readings = romanized?.takeIf { it.size == lines.size } ?: return lines to null
    return if (asMain) {
        // The reading replaces the line's text; its word timings belong to the original script,
        // so the line sweeps as a whole, timed from the original vocal.
        val main = lines.mapIndexed { i, line ->
            readings[i]?.let { line.copy(text = it, words = emptyList(), timingSource = line) } ?: line
        }
        main to lines
    } else {
        lines to lines.mapIndexed { i, line -> readings[i]?.let { line.copy(text = it, words = emptyList()) } ?: line }
    }
}

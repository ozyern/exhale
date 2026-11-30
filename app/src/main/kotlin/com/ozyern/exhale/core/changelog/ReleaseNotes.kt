/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.core.changelog

import android.content.Context
import com.ozyern.exhale.BuildConfig
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL

/** One version's notes, as the changelog page lays them out. */
data class ReleaseNotes(
    val version: String,
    val date: String?,
    val intro: String?,
    val groups: List<NotesGroup>,
)

/** A `###` heading and what sits under it: one glass card on the page. */
data class NotesGroup(val title: String, val blocks: List<NotesBlock>)

sealed interface NotesBlock {
    val text: String

    /** A paragraph that is bold throughout, such as "**Also new**": a heading inside the card. */
    data class Heading(override val text: String) : NotesBlock

    data class Paragraph(override val text: String) : NotesBlock

    data class Bullet(override val text: String) : NotesBlock
}

/**
 * Reads the release-note Markdown the app bundles: `# title`, an `_Released …_` line, an intro,
 * then `###` groups of paragraphs and `- ` bullets (continuation lines indented). Inline `**bold**`
 * is left in the text for the page to draw.
 */
object ReleaseNotesParser {
    private val dateLine = Regex("^_(.+)_$")
    private val boldOnly = Regex("^\\*\\*([^*]+)\\*\\*$")

    fun parse(version: String, markdown: String): ReleaseNotes {
        var date: String? = null
        val intro = StringBuilder()
        val groups = mutableListOf<NotesGroup>()
        var groupTitle: String? = null
        var blocks = mutableListOf<NotesBlock>()
        val paragraph = StringBuilder()
        var bullet: StringBuilder? = null

        fun join(sb: StringBuilder, line: String) {
            if (sb.isNotEmpty()) sb.append(' ')
            sb.append(line.trim())
        }

        fun flush() {
            bullet?.let { if (it.isNotBlank()) blocks += NotesBlock.Bullet(it.toString()) }
            bullet = null
            if (paragraph.isNotBlank()) {
                val text = paragraph.toString()
                when {
                    groupTitle == null -> join(intro, text)
                    else -> blocks += boldOnly.matchEntire(text)
                        ?.let { NotesBlock.Heading(it.groupValues[1].trim()) }
                        ?: NotesBlock.Paragraph(text)
                }
            }
            paragraph.clear()
        }

        fun closeGroup() {
            flush()
            groupTitle?.let { if (blocks.isNotEmpty()) groups += NotesGroup(it, blocks) }
            blocks = mutableListOf()
        }

        for (raw in markdown.lines()) {
            val line = raw.trimEnd()
            val trimmed = line.trim()
            when {
                trimmed.isEmpty() -> flush()
                trimmed.startsWith("### ") -> {
                    closeGroup()
                    groupTitle = trimmed.removePrefix("### ").trim()
                }
                trimmed.startsWith("# ") || trimmed.startsWith("## ") -> flush()
                date == null && groupTitle == null && dateLine.matches(trimmed) -> {
                    flush()
                    date = dateLine.matchEntire(trimmed)!!.groupValues[1].removePrefix("Released ").trim()
                }
                trimmed.startsWith("- ") || trimmed.startsWith("* ") -> {
                    flush()
                    bullet = StringBuilder(trimmed.drop(2).trim())
                }
                bullet != null && raw.startsWith(" ") -> join(bullet!!, trimmed)
                else -> {
                    bullet?.let { if (it.isNotBlank()) blocks += NotesBlock.Bullet(it.toString()) }
                    bullet = null
                    join(paragraph, trimmed)
                }
            }
        }
        closeGroup()
        return ReleaseNotes(version, date, intro.toString().ifBlank { null }, groups)
    }
}

/**
 * Each version's notes, one Markdown file per version in `assets/changelogs/<version>.md`, as
 * 1.0.506 carried them: every build reads its own notes and every earlier one offline. The same
 * files on GitHub win when they can be reached, so a fix to a version's notes needs no update.
 */
object ReleaseNotesSource {
    private const val DIR = "changelogs"
    private const val REMOTE = "https://raw.githubusercontent.com/ozyern/exhale/master/app/src/main/assets/changelogs"

    /** The version this build is, without any suffix. */
    val currentVersion: String get() = BuildConfig.VERSION_NAME.substringBefore('-')

    /** Every version with bundled notes, newest first. */
    fun versions(context: Context): List<String> =
        runCatching { context.assets.list(DIR)?.toList().orEmpty() }.getOrDefault(emptyList())
            .filter { it.endsWith(".md") }
            .map { it.removeSuffix(".md") }
            .sortedWith { a, b -> compareVersions(b, a) }

    fun bundled(context: Context, version: String): String? =
        runCatching { context.assets.open("$DIR/$version.md").bufferedReader().use { it.readText() } }.getOrNull()

    /** The copy on GitHub, or null offline or when there is none. */
    suspend fun remote(version: String): String? = withContext(Dispatchers.IO) {
        runCatching {
            val connection = URL("$REMOTE/$version.md").openConnection() as HttpURLConnection
            connection.connectTimeout = 6_000
            connection.readTimeout = 8_000
            connection.setRequestProperty("User-Agent", "Exhale-Changelog")
            try {
                if (connection.responseCode == 200) connection.inputStream.bufferedReader().use { it.readText() }.takeIf { it.isNotBlank() }
                else null
            } finally {
                connection.disconnect()
            }
        }.getOrNull()
    }

    fun compareVersions(a: String, b: String): Int {
        val x = a.split('.').map { it.toIntOrNull() ?: 0 }
        val y = b.split('.').map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(x.size, y.size)) {
            val c = x.getOrElse(i) { 0 }.compareTo(y.getOrElse(i) { 0 })
            if (c != 0) return c
        }
        return 0
    }
}

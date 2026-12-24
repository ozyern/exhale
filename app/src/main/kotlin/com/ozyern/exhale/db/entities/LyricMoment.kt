/**
 * Convx Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.ozyern.exhale.db.entities

import androidx.compose.runtime.Immutable
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * A passage of lyrics kept from the lyrics view. The song is stored as it was when the passage was
 * kept, so a moment stays readable after the song leaves the library.
 *
 * [lines] holds the passage one line per row; a row holding only [GAP] stands for lines skipped
 * between two picked stretches. [startMs] is where the first line is sung, null for unsynced lyrics.
 */
@Immutable
@Entity(
    tableName = "lyric_moment",
    indices = [Index(value = ["songId"])],
)
data class LyricMoment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: String,
    val title: String,
    val artist: String,
    val album: String? = null,
    val artworkUrl: String? = null,
    val lines: String,
    val startMs: Long? = null,
    val style: String = LyricMomentStyle.Artwork.name,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val lineList: List<String> get() = lines.split('\n')

    companion object {
        const val GAP = "\u2026"
    }
}

/** How a moment's card is drawn in the gallery. */
enum class LyricMomentStyle {
    Artwork,
    Obsidian,
    Gold,
    Emerald;

    companion object {
        fun of(name: String): LyricMomentStyle = entries.firstOrNull { it.name == name } ?: Artwork
    }
}

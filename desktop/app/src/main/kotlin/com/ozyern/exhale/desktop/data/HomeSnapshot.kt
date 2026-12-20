/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.desktop.data

import com.ozyern.exhale.innertube.YouTube
import com.ozyern.exhale.innertube.models.Album
import com.ozyern.exhale.innertube.models.AlbumItem
import com.ozyern.exhale.innertube.models.AlbumReleaseType
import com.ozyern.exhale.innertube.models.Artist
import com.ozyern.exhale.innertube.models.ArtistItem
import com.ozyern.exhale.innertube.models.BrowseEndpoint
import com.ozyern.exhale.innertube.models.PlaylistItem
import com.ozyern.exhale.innertube.models.SongItem
import com.ozyern.exhale.innertube.models.WatchEndpoint
import com.ozyern.exhale.innertube.models.YTItem
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Home as it was last shown, kept on disk so the next launch opens on it at once and the fresh one
 * replaces it when YouTube has answered. One that belongs to other settings (another language, other
 * artists, signed in or out) is never shown.
 */
@Serializable
data class HomeSnapshot(
    val signature: String,
    val recommended: List<Song> = emptyList(),
    val topPicks: List<Pick> = emptyList(),
    val shelves: List<Row> = emptyList(),
    val similarArtists: List<Item> = emptyList(),
    val releases: List<Item> = emptyList(),
    val sections: List<Row> = emptyList(),
) {
    @Serializable
    data class Song(val item: Item, val reason: String)

    @Serializable
    data class Pick(val eyebrow: String, val title: String, val image: String?, val item: Item)

    @Serializable
    data class Row(
        val key: String,
        val label: String?,
        val title: String,
        val items: List<Item>,
        val thumbnail: String? = null,
        val round: Boolean = false,
        val endpoint: BrowseEndpoint? = null,
    )

    @Serializable
    data class Person(val name: String, val id: String?)

    /** Any of the four kinds of thing Home shows, with the fields each has. */
    @Serializable
    data class Item(
        val kind: Char,
        val id: String,
        val title: String,
        val thumbnail: String? = null,
        val explicit: Boolean = false,
        val artists: List<Person>? = null,
        val albumName: String? = null,
        val albumId: String? = null,
        val number: Int? = null,
        val count: Long? = null,
        val text: String? = null,
        val other: String? = null,
        val release: AlbumReleaseType? = null,
        val editable: Boolean = false,
        val play: WatchEndpoint? = null,
        val shuffle: WatchEndpoint? = null,
        val radio: WatchEndpoint? = null,
    ) {
        fun toYTItem(): YTItem = when (kind) {
            SongKind -> SongItem(
                id, title, artists.orEmpty().map { Artist(it.name, it.id) },
                album = albumId?.let { Album(albumName.orEmpty(), it) },
                duration = number, thumbnail = thumbnail.orEmpty(), explicit = explicit, endpoint = play, playCount = count,
            )
            AlbumKind -> AlbumItem(
                browseId = albumId ?: id, playlistId = other.orEmpty(), id = id, title = title,
                artists = artists?.map { Artist(it.name, it.id) }, year = number, thumbnail = thumbnail.orEmpty(),
                explicit = explicit, releaseType = release ?: AlbumReleaseType.ALBUM,
            )
            PlaylistKind -> PlaylistItem(
                id, title, author = artists?.firstOrNull()?.let { Artist(it.name, it.id) }, songCountText = text, thumbnail = thumbnail,
                playEndpoint = play, shuffleEndpoint = shuffle, radioEndpoint = radio, isEditable = editable, description = other,
            )
            else -> ArtistItem(
                id, title, thumbnail, channelId = other, playEndpoint = play, shuffleEndpoint = shuffle, radioEndpoint = radio,
                subscriberCountText = text, monthlyListenerCountText = albumName, monthlyAudience = count,
            )
        }
    }

    companion object {
        private const val SongKind = 's'
        private const val AlbumKind = 'a'
        private const val PlaylistKind = 'p'
        private const val ArtistKind = 'r'

        private val json = Json { ignoreUnknownKeys = true; explicitNulls = false }
        private val file get() = File(DesktopPrefs.dataDir, "home.json")

        fun of(item: YTItem): Item = when (item) {
            is SongItem -> Item(
                SongKind, item.id, item.title, item.thumbnail, item.explicit, item.artists.map { Person(it.name, it.id) },
                item.album?.name, item.album?.id, item.duration, item.playCount, play = item.endpoint,
            )
            is AlbumItem -> Item(
                AlbumKind, item.id, item.title, item.thumbnail, item.explicit, item.artists?.map { Person(it.name, it.id) },
                albumId = item.browseId, number = item.year, other = item.playlistId, release = item.releaseType,
            )
            is PlaylistItem -> Item(
                PlaylistKind, item.id, item.title, item.thumbnail, artists = item.author?.let { listOf(Person(it.name, it.id)) }, text = item.songCountText,
                other = item.description, editable = item.isEditable, play = item.playEndpoint, shuffle = item.shuffleEndpoint, radio = item.radioEndpoint,
            )
            is ArtistItem -> Item(
                ArtistKind, item.id, item.title, item.thumbnail, albumName = item.monthlyListenerCountText, count = item.monthlyAudience,
                text = item.subscriberCountText, other = item.channelId, play = item.playEndpoint, shuffle = item.shuffleEndpoint, radio = item.radioEndpoint,
            )
        }

        /** Everything that decides what Home holds. */
        fun signature(): String = listOf(
            YouTube.locale.hl,
            YouTube.locale.gl,
            YouTube.useLoginForBrowse,
            DesktopPrefs.dataSyncId.orEmpty().hashCode(),
            DesktopPrefs.hideExplicit,
            DesktopPrefs.hideVideos,
            DesktopPrefs.languages.joinToString(","),
            DesktopPrefs.artists.value.joinToString(",") { it.id },
        ).joinToString("|")

        fun read(): HomeSnapshot? = runCatching {
            file.takeIf { it.isFile }?.readText()?.let { json.decodeFromString(serializer(), it) }?.takeIf { it.signature == signature() }
        }.getOrNull()

        /** Off the UI thread. Swapped in whole, so a launch never finds half of one. */
        fun write(snapshot: HomeSnapshot) {
            runCatching {
                val next = File(file.parentFile, "home.json.tmp")
                next.writeText(json.encodeToString(serializer(), snapshot))
                Files.move(next.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING)
            }
        }
    }
}

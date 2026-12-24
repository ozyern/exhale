/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.car

/** The ids of the car's browse tree: `type`, `type/leaf` or `type/container/leaf`. */
internal object CarNodes {
    const val ROOT = "root"

    const val HOME = "home"
    const val LIBRARY = "library"
    const val DOWNLOADS = "downloads"
    const val QUEUE = "queue"

    const val SONG = "song"
    const val ARTIST = "artist"
    const val ALBUM = "album"
    const val PLAYLIST = "playlist"
    const val LISTEN_AGAIN = "listen_again"
    const val RECENT = "recent"
    const val QUICK_PICKS = "quick_picks"
    const val TOP_PICK = "top_pick"
    const val CACHED = "cached"
    const val SEARCH = "search"
    const val ONLINE_PLAYLIST = "youtube_playlist"
    const val ONLINE_ALBUM = "youtube_album"
    const val ONLINE_ARTIST = "youtube_artist"
    const val NOTICE = "notice"

    const val PLAY_ALL = "__play__"
    const val SHUFFLE_ALL = "__shuffle__"

    val TABS = listOf(HOME, LIBRARY, DOWNLOADS, QUEUE)

    private val CONTAINERS =
        setOf(ARTIST, ALBUM, PLAYLIST, ONLINE_PLAYLIST, ONLINE_ALBUM, ONLINE_ARTIST, SEARCH, QUEUE)

    fun child(parent: String, leaf: String) = "$parent/$leaf"

    fun search(query: String) = child(SEARCH, java.net.URLEncoder.encode(query, "UTF-8"))

    fun parse(id: String): CarNode {
        val type = id.substringBefore('/')
        val rest = id.substringAfter('/', "")
        if (rest.isEmpty()) return CarNode(type)
        if (type !in CONTAINERS) return CarNode(type, leaf = rest)
        val container = rest.substringBefore('/')
        return CarNode(
            type = type,
            container = if (type == SEARCH) java.net.URLDecoder.decode(container, "UTF-8") else container,
            leaf = rest.substringAfter('/', "").takeIf { it.isNotEmpty() },
        )
    }
}

internal data class CarNode(val type: String, val container: String? = null, val leaf: String? = null)

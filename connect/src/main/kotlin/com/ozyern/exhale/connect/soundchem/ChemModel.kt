/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.connect.soundchem

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.security.MessageDigest
import java.time.Instant
import java.time.ZoneOffset
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/** Raised when a file changes shape in a way an older build would misread; such a build leaves it alone. */
const val SOUND_CHEM_SCHEMA = 1

@Serializable
data class ChemArtist(val name: String, val id: String? = null)

/**
 * One play, as both apps and Google Drive hold it. [id] comes from the song and the moment alone, so
 * every device that knows of a play gives it the same id and a play told twice is still one play.
 */
@Serializable
data class ChemPlay(
    val id: String,
    val trackId: String,
    val title: String,
    val artist: String,
    val artists: List<ChemArtist> = emptyList(),
    val album: String? = null,
    val albumId: String? = null,
    val artworkUrl: String? = null,
    val durationMs: Long = 0,
    val playedMs: Long,
    val timestampUtc: Long,
    /** "android" or "windows"; empty for a play from before this was written down. */
    val source: String = "",
    val deviceId: String = "",
) {
    /** The month it is filed under: UTC's, so that two devices in two time zones file it alike. */
    val month: String get() = Instant.ofEpochMilli(timestampUtc).atZone(ZoneOffset.UTC).let { "%04d-%02d".format(it.year, it.monthValue) }

    /** The same play as known here and there. Symmetric, so both sides end up with the same record. */
    fun combinedWith(other: ChemPlay): ChemPlay = if (other == this) this else copy(
        title = fuller(title, other.title),
        artist = fuller(artist, other.artist),
        artists = listOf(artists, other.artists).maxWith(compareBy({ list -> list.count { it.id != null } }, { it.size }, { it.toString() })),
        album = fuller(album.orEmpty(), other.album.orEmpty()).ifEmpty { null },
        albumId = fuller(albumId.orEmpty(), other.albumId.orEmpty()).ifEmpty { null },
        artworkUrl = fuller(artworkUrl.orEmpty(), other.artworkUrl.orEmpty()).ifEmpty { null },
        durationMs = maxOf(durationMs, other.durationMs),
        playedMs = maxOf(playedMs, other.playedMs),
        source = fuller(source, other.source),
        deviceId = fuller(deviceId, other.deviceId),
    )

    companion object {
        fun id(trackId: String, timestampUtc: Long): String =
            MessageDigest.getInstance("SHA-256").digest("$trackId|$timestampUtc".toByteArray()).take(10).joinToString("") { "%02x".format(it) }

        private fun fuller(a: String, b: String): String = maxOf(a, b, compareBy<String> { it.length }.thenBy { it })
    }
}

@Serializable
data class ChemDevice(val id: String, val name: String, val platform: String)

/** One device's plays of one month. Only that device ever writes it. */
@Serializable
data class ChemMonthFile(
    val schemaVersion: Int = SOUND_CHEM_SCHEMA,
    val month: String,
    val updatedAt: Long,
    val devices: List<ChemDevice>,
    val plays: List<ChemPlay>,
)

/** What one device has removed, and what it has filed. Only that device ever writes it. */
@Serializable
data class ChemManifest(
    val schemaVersion: Int = SOUND_CHEM_SCHEMA,
    val updatedAt: Long,
    val devices: List<ChemDevice>,
    val months: Map<String, Int> = emptyMap(),
    /** The listening history up to this moment was cleared on purpose. */
    val clearedBefore: Long = 0,
    /** Ids of plays removed one at a time. */
    val removed: Set<String> = emptySet(),
)

/** Everything in one file, for Export and Import without an account. */
@Serializable
data class ChemExport(
    val schemaVersion: Int = SOUND_CHEM_SCHEMA,
    val exportedAt: Long,
    val devices: List<ChemDevice>,
    val plays: List<ChemPlay>,
)

object ChemCodec {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
        explicitNulls = false
    }

    fun encode(file: ChemMonthFile): ByteArray = gzip(json.encodeToString(ChemMonthFile.serializer(), file).toByteArray())
    fun encode(manifest: ChemManifest): ByteArray = json.encodeToString(ChemManifest.serializer(), manifest).toByteArray()
    fun encode(export: ChemExport): ByteArray = json.encodeToString(ChemExport.serializer(), export).toByteArray()

    /** Null for a file this build cannot read: damaged, or written by a newer one. */
    fun month(bytes: ByteArray): ChemMonthFile? = runCatching { json.decodeFromString(ChemMonthFile.serializer(), text(bytes)) }.getOrNull()
        ?.takeIf { it.schemaVersion <= SOUND_CHEM_SCHEMA }
        ?.let { file -> file.copy(plays = file.plays.mapNotNull(::checked)) }

    fun manifest(bytes: ByteArray): ChemManifest? = runCatching { json.decodeFromString(ChemManifest.serializer(), text(bytes)) }.getOrNull()
        ?.takeIf { it.schemaVersion <= SOUND_CHEM_SCHEMA }

    fun export(bytes: ByteArray): ChemExport? = runCatching { json.decodeFromString(ChemExport.serializer(), text(bytes)) }.getOrNull()
        ?.takeIf { it.schemaVersion <= SOUND_CHEM_SCHEMA }
        ?.let { file -> file.copy(plays = file.plays.mapNotNull(::checked)) }

    /** The id is worked out again rather than believed: everything else rests on it. */
    private fun checked(play: ChemPlay): ChemPlay? =
        play.takeIf { it.trackId.isNotBlank() && it.timestampUtc > 0 && it.playedMs >= 0 }?.copy(id = ChemPlay.id(play.trackId, play.timestampUtc))

    private fun gzip(bytes: ByteArray): ByteArray = ByteArrayOutputStream().also { out -> GZIPOutputStream(out).use { it.write(bytes) } }.toByteArray()

    private fun text(bytes: ByteArray): String =
        if (bytes.size > 2 && bytes[0] == 0x1f.toByte() && bytes[1] == 0x8b.toByte()) {
            GZIPInputStream(ByteArrayInputStream(bytes)).use { it.readBytes() }.decodeToString()
        } else {
            bytes.decodeToString()
        }
}

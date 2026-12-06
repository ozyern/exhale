/*
 * Exhale Project Original (2026)
 * ozyern (github.com/ozyern)
 * Licensed Under GPL-3.0 | see git history for contributors
 */

package com.ozyern.exhale.lyrics

import java.io.File
import java.security.MessageDigest

/**
 * [LyricsEngine]'s disk cache on Android and Windows: one small file per finished lookup in [dir],
 * named by a hash of the cache key. The first line holds the time, source and timing; the rest is
 * the lyrics. "No lyrics" is a header with no source. Expiry is the engine's business.
 */
class FileLyricsCache(private val dir: File, private val maxFiles: Int = 2_000) : LyricsCacheStore {
    override fun read(key: String): CachedLyrics? {
        val file = fileFor(key)
        if (!file.isFile) return null
        val text = file.readText()
        val header = text.substringBefore('\n')
        val parts = header.split('|')
        if (parts.size < 5 || parts[0] != VERSION || parts[4] != key.hashCode().toString()) return null
        val savedAt = parts[1].toLongOrNull() ?: return null
        val provider = parts[2]
        if (provider.isEmpty()) return CachedLyrics(null, savedAt)
        val sync = runCatching { LyricsSyncLevel.valueOf(parts[3]) }.getOrNull() ?: return null
        return CachedLyrics(LyricsPick(provider, text.substringAfter('\n'), sync), savedAt)
    }

    override fun write(key: String, value: CachedLyrics) {
        dir.mkdirs()
        val pick = value.pick
        val header = listOf(VERSION, value.savedAtMs.toString(), pick?.provider.orEmpty(), pick?.sync?.name.orEmpty(), key.hashCode().toString())
            .joinToString("|")
        val file = fileFor(key)
        val temp = File(dir, file.name + ".tmp")
        temp.writeText(header + "\n" + pick?.lyrics.orEmpty())
        if (!temp.renameTo(file)) {
            file.delete()
            temp.renameTo(file)
        }
        trim()
    }

    override fun clear() {
        dir.listFiles()?.forEach { it.delete() }
    }

    private fun trim() {
        val files = dir.listFiles() ?: return
        if (files.size <= maxFiles) return
        files.sortedBy { it.lastModified() }.take(files.size - maxFiles).forEach { it.delete() }
    }

    private fun fileFor(key: String): File {
        val digest = MessageDigest.getInstance("SHA-1").digest(key.toByteArray())
        return File(dir, digest.joinToString("") { "%02x".format(it) } + ".lrc")
    }

    private companion object {
        const val VERSION = "v1"
    }
}

/** Wall-clock time for [LyricsEngine] on the JVM. */
fun systemNow(): Long = System.currentTimeMillis()

/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.connect.soundchem

import java.io.File
import java.io.IOException
import java.security.MessageDigest

/** The history an app shows Sound Chem from: the phone's database, the PC's listening log. */
interface ChemHistory {
    /**
     * Brings [ledger] up to date with what was heard here since [ChemLedger.cursor].
     * Returns true when it had anything new to tell.
     */
    fun readInto(ledger: ChemLedger): Boolean

    /** Adds plays heard elsewhere. Everything in [plays] is new here. */
    fun add(plays: List<ChemPlay>)

    /** Takes out plays that were removed or cleared elsewhere. */
    fun remove(plays: List<ChemPlay>)
}

/**
 * One pass of sync: everything out there comes in, everything only known here goes out.
 *
 * Each device writes files of its own and reads everybody's, so two of them syncing at the same moment
 * cannot overwrite each other, and the whole is always the union of all files.
 */
class ChemSync(
    private val ledger: ChemLedger,
    private val history: ChemHistory,
    private val device: ChemDevice,
    private val cacheDirectory: File,
    private val now: () -> Long = System::currentTimeMillis,
) {
    data class Result(val received: Int, val sent: Int)

    /** Adds [plays] from any road but the cloud: Exhale Connect, an imported file. Returns how many were new. */
    fun receive(plays: Collection<ChemPlay>): Int = synchronized(ledger) {
        history.readInto(ledger)
        val fresh = ledger.unknown(plays)
        // The app's history first: if this is cut short, the next reading of it finds them there.
        if (fresh.isNotEmpty()) history.add(fresh)
        ledger.add(plays)
        fresh.size
    }

    /** Takes plays out for good, here and, with the next pass, on every other device. */
    fun drop(before: Long = 0, ids: Set<String> = emptySet()): Unit = synchronized(ledger) {
        history.readInto(ledger)
        val gone = ledger.drop(before, ids)
        if (gone.isNotEmpty()) history.remove(gone)
    }

    @Throws(IOException::class)
    fun run(cloud: ChemCloud): Result {
        synchronized(ledger) { history.readInto(ledger) }

        val entries = cloud.list()
        val months = HashMap<ChemCloud.Entry, ChemMonthFile>()
        val manifests = HashMap<ChemCloud.Entry, ChemManifest>()
        for (entry in entries) {
            when {
                entry.name.startsWith(MonthPrefix) -> ChemCodec.month(body(cloud, entry))?.let { months[entry] = it }
                entry.name.startsWith(ManifestPrefix) -> ChemCodec.manifest(body(cloud, entry))?.let { manifests[entry] = it }
            }
        }
        cacheDirectory.listFiles().orEmpty().filter { file -> entries.none { cacheName(it) == file.name } }.forEach { it.delete() }

        drop(manifests.values.maxOfOrNull { it.clearedBefore } ?: 0, manifests.values.flatMapTo(HashSet()) { it.removed })
        val received = receive(months.values.flatMap { it.plays })

        var sent = 0
        val mineByMonth = months.filterKeys { isMine(it, MonthPrefix) }.entries.groupBy { it.value.month }
        val others = months.filterKeys { !isMine(it, MonthPrefix) }
        val elsewhere = others.values.flatMapTo(HashSet()) { file -> file.plays.map { it.id } }
        val filed = HashMap<String, Int>()
        for (month in ledger.monthNames() + mineByMonth.keys) {
            val (entry, before) = mineByMonth[month]?.firstOrNull()?.toPair() ?: (null to null)
            val had = before?.plays.orEmpty().mapTo(HashSet()) { it.id }
            val plays = ledger.plays(month).filter { it.id in had || it.id !in elsewhere }.sortedBy { it.timestampUtc }
            if (plays.isNotEmpty()) filed[month] = plays.size
            if (plays.mapTo(HashSet()) { it.id } == had) continue
            if (plays.isEmpty()) {
                entry?.let(cloud::delete)
                continue
            }
            val bytes = ChemCodec.encode(ChemMonthFile(month = month, updatedAt = now(), devices = listOf(device), plays = plays))
            remember(cloud.write("$MonthPrefix${month}_${device.id}.json.gz", entry, bytes), bytes)
            sent += plays.count { it.id !in had }
        }
        // A phone that is gone can't take cleared plays out of its own files, so whoever finds one empty of
        // anything still wanted takes the file away.
        for ((entry, file) in others) if (file.plays.isNotEmpty() && file.plays.all(ledger::isDropped)) cloud.delete(entry)

        val (entry, before) = manifests.entries.firstOrNull { isMine(it.key, ManifestPrefix) }?.toPair() ?: (null to null)
        val manifest = ChemManifest(updatedAt = now(), devices = listOf(device), months = filed.toSortedMap(), clearedBefore = ledger.clearedBefore, removed = ledger.removed)
        if (before?.copy(updatedAt = 0) != manifest.copy(updatedAt = 0)) {
            val bytes = ChemCodec.encode(manifest)
            remember(cloud.write("$ManifestPrefix${device.id}.json", entry, bytes), bytes)
        }
        return Result(received, sent)
    }

    fun export(): ByteArray = synchronized(ledger) {
        history.readInto(ledger)
        ChemCodec.encode(ChemExport(exportedAt = now(), devices = listOf(device), plays = ledger.plays()))
    }

    /** How many plays of an exported file were new, or null for a file that isn't one. */
    fun import(bytes: ByteArray): Int? = ChemCodec.export(bytes)?.let { receive(it.plays) }

    private fun isMine(entry: ChemCloud.Entry, prefix: String) = entry.name.startsWith(prefix) && entry.name.substringBefore('.').endsWith("_${device.id}")

    /** Read once per version: after the first sync a pass costs one listing and whatever changed. */
    private fun body(cloud: ChemCloud, entry: ChemCloud.Entry): ByteArray {
        val file = File(cacheDirectory, cacheName(entry))
        if (file.isFile) return file.readBytes()
        return cloud.read(entry).also { remember(entry, it) }
    }

    private fun remember(entry: ChemCloud.Entry, bytes: ByteArray) {
        runCatching { File(cacheDirectory, cacheName(entry)).replaceWith(bytes) }
    }

    private fun cacheName(entry: ChemCloud.Entry): String =
        MessageDigest.getInstance("SHA-256").digest("${entry.id}|${entry.version}".toByteArray()).take(12).joinToString("") { "%02x".format(it) }

    private companion object {
        const val MonthPrefix = "sound_chem_"
        const val ManifestPrefix = "exhale_sound_chem_manifest_"
    }
}

/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.connect.soundchem

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.File
import java.util.UUID

/**
 * Every play this device knows of, its own and the others', filed by month in [directory].
 *
 * The apps keep showing Sound Chem from their own history; this is what decides which plays are the
 * same one. Plays are only ever added together, by [ChemPlay.id], so it makes no difference in which
 * order, how often or by which road (Google Drive, Exhale Connect, an imported file) they arrive.
 */
class ChemLedger(private val directory: File) {
    @Serializable
    private data class State(
        val deviceId: String,
        /** How far into the app's own history [plays] reaches; what it counts is the app's business. */
        val cursor: Long = 0,
        val clearedBefore: Long = 0,
        val removed: Set<String> = emptySet(),
    )

    private val json = Json { ignoreUnknownKeys = true }
    private val stateFile = File(directory, "state.json")
    private var state: State = runCatching { json.decodeFromString(State.serializer(), stateFile.readText()) }.getOrNull()
        ?: State(deviceId = UUID.randomUUID().toString().replace("-", "").take(12)).also(::write)

    /** By month, then by id. */
    private val months = HashMap<String, LinkedHashMap<String, ChemPlay>>()

    init {
        directory.listFiles { file -> MonthName.matches(file.name) }.orEmpty().forEach { file ->
            ChemCodec.month(file.readBytes())?.let { month -> months[month.month] = month.plays.associateByTo(LinkedHashMap()) { it.id } }
        }
    }

    val deviceId: String get() = state.deviceId
    val cursor: Long get() = state.cursor
    val clearedBefore: Long get() = state.clearedBefore
    val removed: Set<String> get() = state.removed
    val size: Int @Synchronized get() = months.values.sumOf { it.size }

    @Synchronized fun plays(): List<ChemPlay> = months.values.flatMap { it.values }.sortedBy { it.timestampUtc }
    @Synchronized fun plays(month: String): List<ChemPlay> = months[month]?.values?.toList().orEmpty()
    @Synchronized fun monthNames(): Set<String> = months.filterValues { it.isNotEmpty() }.keys.toSet()
    @Synchronized operator fun contains(id: String): Boolean = months.values.any { id in it }

    fun isDropped(play: ChemPlay): Boolean = play.timestampUtc <= state.clearedBefore || play.id in state.removed

    /** The ones of [plays] not known here yet, once each. */
    @Synchronized fun unknown(plays: Collection<ChemPlay>): List<ChemPlay> {
        val fresh = plays.filter { !isDropped(it) && months[it.month]?.containsKey(it.id) != true }
            .groupBy { it.id }.values.map { same -> same.reduce(ChemPlay::combinedWith) }
            .sortedBy { it.timestampUtc }
        if (fresh.isEmpty()) return fresh
        val seen = Twins(fresh.mapTo(HashSet()) { it.trackId })
        months.values.forEach { month -> month.values.forEach(seen::add) }
        return fresh.filter { play -> (play !in seen).also { if (it) seen.add(play) } }
    }

    /**
     * The phone's history keeps local time without its zone, so a play read again in another zone comes
     * out whole quarter hours away from where it was. The same song, the same to the millisecond but for
     * that, within the widest two zones can be apart, is one play.
     */
    private class Twins(private val tracks: Set<String>) {
        private val times = HashMap<Pair<String, Long>, MutableList<Long>>()
        private fun key(play: ChemPlay) = play.trackId to play.timestampUtc.mod(QuarterHour)
        fun add(play: ChemPlay) {
            if (play.trackId in tracks) times.getOrPut(key(play)) { ArrayList(1) } += play.timestampUtc
        }
        operator fun contains(play: ChemPlay) = times[key(play)]?.any { kotlin.math.abs(it - play.timestampUtc) <= WidestZones } == true
    }

    @Synchronized fun add(plays: Collection<ChemPlay>, cursor: Long = state.cursor) {
        val touched = HashSet<String>()
        for (play in plays) {
            if (isDropped(play)) continue
            val month = months.getOrPut(play.month) { LinkedHashMap() }
            val known = month[play.id]
            val now = known?.combinedWith(play) ?: play
            if (now == known) continue
            month[play.id] = now
            touched += play.month
        }
        touched.forEach(::write)
        if (cursor != state.cursor) write(state.copy(cursor = cursor))
    }

    /** Takes over what was cleared and removed elsewhere, or here. Returns the plays that went with it. */
    @Synchronized fun drop(before: Long = 0, ids: Set<String> = emptySet()): List<ChemPlay> {
        val known = months.values.flatMap { it.values }
        val named = known.filter { it.id in ids }
        val twins = Twins(named.mapTo(HashSet()) { it.trackId }).apply { named.forEach(::add) }
        val all = if (named.isEmpty()) ids else ids + known.filter { it in twins }.map { it.id }
        val next = state.copy(clearedBefore = maxOf(state.clearedBefore, before), removed = state.removed + all)
        if (next == state) return emptyList()
        write(next)
        val gone = ArrayList<ChemPlay>()
        for ((name, month) in months) {
            val dropped = month.values.filter(::isDropped)
            if (dropped.isEmpty()) continue
            dropped.forEach { month.remove(it.id) }
            gone += dropped
            write(name)
        }
        return gone
    }

    /** Starts over from the app's own history: for when that was swapped for another, as a restored backup does. */
    @Synchronized fun reset() {
        months.keys.toList().forEach { File(directory, "$it.json.gz").delete() }
        months.clear()
        write(state.copy(cursor = 0))
    }

    private fun write(month: String) {
        val plays = months[month]?.values?.toList().orEmpty()
        val file = File(directory, "$month.json.gz")
        if (plays.isEmpty()) file.delete()
        else file.replaceWith(ChemCodec.encode(ChemMonthFile(month = month, updatedAt = 0, devices = emptyList(), plays = plays)))
    }

    private fun write(next: State) {
        state = next
        stateFile.replaceWith(json.encodeToString(State.serializer(), next).toByteArray())
    }

    private companion object {
        const val QuarterHour = 15 * 60_000L
        const val WidestZones = 26 * 60 * 60_000L
        val MonthName = Regex("""\d{4}-\d{2}\.json\.gz""")
    }
}

/** Written beside and moved into place, so a crash leaves the old file or the new one, never half of one. */
internal fun File.replaceWith(bytes: ByteArray) {
    parentFile?.mkdirs()
    val temp = File(parentFile, "$name.tmp")
    temp.writeBytes(bytes)
    java.nio.file.Files.move(temp.toPath(), toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING)
}

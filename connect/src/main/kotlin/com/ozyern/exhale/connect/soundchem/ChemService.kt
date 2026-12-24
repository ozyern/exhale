/*
 * Copyright (C) 2026 ozyern and contributors
 * Licensed under the GNU GPL v3. See LICENSE and NOTICE.
 */

package com.ozyern.exhale.connect.soundchem

import java.io.IOException
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit

data class ChemStatus(
    val account: String? = null,
    val signedIn: Boolean = false,
    val syncing: Boolean = false,
    val lastSyncedAt: Long = 0,
    val problem: Problem? = null,
    val auto: Boolean = true,
) {
    enum class Problem { OFFLINE, SIGN_IN_AGAIN, FAILED }
}

/** What outlives a launch of the app. The app keeps it with its other settings. */
interface ChemSettings {
    var account: String?
    var signedIn: Boolean
    var lastSyncedAt: Long
    var auto: Boolean
}

/**
 * Decides when to sync, on one quiet thread of its own: some time after launch, a few minutes after
 * something was heard, and when asked. Everything that touches the ledger goes through here, so nothing
 * is read from disk until the first of those happens.
 */
class ChemService(
    private val settings: ChemSettings,
    private val cloud: () -> DriveAppData,
    /** Made on the service's own thread, the first time it is needed. */
    makeSync: () -> ChemSync,
    private val onStatus: (ChemStatus) -> Unit,
    /** For the app's log: why a pass didn't work. */
    private val onError: (Throwable) -> Unit = {},
    private val now: () -> Long = System::currentTimeMillis,
) {
    private val sync by lazy(LazyThreadSafetyMode.SYNCHRONIZED, makeSync)
    private val worker = Executors.newSingleThreadScheduledExecutor { task ->
        Thread(task, "exhale-sound-chem").apply { isDaemon = true; priority = Thread.MIN_PRIORITY }
    }
    private var due: ScheduledFuture<*>? = null
    private var failures = 0

    /** Heard since the last sync that worked. */
    @Volatile private var dirty = false

    @Volatile var status = ChemStatus(settings.account, settings.signedIn, lastSyncedAt = settings.lastSyncedAt, auto = settings.auto)
        private set

    /** Once, from the app's start. Does nothing at all until [delayMs] has passed. */
    fun start(delayMs: Long = 20_000) = schedule(delayMs)

    /** Something was heard here. */
    fun heard() {
        dirty = true
        if (synchronized(this) { due?.isDone != false }) schedule(SettleMs)
    }

    /** The app is going to the background. */
    fun leaving() {
        if (dirty) schedule(0)
    }

    /** As [leaving], for an app that is about to end: waits for it, [timeoutMs] at most. */
    fun finish(timeoutMs: Long) {
        if (!dirty || !settings.signedIn || !settings.auto) return
        runCatching { worker.submit(::pass).get(timeoutMs, TimeUnit.MILLISECONDS) }
    }

    fun syncNow() {
        worker.execute(::pass)
    }

    fun setAuto(on: Boolean) {
        settings.auto = on
        publish { it.copy(auto = on) }
        if (on) schedule(0)
    }

    /** After the platform's sign-in went through: brings every month back at once. */
    fun signedIn() {
        settings.signedIn = true
        publish { it.copy(signedIn = true, syncing = true, problem = null) }
        syncNow()
    }

    fun signedOut(problem: ChemStatus.Problem? = null) {
        settings.signedIn = false
        settings.account = null
        settings.lastSyncedAt = 0
        publish { ChemStatus(auto = it.auto, problem = problem) }
    }

    /** Work on the ledger by another road, in its turn. */
    fun <T> use(block: (ChemSync) -> T, then: (Result<T>) -> Unit = {}) {
        worker.execute { then(runCatching { block(sync) }.onFailure(onError)) }
    }

    @Synchronized
    private fun schedule(delayMs: Long) {
        due?.cancel(false)
        due = worker.schedule({ if (settings.auto) pass() }, delayMs, TimeUnit.MILLISECONDS)
    }

    private fun pass() {
        if (!settings.signedIn) return
        publish { it.copy(syncing = true) }
        dirty = false
        try {
            val drive = cloud()
            sync.run(drive)
            // Signed out while this was on its way: nothing of it should come back.
            if (!settings.signedIn) return
            if (settings.account == null) settings.account = runCatching { drive.account() }.getOrNull()
            settings.lastSyncedAt = now()
            failures = 0
            publish { ChemStatus(settings.account, true, lastSyncedAt = settings.lastSyncedAt, auto = it.auto) }
        } catch (e: ChemSignedOutException) {
            onError(e)
            signedOut(ChemStatus.Problem.SIGN_IN_AGAIN)
        } catch (e: Exception) {
            onError(e)
            val offline = e is java.net.UnknownHostException || e is java.net.SocketException || e is java.net.SocketTimeoutException
            dirty = true
            failures++
            publish { it.copy(syncing = false, problem = if (offline) ChemStatus.Problem.OFFLINE else ChemStatus.Problem.FAILED) }
            schedule((SettleMs shl (failures - 1).coerceAtMost(4)).coerceAtMost(60 * 60_000L))
        }
    }

    private fun publish(change: (ChemStatus) -> ChemStatus) {
        status = change(status)
        onStatus(status)
    }

    private companion object {
        const val SettleMs = 5 * 60_000L
    }
}

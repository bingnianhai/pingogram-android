package dev.kyralabs.pingogram.core.data.repository

import java.util.concurrent.atomic.AtomicLong

/**
 * Guards a file repository's session-end clear against the next session's writes
 * (audit 2026-12-29 core medium 16).
 *
 * The clear runs asynchronously (it deletes a file under the repository's mutex), so a
 * write of the new session could land first and then be wiped by the old session's clear;
 * equally, a write of the old session still in flight could resurrect its data after the
 * clear. The handler therefore empties the in-memory state synchronously in
 * [sessionEnded] — a new session's change then transforms the empty state, never the old
 * one — and the asynchronous clear only proceeds in [shouldClear] when no change of the
 * new epoch has run meanwhile. A change still in flight from the old epoch does not block
 * the clear: the clear waits for the repository's mutex behind it and wipes what it wrote.
 */
internal class SessionClearGuard {
    private val epoch = AtomicLong(0)
    private val lastChangeEpoch = AtomicLong(-1)

    /** The session ended: run [emptyState] now, and answer the epoch the clear belongs to. */
    fun sessionEnded(emptyState: () -> Unit): Long {
        val newEpoch = epoch.incrementAndGet()
        emptyState()
        return newEpoch
    }

    /** A change is starting under the repository's mutex, in the current epoch. */
    fun changeStarted() {
        lastChangeEpoch.set(epoch.get())
    }

    /** Whether the clear of [clearEpoch] may still wipe state and file. */
    fun shouldClear(clearEpoch: Long): Boolean =
        clearEpoch == epoch.get() && lastChangeEpoch.get() != clearEpoch
}

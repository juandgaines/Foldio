package com.plcoding.foldio.core.presentation.filepicker

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSLock
import platform.Foundation.NSURL

/**
 * Process-local token → [NSURL] registry bridging the iOS picker to
 * [com.plcoding.foldio.upload.data.IosSourceFileFactory].
 *
 * The security scope granted by `UIDocumentPickerViewController` is state on
 * the `NSURL` **object**, not on its path: "Security-scoped URLs have state
 * that round tripping via a string does not preserve" (Apple DTS, forum
 * 685599). `PickedFile.reference` is a `String` in commonMain (Android stores
 * a `content://` URI there), so iOS stores an opaque token and keeps the
 * scope-carrying object here.
 *
 * Entries are deliberately NOT consumed on [resolve]: the name-collision
 * dialog re-runs `performUpload` with the same `PickedFile` for Keep both /
 * Replace, and quota-recovery retries do the same, so one pick can be opened
 * several times. The map is bounded to [MAX_ENTRIES] and evicts oldest-first
 * instead, which caps memory without breaking those retry paths.
 *
 * This registry holds objects, never leases — `startAccessingSecurityScopedResource`
 * is taken and released inside `IosSourceFileFactory.create`, so a stale entry
 * costs one retained `NSURL`, not one of the system's limited scoped-URL slots.
 *
 * Not durable: a token is meaningless after a process restart. Persisting the
 * pick across process death needs a security-scoped bookmark (tracked for the
 * resume-interrupted-encryption work).
 */
@OptIn(ExperimentalForeignApi::class)
internal class ScopedUrlRegistry {

    private val lock = NSLock()
    // Insertion-ordered so eviction is oldest-first; LinkedHashMap by default.
    private val entries = LinkedHashMap<String, NSURL>()
    private var counter: Long = 0

    /** Registers [url] and returns the opaque token to put in `PickedFile.reference`. */
    fun register(url: NSURL): String {
        lock.lock()
        try {
            val token = "$TOKEN_PREFIX${counter++}"
            entries[token] = url
            while (entries.size > MAX_ENTRIES) {
                val oldest = entries.keys.first()
                entries.remove(oldest)
            }
            return token
        } finally {
            lock.unlock()
        }
    }

    /** Returns the scope-carrying [NSURL] for [token], or null if unknown/evicted. */
    fun resolve(token: String): NSURL? {
        lock.lock()
        try {
            return entries[token]
        } finally {
            lock.unlock()
        }
    }

    /** Test seam / logout hygiene: drops every registered URL. */
    fun clear() {
        lock.lock()
        try {
            entries.clear()
        } finally {
            lock.unlock()
        }
    }

    internal fun size(): Int {
        lock.lock()
        try {
            return entries.size
        } finally {
            lock.unlock()
        }
    }

    companion object {
        private const val TOKEN_PREFIX = "foldio-picked-url:"

        /**
         * Two full [MAX_BATCH_FILES] batches. Generous enough that a pending
         * collision dialog can never lose its URL to eviction in practice,
         * small enough to bound an abandoned-pick leak.
         */
        internal const val MAX_ENTRIES = MAX_BATCH_FILES * 2

        /** Shared instance used by the picker composables and the Koin binding. */
        val shared = ScopedUrlRegistry()
    }
}

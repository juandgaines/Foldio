package com.plcoding.foldio.auth.data.token

import androidx.datastore.core.DataStore

/**
 * Marker wrapper around `DataStore<SessionData>`.
 *
 * Koin resolves dependencies by the erased Java class. Once both
 * `DataStore<Preferences>` (onboarding, KDF params cache, sync prefs,
 * notifications rationale) and `DataStore<SessionData>` (session blob) are
 * registered as singles, both keys collapse to `androidx.datastore.core.DataStore`
 * and consumers of one accidentally resolve the other — yielding a
 * `ClassCastException` the first time the wrong-typed value is emitted.
 *
 * Wrapping the session DataStore gives it a distinct JVM class so Koin can
 * route to it unambiguously. Implementations delegate via the [delegate]
 * property — call sites use `sessionDataStore.delegate.data` /
 * `sessionDataStore.delegate.updateData` exactly as they would with a raw
 * `DataStore<SessionData>`.
 */
class SessionDataStore(
    val delegate: DataStore<SessionData>,
)

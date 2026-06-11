package com.plcoding.foldio.core.domain.time

/** Wall-clock source; injected for testability. */
fun interface TimeProvider {
    /** Current time in epoch milliseconds. */
    fun nowMillis(): Long
}

package com.plcoding.foldio.core.logging

/**
 * Thin abstraction over the underlying logging library so feature code does not
 * depend on `co.touchlab.kermit.Logger` directly. Swapping libraries (or routing
 * to a remote sink) only requires a new [FoldioLogger] implementation.
 *
 * Each call carries a `tag` so the implementation can route per-component channels
 * (e.g. Kermit's `Logger.withTag`) without callers holding a tagged instance.
 */
interface FoldioLogger {
    fun debug(tag: String, message: String, throwable: Throwable? = null)
    fun info(tag: String, message: String, throwable: Throwable? = null)
    fun warn(tag: String, message: String, throwable: Throwable? = null)
    fun error(tag: String, message: String, throwable: Throwable? = null)
}

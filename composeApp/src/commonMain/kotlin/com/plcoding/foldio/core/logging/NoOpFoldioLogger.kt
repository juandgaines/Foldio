package com.plcoding.foldio.core.logging

/**
 * A [FoldioLogger] that discards every call. Serves as a safe default for
 * constructor `logger` parameters so tests can instantiate a class without
 * wiring a logger, while production DI always supplies the real
 * [KermitFoldioLogger] (Koin's `*Of` builders resolve the bound instance and
 * ignore the default; explicit-lambda bindings pass `get()`).
 */
object NoOpFoldioLogger : FoldioLogger {
    override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
    override fun info(tag: String, message: String, throwable: Throwable?) = Unit
    override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
    override fun error(tag: String, message: String, throwable: Throwable?) = Unit
}

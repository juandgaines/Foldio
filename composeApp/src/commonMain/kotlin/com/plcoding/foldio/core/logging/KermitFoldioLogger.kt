package com.plcoding.foldio.core.logging

import co.touchlab.kermit.Logger as KermitLogger

/**
 * Kermit-backed [FoldioLogger]. Holds no state; each call resolves a tagged
 * Kermit logger inline (cheap — Kermit caches tagged instances internally).
 */
internal class KermitFoldioLogger : FoldioLogger {
    override fun debug(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) KermitLogger.withTag(tag).d(throwable) { message }
        else KermitLogger.withTag(tag).d { message }
    }

    override fun info(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) KermitLogger.withTag(tag).i(throwable) { message }
        else KermitLogger.withTag(tag).i { message }
    }

    override fun warn(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) KermitLogger.withTag(tag).w(throwable) { message }
        else KermitLogger.withTag(tag).w { message }
    }

    override fun error(tag: String, message: String, throwable: Throwable?) {
        if (throwable != null) KermitLogger.withTag(tag).e(throwable) { message }
        else KermitLogger.withTag(tag).e { message }
    }
}

package com.plcoding.foldio.sync.data.fakes

import com.plcoding.foldio.core.logging.FoldioLogger

/**
 * Silent FoldioLogger for tests that don't care about log emissions. Used by
 * KtorSyncRepository tests where the production code calls `logger.warn`
 * etc. but the test assertions don't inspect those calls.
 */
internal object NoOpLogger : FoldioLogger {
    override fun debug(tag: String, message: String, throwable: Throwable?) = Unit
    override fun info(tag: String, message: String, throwable: Throwable?) = Unit
    override fun warn(tag: String, message: String, throwable: Throwable?) = Unit
    override fun error(tag: String, message: String, throwable: Throwable?) = Unit
}

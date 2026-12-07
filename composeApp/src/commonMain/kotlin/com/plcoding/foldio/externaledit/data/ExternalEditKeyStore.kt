package com.plcoding.foldio.externaledit.data

import com.plcoding.foldio.core.database.ExternalEditKeyDao
import com.plcoding.foldio.core.database.ExternalEditKeyEntity
import com.plcoding.foldio.core.domain.crypto.BackgroundDekPreparer
import com.plcoding.foldio.core.domain.crypto.LocalDekSealer
import com.plcoding.foldio.core.logging.FoldioLogger
import kotlinx.coroutines.CancellationException
import kotlin.time.Clock

/** An opened save-back key. The holder owns [dek] and must zero it. */
internal class EditSaveBackKey(val dek: ByteArray, val wrappedDek: String)

/**
 * Per-document save-back key (ADR-038 §4). The edit-open path prepares one DEK per edit
 * session while the vault is unlocked; the save-back Worker opens it with no master key.
 * Every save in the session reuses it (each is a new version under a fresh random nonce).
 */
internal class ExternalEditKeyStore(
    private val dao: ExternalEditKeyDao,
    private val preparer: BackgroundDekPreparer,
    private val sealer: LocalDekSealer,
    private val logger: FoldioLogger,
    private val clock: Clock = Clock.System,
) {

    /**
     * Foreground only. Keeps [docId]'s key if it still opens, otherwise prepares a fresh one
     * (replacing a dead row). Returns false when none could be prepared (vault locked, sealing
     * or DB failure); the open still proceeds and the save-back Worker keeps the temp until a
     * later open succeeds.
     */
    suspend fun ensureKey(docId: String): Boolean = try {
        if (existingKeyOpens(docId)) {
            true
        } else {
            val prepared = preparer.prepareNew()
            if (prepared == null) {
                logger.warn(TAG, "no save-back key for $docId: vault locked")
                false
            } else {
                dao.upsert(
                    ExternalEditKeyEntity(
                        docId = docId,
                        wrappedDek = prepared.wrappedDek,
                        localDek = prepared.localDek,
                        createdAt = clock.now().toEpochMilliseconds(),
                    ),
                )
                true
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(TAG, "preparing save-back key failed for $docId", e)
        false
    }

    private suspend fun existingKeyOpens(docId: String): Boolean {
        val row = dao.get(docId) ?: return false
        val probe = sealer.open(row.localDek) ?: return false
        probe.fill(0)
        return true
    }

    /**
     * Opens [docId]'s key, or returns null when there is no row or its `localDek` can't be
     * opened. The row is kept either way: a null may be a transient Keystore failure, and
     * [ensureKey] replaces a row that is really dead on the next edit-open.
     */
    suspend fun open(docId: String): EditSaveBackKey? = try {
        val row = dao.get(docId)
        if (row == null) {
            null
        } else {
            val dek = sealer.open(row.localDek)
            if (dek == null) {
                logger.warn(TAG, "save-back key for $docId can't be opened")
                null
            } else {
                EditSaveBackKey(dek = dek, wrappedDek = row.wrappedDek)
            }
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        logger.warn(TAG, "opening save-back key failed for $docId", e)
        null
    }

    /** Best-effort; drops every key when all edit temps are cleared. */
    suspend fun clearAll() {
        try {
            dao.clearAll()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "clearing save-back keys failed", e)
        }
    }

    /** Best-effort; called wherever the edit temp is wiped. */
    suspend fun delete(docId: String) {
        try {
            dao.delete(docId)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logger.warn(TAG, "deleting save-back key failed for $docId", e)
        }
    }

    private companion object {
        const val TAG = "ExternalEditKey"
    }
}

package com.plcoding.foldio.core.database

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * One external-edit session's save-back key (ADR-038 §4), prepared at edit-open while the
 * vault is unlocked so the save-back Worker never needs the master key.
 *
 * `wrappedDek` is the DEK under the master key (sent on `/uploads/initiate`); `localDek` is
 * the same DEK sealed under the device key (opaque, platform-sized). Deleted whenever the
 * edit temp is wiped.
 */
@Entity(tableName = "external_edit_keys")
data class ExternalEditKeyEntity(
    @PrimaryKey val docId: String,
    val wrappedDek: String,
    val localDek: String,
    val createdAt: Long,
)

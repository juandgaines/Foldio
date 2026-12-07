package com.plcoding.foldio.core.database

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

/**
 * One row per in-flight iOS "Download to Files → Downloads" export (#298).
 *
 * Durable because the transfer runs in a background NSURLSession the OS owns out
 * of process: it can finish while the app is suspended/terminated and relaunch us
 * with none of the enqueue-time state, so the row is the only way the delegate (or
 * a foreground resume scan) maps a finished task back to file/version/DEK/next-step.
 * `urlSessionTaskId` is the join key (`-1` until the task starts; cache-hit jobs
 * stay `-1`). iOS-only, but in commonMain because Room codegen needs every @Entity
 * referenced by FoldioDatabase to be common.
 *
 * `wrappedDek` is the AES-GCM-wrapped per-version DEK (ADR-023) — sensitive,
 * protected only by the SQLCipher-at-rest DB. `cipherPath` is the staged
 * ciphertext under a non-file-shared app dir (ApplicationSupport), never Downloads.
 *
 * `localDek` (ADR-038) is the same DEK sealed under this device's key, so the background
 * decrypt never needs the master key. Blanked when the job ends; `''` on a row queued
 * before v19, which the engine fails cleanly.
 */
@Entity(
    tableName = "export_jobs",
    indices = [Index(value = ["urlSessionTaskId"])],
)
data class ExportJobEntity(
    @PrimaryKey val jobId: String,
    val fileId: String,
    val versionId: String,
    val displayName: String,
    val mimeType: String,
    val wrappedDek: String,
    @ColumnInfo(defaultValue = "''") val localDek: String,
    val urlSessionTaskId: Long,
    val cipherPath: String?,
    val state: String,
    val createdAt: Long,
    val errorReason: String?,
)

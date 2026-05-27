package com.plcoding.foldio.settings.domain

import kotlin.time.Instant

/**
 * The authenticated user's account profile (Settings → Account header).
 *
 * Maps from `GET /account` (`docs/backend-api/02-account.md`). Only the fields
 * the Settings screen renders are modelled; password is never represented
 * client-side (zero-knowledge auth — the server stores `SHA-256(authKey)` only).
 */
data class Account(
    val email: String,
    val createdAt: Instant,
)

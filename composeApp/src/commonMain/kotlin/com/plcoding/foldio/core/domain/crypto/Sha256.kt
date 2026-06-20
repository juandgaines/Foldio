package com.plcoding.foldio.core.domain.crypto

/**
 * One-shot SHA-256 returning the **raw 32 digest bytes** — unlike [sha256Hex],
 * which returns a 64-char hex string. The authKey wire value needs raw bytes:
 * base64 of the hex would be the wrong payload and the server would reject it.
 */
expect fun sha256(bytes: ByteArray): ByteArray

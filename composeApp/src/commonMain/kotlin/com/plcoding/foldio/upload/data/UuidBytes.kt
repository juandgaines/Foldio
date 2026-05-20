package com.plcoding.foldio.upload.data

/**
 * Parses a canonical UUID string (8-4-4-4-12 hex with hyphens) into its
 * 16-byte big-endian representation used by ZK-guide §10 nonce/AAD inputs.
 *
 * @throws IllegalArgumentException if [uuid] is not a valid canonical UUID.
 */
internal fun uuidBytes(uuid: String): ByteArray {
    val stripped = uuid.lowercase().replace("-", "")
    require(stripped.length == 32) {
        "UUID must be 32 hex chars after stripping hyphens, was ${stripped.length}: $uuid"
    }
    val out = ByteArray(16)
    for (i in 0 until 16) {
        val hi = hexVal(stripped[i * 2])
        val lo = hexVal(stripped[i * 2 + 1])
        out[i] = ((hi shl 4) or lo).toByte()
    }
    return out
}

/**
 * Encodes a 16-byte big-endian byte array to canonical UUID hex
 * (8-4-4-4-12 with hyphens, lowercase).
 */
internal fun bytesToUuid(bytes: ByteArray): String {
    require(bytes.size == 16) { "UUID must be 16 bytes, was ${bytes.size}" }
    val sb = StringBuilder(36)
    for (i in 0 until 16) {
        val v = bytes[i].toInt() and 0xFF
        sb.append(HEX[v ushr 4])
        sb.append(HEX[v and 0x0F])
        if (i == 3 || i == 5 || i == 7 || i == 9) sb.append('-')
    }
    return sb.toString()
}

private fun hexVal(c: Char): Int = when (c) {
    in '0'..'9' -> c - '0'
    in 'a'..'f' -> c - 'a' + 10
    in 'A'..'F' -> c - 'A' + 10
    else -> throw IllegalArgumentException("invalid hex char: $c")
}

private val HEX = "0123456789abcdef".toCharArray()

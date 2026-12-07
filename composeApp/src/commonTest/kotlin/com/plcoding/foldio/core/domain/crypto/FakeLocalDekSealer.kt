package com.plcoding.foldio.core.domain.crypto

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi

/** Seals under a fixed in-memory AES key; [clear] drops it, so later opens return null. */
@OptIn(ExperimentalEncodingApi::class)
internal class FakeLocalDekSealer(private val cipher: ChunkCipher = defaultChunkCipher()) : LocalDekSealer {
    private var deviceKey: ByteArray? = null

    override suspend fun seal(dek: ByteArray): String {
        val key = deviceKey ?: secureRandomBytes(32).also { deviceKey = it }
        val nonce = secureRandomBytes(ChunkCipher.NONCE_BYTES)
        return Base64.encode(cipher.seal(key, nonce, ByteArray(0), dek).toWireBytes())
    }

    override suspend fun open(localDek: String): ByteArray? {
        val key = deviceKey ?: return null
        val wire = Base64.decode(localDek)
        val nonceEnd = ChunkCipher.NONCE_BYTES
        val tagStart = wire.size - ChunkCipher.TAG_BYTES
        return try {
            cipher.open(
                key = key,
                nonce = wire.copyOfRange(0, nonceEnd),
                aad = ByteArray(0),
                ciphertext = wire.copyOfRange(nonceEnd, tagStart),
                tag = wire.copyOfRange(tagStart, wire.size),
            )
        } catch (e: AeadIntegrityException) {
            null
        }
    }

    override suspend fun clear() {
        deviceKey = null
    }
}

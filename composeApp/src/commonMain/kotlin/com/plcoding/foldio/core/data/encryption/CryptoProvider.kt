package com.plcoding.foldio.core.data.encryption

expect class CryptoProvider {
    fun encrypt(data: ByteArray): ByteArray
    fun decrypt(data: ByteArray): ByteArray
    fun generateKey(): ByteArray
}

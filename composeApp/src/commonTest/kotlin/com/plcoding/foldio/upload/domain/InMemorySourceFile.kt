package com.plcoding.foldio.upload.domain

/**
 * commonTest in-memory test double for [SourceFile]. Used by repository
 * tests so they don't require a platform implementation. Not registered
 * in DI — the production [SourceFile] is constructed by the platform
 * picker in R5.2.
 */
class InMemorySourceFile(
    private val bytes: ByteArray,
    override val displayName: String = "test.bin",
    override val mimeType: String = "application/octet-stream",
) : SourceFile {

    override val length: Long = bytes.size.toLong()

    override suspend fun readChunk(offset: Long, length: Int): ByteArray {
        val off = offset.toInt()
        require(off >= 0 && off.toLong() <= bytes.size) {
            "offset $offset out of range [0, ${bytes.size}]"
        }
        val end = minOf(off + length, bytes.size)
        return bytes.copyOfRange(off, end)
    }

    override fun close() {
        // No-op for in-memory data.
    }
}

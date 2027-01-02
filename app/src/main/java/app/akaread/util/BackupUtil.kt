package app.akaread.util

import app.akaread.data.backup.BackupCrypto
import okio.BufferedSource
import okio.buffer
import okio.gzip
import java.io.IOException

object BackupUtil {
    private const val MAGIC_GZIP_SIGNATURE = 0x1f8b
    private const val MAGIC_JSON_SIGNATURE1 = 0x7b7d // `{}`
    private const val MAGIC_JSON_SIGNATURE2 = 0x7b22 // `{"`
    private const val MAGIC_JSON_SIGNATURE3 = 0x7b0a // `{\n`

    internal fun openBackupSource(
        source: BufferedSource,
        passphrase: CharArray? = null,
        jsonErrorMessage: () -> String,
    ): BufferedSource {
        val plainSource =
            try {
                BackupCrypto.decryptingSource(source, passphrase)
            } catch (e: Throwable) {
                source.close()
                throw e
            }
        try {
            val peeked = plainSource.peek()
            peeked.require(2)
            val id1id2 = peeked.readShort().toInt()
            return when (id1id2) {
                MAGIC_GZIP_SIGNATURE -> plainSource.gzip().buffer()
                MAGIC_JSON_SIGNATURE1, MAGIC_JSON_SIGNATURE2, MAGIC_JSON_SIGNATURE3 -> {
                    throw IOException(jsonErrorMessage())
                }
                else -> plainSource
            }
        } catch (e: Throwable) {
            plainSource.close()
            throw e
        }
    }

    internal fun readBackupBytes(
        source: BufferedSource,
        passphrase: CharArray? = null,
        jsonErrorMessage: () -> String,
    ): ByteArray = openBackupSource(source, passphrase, jsonErrorMessage).use { it.readByteArray() }
}

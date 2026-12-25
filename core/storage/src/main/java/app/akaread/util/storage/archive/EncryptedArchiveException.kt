package app.akaread.util.storage.archive

import java.io.IOException

enum class EncryptedArchiveErrorReason {
    PASSPHRASE_REQUIRED,
    WRONG_PASSPHRASE,
    FORMAT_UNSUPPORTED,
}

class EncryptedArchiveException(
    val reason: EncryptedArchiveErrorReason,
    val archiveFormat: String? = null,
    message: String = defaultMessage(reason, archiveFormat),
    cause: Throwable? = null,
) : IOException(message, cause) {
    companion object {
        private fun defaultMessage(
            reason: EncryptedArchiveErrorReason,
            archiveFormat: String?,
        ): String =
            when (reason) {
                EncryptedArchiveErrorReason.PASSPHRASE_REQUIRED ->
                    "Archive is encrypted and requires a password"
                EncryptedArchiveErrorReason.WRONG_PASSPHRASE ->
                    "Incorrect archive password"
                EncryptedArchiveErrorReason.FORMAT_UNSUPPORTED -> {
                    val fmt = archiveFormat?.uppercase()?.takeIf { it.isNotBlank() } ?: "RAR/7z"
                    "Encrypted $fmt archives are not supported by libarchive; decrypt or repack as encrypted CBZ"
                }
            }
    }
}

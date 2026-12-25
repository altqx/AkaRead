package app.akaread.util.storage.archive

import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveException
import java.io.IOException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.util.Locale
import me.zhanghai.android.libarchive.ArchiveEntry as LibArchiveEntry

internal class ArchiveInputStream(
    buffer: Long,
    size: Long,
    passphrases: List<CharArray> = emptyList(),
    private val archiveFormatHint: String? = null,
    private val onClose: () -> Unit = {},
) : InputStream() {
    private val lock = Any()
    private var isClosed = false
    private val archive = Archive.readNew()
    private val hasPassphrases = passphrases.any { it.isNotEmpty() }
    private var currentEntryEncrypted = false

    init {
        try {
            Archive.setCharset(archive, Charsets.UTF_8.name().toByteArray())
            Archive.readSupportFilterAll(archive)
            Archive.readSupportFormatAll(archive)
            // Register passphrases before readOpenMemoryUnsafe so libarchive can decrypt metadata and data.
            for (passphrase in passphrases) {
                if (passphrase.isEmpty()) continue
                val utf8 = encodeUtf8AndClear(passphrase)
                try {
                    Archive.readAddPassphrase(archive, utf8)
                } finally {
                    utf8.fill(0)
                }
            }
            Archive.readOpenMemoryUnsafe(archive, buffer, size)
        } catch (e: ArchiveException) {
            val translated = translateArchiveException(e, archive, hasPassphrases, currentEntryEncrypted, archiveFormatHint)
            close()
            throw translated
        } catch (e: Throwable) {
            close()
            throw e
        }
    }

    private val oneByteBuffer = ByteBuffer.allocateDirect(1)

    override fun read(): Int =
        synchronized(lock) {
            if (isClosed) throw IOException("ArchiveInputStream closed")
            oneByteBuffer.clear()
            try {
                Archive.readData(archive, oneByteBuffer)
            } catch (e: ArchiveException) {
                throw translateArchiveException(e, archive, hasPassphrases, currentEntryEncrypted, archiveFormatHint)
            }
            oneByteBuffer.flip()
            if (oneByteBuffer.hasRemaining()) oneByteBuffer.get().toUByte().toInt() else -1
        }

    override fun read(
        b: ByteArray,
        off: Int,
        len: Int,
    ): Int =
        synchronized(lock) {
            if (isClosed) throw IOException("ArchiveInputStream closed")
            if (len == 0) return 0
            val buffer = ByteBuffer.wrap(b, off, len)
            try {
                Archive.readData(archive, buffer)
            } catch (e: ArchiveException) {
                throw translateArchiveException(e, archive, hasPassphrases, currentEntryEncrypted, archiveFormatHint)
            }
            val read = buffer.position() - off
            if (read > 0) read else -1
        }

    override fun close() {
        val shouldNotify =
            synchronized(lock) {
                if (isClosed) return
                isClosed = true
                if (archive != 0L) {
                    Archive.readFree(archive)
                }
                true
            }
        if (shouldNotify) {
            onClose()
        }
    }

    fun getNextEntry(): ArchiveEntry? {
        synchronized(lock) {
            if (isClosed) throw IOException("ArchiveInputStream closed")
            while (true) {
                val entry =
                    try {
                        Archive.readNextHeader(archive)
                    } catch (e: ArchiveException) {
                        throw translateArchiveException(e, archive, hasPassphrases, currentEntryEncrypted, archiveFormatHint)
                    }
                if (entry == 0L) return null
                currentEntryEncrypted =
                    runCatching {
                        LibArchiveEntry.isEncrypted(entry) ||
                            LibArchiveEntry.isDataEncrypted(entry) ||
                            LibArchiveEntry.isMetadataEncrypted(entry)
                    }.getOrDefault(false)
                val name = LibArchiveEntry.pathnameUtf8(entry) ?: LibArchiveEntry.pathname(entry)?.decodeToString() ?: continue
                val isFile = LibArchiveEntry.filetype(entry) == LibArchiveEntry.AE_IFREG
                return ArchiveEntry(name, isFile)
            }
        }
    }

    companion object {
        internal fun encodeUtf8AndClear(chars: CharArray): ByteArray {
            val encoded = Charsets.UTF_8.encode(CharBuffer.wrap(chars))
            val bytes = ByteArray(encoded.remaining())
            encoded.get(bytes)
            if (encoded.hasArray()) {
                encoded.array().fill(0)
            }
            return bytes
        }

        internal fun classifyEncryptionError(
            errorMessage: String?,
            hasPassphrases: Boolean,
            entryEncrypted: Boolean,
            encryptedEntriesCode: Int,
            archiveFormatHint: String?,
        ): EncryptedArchiveErrorReason? {
            val msg = errorMessage.orEmpty().lowercase(Locale.ROOT)
            val unsupportedHint =
                msg.contains("not currently supported") ||
                    msg.contains("encryption is not supported") ||
                    msg.contains("encryption not supported") ||
                    msg.contains("decryption is unsupported") ||
                    msg.contains("unsupported encryption") ||
                    (msg.contains("encrypted") && msg.contains("not supported"))
            if (unsupportedHint || (encryptedEntriesCode == Archive.READ_FORMAT_ENCRYPTION_UNSUPPORTED && entryEncrypted)) {
                return EncryptedArchiveErrorReason.FORMAT_UNSUPPORTED
            }
            if (msg.contains("incorrect passphrase") || msg.contains("wrong passphrase")) {
                return EncryptedArchiveErrorReason.WRONG_PASSPHRASE
            }
            if (msg.contains("passphrase required") || msg.contains("needs passphrase") || msg.contains("need passphrase")) {
                return if (hasPassphrases) {
                    EncryptedArchiveErrorReason.WRONG_PASSPHRASE
                } else {
                    EncryptedArchiveErrorReason.PASSPHRASE_REQUIRED
                }
            }
            val isKnownEncrypted = entryEncrypted || encryptedEntriesCode > 0
            if (isKnownEncrypted) {
                val lowerFmt = archiveFormatHint?.lowercase(Locale.ROOT)
                if (lowerFmt in UNSUPPORTED_ENCRYPTED_FORMATS) {
                    return EncryptedArchiveErrorReason.FORMAT_UNSUPPORTED
                }
                return if (hasPassphrases) {
                    EncryptedArchiveErrorReason.WRONG_PASSPHRASE
                } else {
                    EncryptedArchiveErrorReason.PASSPHRASE_REQUIRED
                }
            }
            return null
        }

        private fun translateArchiveException(
            cause: ArchiveException,
            archiveHandle: Long,
            hasPassphrases: Boolean,
            entryEncrypted: Boolean,
            archiveFormatHint: String?,
        ): IOException {
            val nativeMsg =
                runCatching { Archive.errorString(archiveHandle)?.decodeToString() }.getOrNull()
                    ?: cause.message
            val encryptedEntriesCode =
                runCatching { Archive.readHasEncryptedEntries(archiveHandle) }.getOrDefault(0)
            val reason =
                classifyEncryptionError(
                    errorMessage = nativeMsg,
                    hasPassphrases = hasPassphrases,
                    entryEncrypted = entryEncrypted,
                    encryptedEntriesCode = encryptedEntriesCode,
                    archiveFormatHint = archiveFormatHint,
                )
            return if (reason != null) {
                EncryptedArchiveException(reason = reason, archiveFormat = archiveFormatHint, cause = cause)
            } else {
                cause
            }
        }

        private val UNSUPPORTED_ENCRYPTED_FORMATS = setOf("rar", "cbr", "7z", "cb7")
    }
}

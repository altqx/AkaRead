package app.akaread.util.storage.archive

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

class ArchivePasswordVaultTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class SoftwareAesGcmCipher(
        keyBytes: ByteArray = ByteArray(32) { (it * 7 + 3).toByte() },
    ) : ArchiveVaultCipher {
        private val key = SecretKeySpec(keyBytes, "AES")
        private val random = SecureRandom()

        override fun encrypt(
            plaintext: ByteArray,
            aad: ByteArray,
        ): ByteArray {
            val iv = ByteArray(12).also(random::nextBytes)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            val ct = cipher.doFinal(plaintext)
            return ByteArray(1 + iv.size + ct.size).apply {
                this[0] = iv.size.toByte()
                iv.copyInto(this, 1)
                ct.copyInto(this, 1 + iv.size)
            }
        }

        override fun decrypt(
            payload: ByteArray,
            aad: ByteArray,
        ): ByteArray {
            val ivLen = payload[0].toInt() and 0xFF
            val iv = payload.copyOfRange(1, 1 + ivLen)
            val ct = payload.copyOfRange(1 + ivLen, payload.size)
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
            cipher.updateAAD(aad)
            return cipher.doFinal(ct)
        }
    }

    @Test
    fun encryptsPersistsAndOrdersCandidatesByArchiveSeriesThenMruGlobal() {
        var clock = 1000L
        val file = File(tempFolder.root, ArchivePasswordVault.VAULT_FILE_NAME)
        val cipher = SoftwareAesGcmCipher()
        val vault = ArchivePasswordVault(file, cipher, nowMs = { clock++ })

        val idOld = vault.saveGlobalPassword("global-old".toCharArray(), label = "Old Pack")
        val idNew = vault.saveGlobalPassword("global-new".toCharArray(), label = "New Pack")
        vault.saveForSeries("local/series-a", "series-secret".toCharArray())
        vault.saveForArchive("/storage/local/series-a/vol1.cbz", "archive-secret".toCharArray())

        val rawBytes = file.readBytes()
        val rawText = rawBytes.decodeToString()
        assertFalse(rawText.contains("archive-secret"))
        assertFalse(rawText.contains("series-secret"))
        assertFalse(rawText.contains("global-new"))

        val reloaded = ArchivePasswordVault(file, cipher, nowMs = { clock++ })
        val candidates =
            reloaded.candidatesFor(
                archiveId = "/storage/local/series-a/vol1.cbz",
                seriesId = "local/series-a",
            ).map(::String)
        assertEquals(listOf("archive-secret", "series-secret", "global-new", "global-old"), candidates)

        reloaded.markUsed("global-old".toCharArray())
        val afterMru =
            reloaded.candidatesFor(
                archiveId = "/storage/local/other.cbz",
                seriesId = null,
            ).map(::String)
        assertEquals(listOf("global-old", "global-new"), afterMru)

        assertTrue(reloaded.removeGlobalPassword(idOld))
        assertEquals(listOf(idNew), reloaded.listSavedPasswords().map { it.id })
        assertEquals(2, reloaded.archiveBindingCount())

        reloaded.clearAll()
        assertFalse(file.exists())
        assertTrue(reloaded.candidatesFor("/storage/local/series-a/vol1.cbz", "local/series-a").isEmpty())
    }

    @Test
    fun tamperedVaultBlobFailsClosedToEmptyState() {
        val file = File(tempFolder.root, ArchivePasswordVault.VAULT_FILE_NAME)
        val cipher = SoftwareAesGcmCipher()
        val vault = ArchivePasswordVault(file, cipher)
        vault.saveGlobalPassword("secret-pass".toCharArray(), label = "Main")

        val bytes = file.readBytes()
        bytes[bytes.lastIndex] = (bytes[bytes.lastIndex].toInt() xor 0xFF).toByte()
        file.writeBytes(bytes)

        val reloaded = ArchivePasswordVault(file, cipher)
        assertTrue(reloaded.candidatesFor("any").isEmpty())
        assertTrue(reloaded.listSavedPasswords().isEmpty())
    }

    @Test
    fun classifiesLibarchiveEncryptionErrorsForZipVsUnsupportedRarAnd7z() {
        assertEquals(
            EncryptedArchiveErrorReason.FORMAT_UNSUPPORTED,
            ArchiveInputStream.classifyEncryptionError(
                errorMessage = "Reading encrypted data is not currently supported",
                hasPassphrases = false,
                entryEncrypted = true,
                encryptedEntriesCode = 1,
                archiveFormatHint = "cbr",
            ),
        )
        assertEquals(
            EncryptedArchiveErrorReason.FORMAT_UNSUPPORTED,
            ArchiveInputStream.classifyEncryptionError(
                errorMessage = "The 7zip entry is encrypted, but currently not supported",
                hasPassphrases = true,
                entryEncrypted = true,
                encryptedEntriesCode = 1,
                archiveFormatHint = "cb7",
            ),
        )
        assertEquals(
            EncryptedArchiveErrorReason.PASSPHRASE_REQUIRED,
            ArchiveInputStream.classifyEncryptionError(
                errorMessage = "Passphrase required for this entry",
                hasPassphrases = false,
                entryEncrypted = true,
                encryptedEntriesCode = 1,
                archiveFormatHint = "cbz",
            ),
        )
        assertEquals(
            EncryptedArchiveErrorReason.WRONG_PASSPHRASE,
            ArchiveInputStream.classifyEncryptionError(
                errorMessage = "Incorrect passphrase",
                hasPassphrases = true,
                entryEncrypted = true,
                encryptedEntriesCode = 1,
                archiveFormatHint = "cbz",
            ),
        )
        assertEquals(
            EncryptedArchiveErrorReason.WRONG_PASSPHRASE,
            ArchiveInputStream.classifyEncryptionError(
                errorMessage = "ZIP bad CRC",
                hasPassphrases = true,
                entryEncrypted = true,
                encryptedEntriesCode = 1,
                archiveFormatHint = "cbz",
            ),
        )
    }

    @Test
    fun rejectsWrongKeyWithoutLeakingPlaintext() {
        val file = File(tempFolder.root, ArchivePasswordVault.VAULT_FILE_NAME)
        val writerCipher = SoftwareAesGcmCipher(ByteArray(32) { 1 })
        val otherCipher = SoftwareAesGcmCipher(ByteArray(32) { 2 })
        ArchivePasswordVault(file, writerCipher).saveGlobalPassword("top-secret".toCharArray())

        val reloaded = ArchivePasswordVault(file, otherCipher)
        assertTrue(reloaded.candidatesFor("archive").isEmpty())
    }
}

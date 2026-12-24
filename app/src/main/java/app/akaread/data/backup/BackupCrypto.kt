package app.akaread.data.backup

import okio.Buffer
import okio.BufferedSink
import okio.BufferedSource
import okio.ForwardingSink
import okio.buffer
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

class BackupPassphraseRequiredException(
    message: String = "Passphrase required to decrypt backup",
) : IOException(message)

class BackupDecryptionException(
    message: String,
    cause: Throwable? = null,
) : IOException(message, cause)

object BackupCrypto {
    val MAGIC_HEADER: ByteArray = byteArrayOf('A'.code.toByte(), 'K'.code.toByte(), 'A'.code.toByte(), 'E'.code.toByte(), 0x01)
    const val SALT_BYTES = 16
    const val IV_BYTES = 12
    const val GCM_TAG_BITS = 128
    const val PBKDF2_ITERATIONS = 120_000
    private const val KEY_BITS = 256
    private const val KDF_ALGORITHM = "PBKDF2WithHmacSHA256"
    private const val CIPHER_TRANSFORMATION = "AES/GCM/NoPadding"
    private val HEADER_PREFIX_BYTES = MAGIC_HEADER.size + SALT_BYTES + IV_BYTES

    fun isEncrypted(bytes: ByteArray): Boolean {
        if (bytes.size < MAGIC_HEADER.size) return false
        for (i in MAGIC_HEADER.indices) {
            if (bytes[i] != MAGIC_HEADER[i]) return false
        }
        return true
    }

    fun isEncrypted(source: BufferedSource): Boolean {
        val peeked = source.peek()
        if (!peeked.request(MAGIC_HEADER.size.toLong())) return false
        val prefix = peeked.readByteArray(MAGIC_HEADER.size.toLong())
        return isEncrypted(prefix)
    }

    fun encrypt(
        plaintext: ByteArray,
        passphrase: CharArray,
        random: SecureRandom = SecureRandom(),
    ): ByteArray {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        val salt = ByteArray(SALT_BYTES).also(random::nextBytes)
        val iv = ByteArray(IV_BYTES).also(random::nextBytes)
        val key = deriveKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(MAGIC_HEADER)
            cipher.updateAAD(salt)
            val ciphertext = cipher.doFinal(plaintext)
            ByteArray(HEADER_PREFIX_BYTES + ciphertext.size).apply {
                MAGIC_HEADER.copyInto(this, destinationOffset = 0)
                salt.copyInto(this, destinationOffset = MAGIC_HEADER.size)
                iv.copyInto(this, destinationOffset = MAGIC_HEADER.size + SALT_BYTES)
                ciphertext.copyInto(this, destinationOffset = HEADER_PREFIX_BYTES)
            }
        } catch (e: GeneralSecurityException) {
            throw IOException("Failed to encrypt backup payload", e)
        } finally {
            key.encoded?.fill(0)
        }
    }

    fun decrypt(
        payload: ByteArray,
        passphrase: CharArray,
    ): ByteArray {
        if (passphrase.isEmpty()) {
            throw BackupPassphraseRequiredException()
        }
        if (!isEncrypted(payload) || payload.size <= HEADER_PREFIX_BYTES + (GCM_TAG_BITS / 8)) {
            throw BackupDecryptionException("Invalid or truncated encrypted backup")
        }
        val salt = payload.copyOfRange(MAGIC_HEADER.size, MAGIC_HEADER.size + SALT_BYTES)
        val iv = payload.copyOfRange(MAGIC_HEADER.size + SALT_BYTES, HEADER_PREFIX_BYTES)
        val ciphertext = payload.copyOfRange(HEADER_PREFIX_BYTES, payload.size)
        val key = deriveKey(passphrase, salt)
        return try {
            val cipher = Cipher.getInstance(CIPHER_TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
            cipher.updateAAD(MAGIC_HEADER)
            cipher.updateAAD(salt)
            cipher.doFinal(ciphertext)
        } catch (e: GeneralSecurityException) {
            throw BackupDecryptionException("Backup decryption failed: wrong passphrase or tampered data", e)
        } finally {
            key.encoded?.fill(0)
        }
    }

    fun encryptingSink(
        delegate: BufferedSink,
        passphrase: CharArray,
        random: SecureRandom = SecureRandom(),
    ): BufferedSink {
        require(passphrase.isNotEmpty()) { "Passphrase must not be empty" }
        val passphraseCopy = passphrase.copyOf()
        val plaintextBuffer = Buffer()
        val wrapper =
            object : ForwardingSink(plaintextBuffer) {
                private var closed = false

                override fun close() {
                    if (closed) return
                    closed = true
                    try {
                        val encrypted = encrypt(plaintextBuffer.readByteArray(), passphraseCopy, random)
                        delegate.write(encrypted)
                        delegate.flush()
                    } finally {
                        passphraseCopy.fill('\u0000')
                        delegate.close()
                    }
                }
            }
        return wrapper.buffer()
    }

    fun decryptingSource(
        source: BufferedSource,
        passphrase: CharArray?,
    ): BufferedSource {
        if (!isEncrypted(source)) {
            return source
        }
        if (passphrase == null || passphrase.isEmpty()) {
            source.close()
            throw BackupPassphraseRequiredException()
        }
        val encrypted = source.use { it.readByteArray() }
        val decrypted = decrypt(encrypted, passphrase)
        return Buffer().write(decrypted)
    }

    private fun deriveKey(
        passphrase: CharArray,
        salt: ByteArray,
    ): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, PBKDF2_ITERATIONS, KEY_BITS)
        return try {
            val factory = SecretKeyFactory.getInstance(KDF_ALGORITHM)
            val keyBytes = factory.generateSecret(spec).encoded
            try {
                SecretKeySpec(keyBytes, "AES")
            } finally {
                keyBytes.fill(0)
            }
        } finally {
            spec.clearPassword()
        }
    }
}

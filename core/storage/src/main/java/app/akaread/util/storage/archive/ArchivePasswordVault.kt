package app.akaread.util.storage.archive

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyStore
import java.security.MessageDigest
import java.util.UUID
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface ArchiveVaultCipher {
    fun encrypt(
        plaintext: ByteArray,
        aad: ByteArray,
    ): ByteArray

    fun decrypt(
        payload: ByteArray,
        aad: ByteArray,
    ): ByteArray
}

class AndroidKeystoreVaultCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : ArchiveVaultCipher {
    override fun encrypt(
        plaintext: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(aad)
        val iv = cipher.iv
        val ciphertext = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + ciphertext.size).apply {
            this[0] = iv.size.toByte()
            iv.copyInto(this, destinationOffset = 1)
            ciphertext.copyInto(this, destinationOffset = 1 + iv.size)
        }
    }

    override fun decrypt(
        payload: ByteArray,
        aad: ByteArray,
    ): ByteArray {
        if (payload.size < 2) throw GeneralSecurityException("Truncated vault payload")
        val ivLen = payload[0].toInt() and 0xFF
        if (ivLen != GCM_IV_BYTES || payload.size <= 1 + ivLen + GCM_TAG_BYTES) {
            throw GeneralSecurityException("Invalid vault IV length: $ivLen")
        }
        val iv = payload.copyOfRange(1, 1 + ivLen)
        val ciphertext = payload.copyOfRange(1 + ivLen, payload.size)
        val key = getOrCreateKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        cipher.updateAAD(aad)
        return cipher.doFinal(ciphertext)
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        (keyStore.getKey(keyAlias, null) as? SecretKey)?.let { return it }
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec =
            KeyGenParameterSpec
                .Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(KEY_BITS)
                .setRandomizedEncryptionRequired(true)
                .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }

    companion object {
        const val DEFAULT_KEY_ALIAS = "akaread_archive_vault_v1"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val KEY_BITS = 256
        private const val GCM_IV_BYTES = 12
        private const val GCM_TAG_BITS = 128
        private const val GCM_TAG_BYTES = GCM_TAG_BITS / 8
    }
}

data class SavedArchivePasswordInfo(
    val id: String,
    val label: String,
    val lastUsedAt: Long,
)

class ArchivePasswordVault(
    val storageFile: File,
    private val cipher: ArchiveVaultCipher,
    private val nowMs: () -> Long = System::currentTimeMillis,
) {
    constructor(context: Context) : this(
        storageFile = File(context.noBackupFilesDir, VAULT_FILE_NAME),
        cipher = AndroidKeystoreVaultCipher(),
    )

    private data class StoredEntry(
        val id: String,
        val label: String,
        val password: String,
        val lastUsedAt: Long,
    )

    private data class VaultState(
        val byArchiveHash: LinkedHashMap<String, String> = linkedMapOf(),
        val bySeriesHash: LinkedHashMap<String, String> = linkedMapOf(),
        val globalEntries: MutableList<StoredEntry> = mutableListOf(),
    )

    private val lock = Any()
    private var loaded: Boolean = false
    private var state: VaultState = VaultState()

    fun candidatesFor(
        archiveId: String,
        seriesId: String? = null,
        maxGlobalCandidates: Int = DEFAULT_MAX_GLOBAL_CANDIDATES,
    ): List<CharArray> =
        synchronized(lock) {
            ensureLoadedLocked()
            val seen = LinkedHashSet<String>()
            state.byArchiveHash[hashKey(archiveId)]?.takeIf { it.isNotEmpty() }?.let(seen::add)
            if (!seriesId.isNullOrBlank()) {
                state.bySeriesHash[hashKey(seriesId)]?.takeIf { it.isNotEmpty() }?.let(seen::add)
            }
            state.globalEntries
                .sortedByDescending { it.lastUsedAt }
                .take(maxGlobalCandidates.coerceAtLeast(0))
                .forEach { entry ->
                    if (entry.password.isNotEmpty()) {
                        seen.add(entry.password)
                    }
                }
            seen.map { it.toCharArray() }
        }

    fun saveForArchive(
        archiveId: String,
        password: CharArray,
    ) {
        if (archiveId.isBlank() || password.isEmpty()) return
        synchronized(lock) {
            ensureLoadedLocked()
            state.byArchiveHash[hashKey(archiveId)] = String(password)
            persistLocked()
        }
    }

    fun saveForSeries(
        seriesId: String,
        password: CharArray,
    ) {
        if (seriesId.isBlank() || password.isEmpty()) return
        synchronized(lock) {
            ensureLoadedLocked()
            state.bySeriesHash[hashKey(seriesId)] = String(password)
            persistLocked()
        }
    }

    fun saveGlobalPassword(
        password: CharArray,
        label: String = "",
    ): String {
        require(password.isNotEmpty()) { "Password must not be empty" }
        val plain = String(password)
        val trimmedLabel = label.trim()
        synchronized(lock) {
            ensureLoadedLocked()
            val now = nowMs()
            val existingIdx = state.globalEntries.indexOfFirst { it.password == plain }
            val id =
                if (existingIdx >= 0) {
                    val existing = state.globalEntries[existingIdx]
                    state.globalEntries[existingIdx] =
                        existing.copy(
                            label = trimmedLabel.ifEmpty { existing.label },
                            lastUsedAt = now,
                        )
                    existing.id
                } else {
                    UUID.randomUUID().toString().also { newId ->
                        state.globalEntries.add(
                            StoredEntry(
                                id = newId,
                                label = trimmedLabel,
                                password = plain,
                                lastUsedAt = now,
                            ),
                        )
                    }
                }
            persistLocked()
            return id
        }
    }

    fun markUsed(password: CharArray) {
        if (password.isEmpty()) return
        val plain = String(password)
        synchronized(lock) {
            ensureLoadedLocked()
            val idx = state.globalEntries.indexOfFirst { it.password == plain }
            if (idx >= 0) {
                state.globalEntries[idx] = state.globalEntries[idx].copy(lastUsedAt = nowMs())
                persistLocked()
            }
        }
    }

    fun listSavedPasswords(): List<SavedArchivePasswordInfo> =
        synchronized(lock) {
            ensureLoadedLocked()
            state.globalEntries
                .sortedByDescending { it.lastUsedAt }
                .map { SavedArchivePasswordInfo(it.id, it.label, it.lastUsedAt) }
        }

    fun archiveBindingCount(): Int =
        synchronized(lock) {
            ensureLoadedLocked()
            state.byArchiveHash.size + state.bySeriesHash.size
        }

    fun removeGlobalPassword(id: String): Boolean =
        synchronized(lock) {
            ensureLoadedLocked()
            val removed = state.globalEntries.removeAll { it.id == id }
            if (removed) persistLocked()
            removed
        }

    fun clearAll() =
        synchronized(lock) {
            state = VaultState()
            loaded = true
            if (storageFile.exists()) {
                storageFile.delete()
            }
        }

    private fun ensureLoadedLocked() {
        if (loaded) return
        loaded = true
        if (!storageFile.isFile || storageFile.length() <= MAGIC_HEADER.size) {
            state = VaultState()
            return
        }
        val raw =
            runCatching { storageFile.readBytes() }.getOrNull() ?: run {
                state = VaultState()
                return
            }
        if (raw.size <= MAGIC_HEADER.size || !raw.copyOfRange(0, MAGIC_HEADER.size).contentEquals(MAGIC_HEADER)) {
            state = VaultState()
            return
        }
        val encrypted = raw.copyOfRange(MAGIC_HEADER.size, raw.size)
        val plaintext =
            try {
                cipher.decrypt(encrypted, VAULT_AAD)
            } catch (_: GeneralSecurityException) {
                state = VaultState()
                return
            } catch (_: IOException) {
                state = VaultState()
                return
            }
        try {
            state = decodeState(plaintext)
        } catch (_: IOException) {
            state = VaultState()
        } finally {
            plaintext.fill(0)
        }
    }

    private fun persistLocked() {
        val plaintext = encodeState(state)
        val encrypted =
            try {
                cipher.encrypt(plaintext, VAULT_AAD)
            } catch (e: GeneralSecurityException) {
                throw IOException("Failed to encrypt archive password vault", e)
            } finally {
                plaintext.fill(0)
            }
        val blob =
            ByteArray(MAGIC_HEADER.size + encrypted.size).apply {
                MAGIC_HEADER.copyInto(this, destinationOffset = 0)
                encrypted.copyInto(this, destinationOffset = MAGIC_HEADER.size)
            }
        storageFile.parentFile?.mkdirs()
        val tmp = File(storageFile.parentFile, ".${storageFile.name}.${System.nanoTime()}.tmp")
        try {
            tmp.writeBytes(blob)
            if (!tmp.renameTo(storageFile)) {
                tmp.copyTo(storageFile, overwrite = true)
                tmp.delete()
            }
        } catch (e: Throwable) {
            tmp.delete()
            throw e
        }
    }

    private fun encodeState(vault: VaultState): ByteArray {
        val out = ByteArrayOutputStream()
        DataOutputStream(out).use { dos ->
            dos.writeInt(SCHEMA_VERSION)
            dos.writeInt(vault.byArchiveHash.size)
            vault.byArchiveHash.forEach { (k, v) ->
                dos.writeUTF(k)
                dos.writeUTF(v)
            }
            dos.writeInt(vault.bySeriesHash.size)
            vault.bySeriesHash.forEach { (k, v) ->
                dos.writeUTF(k)
                dos.writeUTF(v)
            }
            dos.writeInt(vault.globalEntries.size)
            vault.globalEntries.forEach { entry ->
                dos.writeUTF(entry.id)
                dos.writeUTF(entry.label)
                dos.writeUTF(entry.password)
                dos.writeLong(entry.lastUsedAt)
            }
        }
        return out.toByteArray()
    }

    private fun decodeState(bytes: ByteArray): VaultState {
        DataInputStream(ByteArrayInputStream(bytes)).use { dis ->
            val version = dis.readInt()
            if (version != SCHEMA_VERSION) throw IOException("Unsupported vault schema: $version")
            val archiveCount = dis.readInt().coerceIn(0, MAX_ENTRIES)
            val byArchive = LinkedHashMap<String, String>(archiveCount)
            repeat(archiveCount) {
                byArchive[dis.readUTF()] = dis.readUTF()
            }
            val seriesCount = dis.readInt().coerceIn(0, MAX_ENTRIES)
            val bySeries = LinkedHashMap<String, String>(seriesCount)
            repeat(seriesCount) {
                bySeries[dis.readUTF()] = dis.readUTF()
            }
            val globalCount = dis.readInt().coerceIn(0, MAX_ENTRIES)
            val globals = ArrayList<StoredEntry>(globalCount)
            repeat(globalCount) {
                globals.add(
                    StoredEntry(
                        id = dis.readUTF(),
                        label = dis.readUTF(),
                        password = dis.readUTF(),
                        lastUsedAt = dis.readLong(),
                    ),
                )
            }
            return VaultState(byArchive, bySeries, globals)
        }
    }

    companion object {
        const val VAULT_FILE_NAME = "archive_passwords.enc"
        const val DEFAULT_MAX_GLOBAL_CANDIDATES = 20
        private const val SCHEMA_VERSION = 1
        private const val MAX_ENTRIES = 10_000
        private val MAGIC_HEADER = byteArrayOf('A'.code.toByte(), 'K'.code.toByte(), 'A'.code.toByte(), 'P'.code.toByte(), 0x01)
        private val VAULT_AAD = "AKAP:v1:akaread_archive_vault_v1".toByteArray(Charsets.UTF_8)

        internal fun hashKey(raw: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
            return digest.joinToString("") { "%02x".format(it) }
        }
    }
}

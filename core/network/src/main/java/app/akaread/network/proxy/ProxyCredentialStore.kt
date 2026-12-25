package app.akaread.network.proxy

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import app.akaread.core.preferences.NetworkPreferences
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import okio.ByteString.Companion.decodeBase64
import okio.ByteString.Companion.toByteString
import timber.log.Timber
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

interface ProxySecretCipher {
    fun encrypt(
        aad: String,
        plaintext: ByteArray,
    ): ByteArray

    fun decrypt(
        aad: String,
        ciphertext: ByteArray,
    ): ByteArray
}

class AndroidKeyStoreProxyCipher(
    private val keyAlias: String = DEFAULT_KEY_ALIAS,
) : ProxySecretCipher {
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val existing = keyStore.getKey(keyAlias, null) as? SecretKey
        if (existing != null) return existing

        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
        val spec =
            KeyGenParameterSpec
                .Builder(keyAlias, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setKeySize(256)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setRandomizedEncryptionRequired(true)
                .build()
        generator.init(spec)
        return generator.generateKey()
    }

    override fun encrypt(
        aad: String,
        plaintext: ByteArray,
    ): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, getOrCreateKey())
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        require(iv.size == IV_BYTES) { "Unexpected GCM IV length: ${iv.size}" }
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = FORMAT_VERSION
            iv.copyInto(this, destinationOffset = 1)
            encrypted.copyInto(this, destinationOffset = 1 + iv.size)
        }
    }

    override fun decrypt(
        aad: String,
        ciphertext: ByteArray,
    ): ByteArray {
        require(ciphertext.size > 1 + IV_BYTES + TAG_BYTES) { "Ciphertext truncated" }
        require(ciphertext[0] == FORMAT_VERSION) { "Unsupported ciphertext version: ${ciphertext[0]}" }
        val iv = ciphertext.copyOfRange(1, 1 + IV_BYTES)
        val payload = ciphertext.copyOfRange(1 + IV_BYTES, ciphertext.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_BITS, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(payload)
    }

    companion object {
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val DEFAULT_KEY_ALIAS = "akaread_network_proxy_v1"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val FORMAT_VERSION: Byte = 1
        private const val IV_BYTES = 12
        private const val TAG_BYTES = 16
        private const val TAG_BITS = 128
    }
}

class AesGcmInMemoryCipher(
    private val key: SecretKey,
    private val random: SecureRandom = SecureRandom(),
) : ProxySecretCipher {
    override fun encrypt(
        aad: String,
        plaintext: ByteArray,
    ): ByteArray {
        val iv = ByteArray(12).also(random::nextBytes)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        val encrypted = cipher.doFinal(plaintext)
        return ByteArray(1 + iv.size + encrypted.size).apply {
            this[0] = 1
            iv.copyInto(this, 1)
            encrypted.copyInto(this, 1 + iv.size)
        }
    }

    override fun decrypt(
        aad: String,
        ciphertext: ByteArray,
    ): ByteArray {
        require(ciphertext.size > 29 && ciphertext[0] == 1.toByte()) { "Invalid ciphertext" }
        val iv = ciphertext.copyOfRange(1, 13)
        val payload = ciphertext.copyOfRange(13, ciphertext.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, iv))
        cipher.updateAAD(aad.toByteArray(Charsets.UTF_8))
        return cipher.doFinal(payload)
    }
}

class ProxyCredentialStore(
    private val readEncoded: () -> String,
    private val writeEncoded: (String) -> Unit,
    private val cipher: ProxySecretCipher = AndroidKeyStoreProxyCipher(),
    private val json: Json = Json { ignoreUnknownKeys = true },
) {
    constructor(
        preferences: NetworkPreferences,
        cipher: ProxySecretCipher = AndroidKeyStoreProxyCipher(),
        json: Json = Json { ignoreUnknownKeys = true },
    ) : this(
        readEncoded = { preferences.proxyCredentialsEncrypted().get() },
        writeEncoded = { value ->
            if (value.isEmpty()) {
                preferences.proxyCredentialsEncrypted().delete()
            } else {
                preferences.proxyCredentialsEncrypted().set(value)
            }
        },
        cipher = cipher,
        json = json,
    )

    @Serializable
    private data class StoredCredential(
        val u: String,
        val p: String,
    )

    private val lock = Any()

    @Volatile
    private var cache: Map<String, ProxyCredentials>? = null

    fun get(id: String): ProxyCredentials? = loadAll()[id]

    fun put(
        id: String,
        credentials: ProxyCredentials?,
    ): Boolean =
        synchronized(lock) {
            val current = loadAll().toMutableMap()
            if (credentials == null || !credentials.isPresent) {
                current.remove(id)
            } else {
                current[id] = credentials
            }
            persist(current)
        }

    fun remove(id: String): Boolean = put(id, null)

    fun clear(): Boolean =
        synchronized(lock) {
            cache = emptyMap()
            writeEncoded("")
            true
        }

    private fun loadAll(): Map<String, ProxyCredentials> {
        cache?.let { return it }
        return synchronized(lock) {
            cache?.let { return@synchronized it }
            val encoded = readEncoded()
            if (encoded.isBlank()) {
                return@synchronized emptyMap<String, ProxyCredentials>().also { cache = it }
            }
            val decoded =
                runCatching {
                    val rawBytes = encoded.decodeBase64()?.toByteArray() ?: return@runCatching emptyMap()
                    val plain = cipher.decrypt(AAD, rawBytes).toString(Charsets.UTF_8)
                    json
                        .decodeFromString<Map<String, StoredCredential>>(plain)
                        .mapValues { ProxyCredentials(it.value.u, it.value.p) }
                }.onFailure { error ->
                    Timber.e(error, "Failed to decrypt stored proxy credentials")
                }.getOrDefault(emptyMap())
            decoded.also { cache = it }
        }
    }

    private fun persist(entries: Map<String, ProxyCredentials>): Boolean {
        if (entries.isEmpty()) {
            cache = emptyMap()
            writeEncoded("")
            return true
        }
        return runCatching {
            val serialized =
                json
                    .encodeToString(entries.mapValues { StoredCredential(it.value.username, it.value.password) })
                    .toByteArray(Charsets.UTF_8)
            val encrypted = cipher.encrypt(AAD, serialized).toByteString().base64()
            writeEncoded(encrypted)
            cache = entries.toMap()
            true
        }.onFailure { error ->
            Timber.e(error, "Failed to encrypt proxy credentials")
        }.getOrDefault(false)
    }

    companion object {
        private const val AAD = "akaread.network.proxy.credentials.v1"
    }
}

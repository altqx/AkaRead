package app.akaread.util.lang

import java.security.MessageDigest

object Hash {
    private val MD5 get() = MessageDigest.getInstance("MD5")

    private val SHA256 get() = MessageDigest.getInstance("SHA-256")

    fun sha256(bytes: ByteArray): String = SHA256.digest(bytes).toHexString()

    fun md5(bytes: ByteArray): String = MD5.digest(bytes).toHexString()

    fun md5(string: String): String = md5(string.toByteArray())
}

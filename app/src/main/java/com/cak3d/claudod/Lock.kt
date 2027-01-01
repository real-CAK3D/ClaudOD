package com.cak3d.claudod

import java.security.*
import java.security.spec.*
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** What friends say to each other is locked with keys that only their two phones have. All of it is what Android comes with: P-256, HKDF and AES-GCM. */
object Lock {
    fun b64(b: ByteArray): String = Base64.getUrlEncoder().withoutPadding().encodeToString(b)
    fun unb64(s: String): ByteArray = Base64.getUrlDecoder().decode(s)
    fun hash(s: String) = MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    /** Keys for one friendship: one for each direction, and six digits that are the same on both phones if nobody is in between. */
    class Keys(val fromInviter: String, val fromGuest: String, val code: String)

    fun newPair(): KeyPair = KeyPairGenerator.getInstance("EC").apply { initialize(ECGenParameterSpec("secp256r1")) }.generateKeyPair()
    /** The other one's key, if it is one of the same kind. The first 27 bytes say which kind. */
    private fun theirs(s: String, mine: PublicKey): PublicKey {
        val b = unb64(s)
        require(b.size == 91 && b.copyOf(27).contentEquals(mine.encoded.copyOf(27)))
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(b))
    }
    fun privateOf(s: String): PrivateKey = KeyFactory.getInstance("EC").generatePrivate(PKCS8EncodedKeySpec(unb64(s)))

    /** `secret` was in the invitation, so whoever listens in later has neither that nor the phones' own keys. */
    fun agree(mine: PrivateKey, minePublic: PublicKey, other: String, secret: String, id: String, inviter: String, guest: String): Keys {
        val shared = KeyAgreement.getInstance("ECDH").run { init(mine); doPhase(theirs(other, minePublic), true); generateSecret() }
        val all = derive(shared + secret.toByteArray(), "claudod 1|$id|$inviter|$guest", 72)
        val n = all.copyOfRange(64, 72).fold(0L) { sum, b -> (sum shl 8) or (b.toLong() and 0xFF) }.ushr(1)
        return Keys(b64(all.copyOfRange(0, 32)), b64(all.copyOfRange(32, 64)), "%06d".format(n % 1_000_000))
    }
    /** HKDF, as in RFC 5869, without a salt. */
    fun derive(from: ByteArray, info: String, long: Int, salt: ByteArray = ByteArray(32)): ByteArray = derive(from, info.toByteArray(), long, salt)
    fun derive(from: ByteArray, info: ByteArray, long: Int, salt: ByteArray): ByteArray {
        fun mac(key: ByteArray, text: ByteArray) = Mac.getInstance("HmacSHA256").run { init(SecretKeySpec(key, "HmacSHA256")); doFinal(text) }
        val key = mac(salt, from); var all = ByteArray(0); var last = ByteArray(0); var i = 1
        while (all.size < long) { last = mac(key, last + info + byteArrayOf(i++.toByte())); all += last }
        return all.copyOf(long)
    }

    fun shut(key: String, about: String, text: String): String {
        val nonce = ByteArray(12).also { SecureRandom().nextBytes(it) }
        return b64(nonce + cipher(Cipher.ENCRYPT_MODE, key, nonce, about).doFinal(text.toByteArray()))
    }
    /** Null if it was locked with another key, for something else, or changed on its way. */
    fun open(key: String, about: String, s: String): String? = try {
        val b = unb64(s); String(cipher(Cipher.DECRYPT_MODE, key, b.copyOf(12), about).doFinal(b, 12, b.size - 12))
    } catch (_: Exception) { null }
    private fun cipher(mode: Int, key: String, nonce: ByteArray, about: String) = Cipher.getInstance("AES/GCM/NoPadding").apply {
        init(mode, SecretKeySpec(unb64(key), "AES"), GCMParameterSpec(128, nonce)); updateAAD(about.toByteArray())
    }
}

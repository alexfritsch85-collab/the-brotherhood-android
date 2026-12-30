package com.thebrotherhood.app

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyFactory
import java.security.KeyStore
import java.security.MessageDigest
import java.security.PublicKey
import java.security.spec.MGF1ParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.OAEPParameterSpec
import javax.crypto.spec.PSource
import javax.crypto.spec.SecretKeySpec

internal data class EncryptedPayload(
    val ciphertext: String,
    val nonce: String,
    val senderWrappedKey: String,
    val recipientWrappedKey: String
)

internal object BrotherhoodCrypto {
    private const val KEY_ALIAS = "the_brotherhood_rsa_oaep_v1"
    private const val ANDROID_KEYSTORE = "AndroidKeyStore"
    private val oaep = OAEPParameterSpec(
        "SHA-256",
        "MGF1",
        MGF1ParameterSpec.SHA1,
        PSource.PSpecified.DEFAULT
    )

    @Synchronized
    fun publicKeyBase64(context: Context): String {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        if (!store.containsAlias(KEY_ALIAS)) {
            val generator = java.security.KeyPairGenerator.getInstance("RSA", ANDROID_KEYSTORE)
            generator.initialize(
                KeyGenParameterSpec.Builder(
                    KEY_ALIAS,
                    KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                )
                    .setKeySize(3072)
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_RSA_OAEP)
                    .setUserAuthenticationRequired(false)
                    .build()
            )
            generator.generateKeyPair()
        }
        val publicKey = store.getCertificate(KEY_ALIAS)?.publicKey
            ?: throw IllegalStateException("Geräteschlüssel konnte nicht geladen werden.")
        return Base64.encodeToString(publicKey.encoded, Base64.NO_WRAP)
    }

    fun fingerprint(publicKeyBase64: String): String {
        val bytes = MessageDigest.getInstance("SHA-256").digest(Base64.decode(publicKeyBase64, Base64.DEFAULT))
        return bytes.take(20).joinToString(":") { "%02X".format(it) }
    }

    fun encrypt(plainText: String, senderPublicKeyBase64: String, recipientPublicKeyBase64: String): EncryptedPayload {
        val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val aesCipher = Cipher.getInstance("AES/GCM/NoPadding")
        aesCipher.init(Cipher.ENCRYPT_MODE, aes)
        val ciphertext = aesCipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val nonce = aesCipher.iv
        val rawKey = aes.encoded

        fun wrap(publicKeyBase64: String): String {
            val publicKey = decodePublicKey(publicKeyBase64)
            val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            rsa.init(Cipher.ENCRYPT_MODE, publicKey, oaep)
            return Base64.encodeToString(rsa.doFinal(rawKey), Base64.NO_WRAP)
        }

        return EncryptedPayload(
            Base64.encodeToString(ciphertext, Base64.NO_WRAP),
            Base64.encodeToString(nonce, Base64.NO_WRAP),
            wrap(senderPublicKeyBase64),
            wrap(recipientPublicKeyBase64)
        )
    }

    fun decrypt(ciphertextBase64: String, nonceBase64: String, wrappedKeyBase64: String): String {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val privateKey = store.getKey(KEY_ALIAS, null) as? java.security.PrivateKey
            ?: throw IllegalStateException("Privater Geräteschlüssel fehlt. Nachrichten können auf diesem Gerät nicht entschlüsselt werden.")
        val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsa.init(Cipher.DECRYPT_MODE, privateKey, oaep)
        val rawKey = rsa.doFinal(Base64.decode(wrappedKeyBase64, Base64.DEFAULT))
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(rawKey, "AES"),
            GCMParameterSpec(128, Base64.decode(nonceBase64, Base64.DEFAULT))
        )
        return String(aes.doFinal(Base64.decode(ciphertextBase64, Base64.DEFAULT)), Charsets.UTF_8)
    }


    fun encryptBytes(plainBytes: ByteArray, senderPublicKeyBase64: String, recipientPublicKeyBase64: String): EncryptedPayload {
        val aes = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, aes)
        val encrypted = cipher.doFinal(plainBytes)
        fun wrap(keyBase64: String): String {
            val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
            rsa.init(Cipher.ENCRYPT_MODE, decodePublicKey(keyBase64), oaep)
            return Base64.encodeToString(rsa.doFinal(aes.encoded), Base64.NO_WRAP)
        }
        return EncryptedPayload(
            Base64.encodeToString(encrypted, Base64.NO_WRAP),
            Base64.encodeToString(cipher.iv, Base64.NO_WRAP),
            wrap(senderPublicKeyBase64),
            wrap(recipientPublicKeyBase64)
        )
    }

    fun decryptBytes(ciphertext: ByteArray, nonceBase64: String, wrappedKeyBase64: String): ByteArray {
        val store = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
        val privateKey = store.getKey(KEY_ALIAS, null) as? java.security.PrivateKey
            ?: throw IllegalStateException("Privater Geräteschlüssel fehlt.")
        val rsa = Cipher.getInstance("RSA/ECB/OAEPWithSHA-256AndMGF1Padding")
        rsa.init(Cipher.DECRYPT_MODE, privateKey, oaep)
        val rawKey = rsa.doFinal(Base64.decode(wrappedKeyBase64, Base64.DEFAULT))
        val aes = Cipher.getInstance("AES/GCM/NoPadding")
        aes.init(Cipher.DECRYPT_MODE, SecretKeySpec(rawKey, "AES"), GCMParameterSpec(128, Base64.decode(nonceBase64, Base64.DEFAULT)))
        return aes.doFinal(ciphertext)
    }

    private fun decodePublicKey(encoded: String): PublicKey =
        KeyFactory.getInstance("RSA").generatePublic(
            X509EncodedKeySpec(Base64.decode(encoded, Base64.DEFAULT))
        )
}

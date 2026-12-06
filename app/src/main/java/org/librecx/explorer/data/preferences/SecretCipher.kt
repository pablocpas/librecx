package org.librecx.explorer.data.preferences

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

/**
 * Hardware-backed Android Keystore AES-256-GCM cipher for encrypting stored credentials
 * (SMB/SFTP/FTP/WebDAV passwords, SFTP key passphrases, and local FTP server password).
 * Format: "enc:v1:" + Base64(iv[12] || ciphertext+tag).
 * Backward-compatible: transparently reads legacy unencrypted strings and migrates on next save.
 */
object SecretCipher {

    private const val PROVIDER = "AndroidKeyStore"
    private const val ALIAS = "librecx_secrets_v1"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    private const val PREFIX = "enc:v1:"
    private const val IV_SIZE = 12
    private const val GCM_TAG_BYTES = 16

    @Volatile
    private var cachedKey: SecretKey? = null

    private fun getOrCreateKey(): SecretKey? {
        cachedKey?.let { return it }
        return synchronized(this) {
            cachedKey?.let { return@synchronized it }
            runCatching {
                val ks = KeyStore.getInstance(PROVIDER).apply { load(null) }
                val key = (ks.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey ?: run {
                    val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, PROVIDER)
                    gen.init(
                        KeyGenParameterSpec.Builder(
                            ALIAS,
                            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
                        )
                            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                            .setKeySize(256)
                            .build()
                    )
                    gen.generateKey()
                }
                cachedKey = key
                key
            }.getOrNull()
        }
    }

    fun encrypt(plain: String): String {
        if (plain.isEmpty() || plain.startsWith(PREFIX)) return plain
        val key = getOrCreateKey() ?: return plain
        return runCatching {
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.ENCRYPT_MODE, key)
            val iv = cipher.iv
            check(iv != null && iv.size == IV_SIZE) { "Unexpected GCM IV size" }
            val combined = iv + cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
            PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
        }.getOrElse {
            cachedKey = null
            plain
        }
    }

    fun decrypt(stored: String): String {
        if (stored.isEmpty() || !stored.startsWith(PREFIX)) return stored
        val key = getOrCreateKey() ?: return ""
        return runCatching {
            val payload = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            if (payload.size < IV_SIZE + GCM_TAG_BYTES) return ""
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, payload, 0, IV_SIZE))
            String(cipher.doFinal(payload, IV_SIZE, payload.size - IV_SIZE), Charsets.UTF_8)
        }.getOrElse {
            cachedKey = null
            ""
        }
    }
}

package com.zhumeng.fake115.data

import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import android.util.Log
import java.security.InvalidKeyException
import java.security.KeyStore
import java.security.KeyStoreException
import java.security.ProviderException
import java.security.UnrecoverableKeyException
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec

internal data class DecryptResult(
    val plainText: String,
    val needsMigration: Boolean,
    val corrupted: Boolean = false,
)

/**
 * 基于 Android Keystore (minSdk 31) 的轻量 AES-256-GCM 加解密工具。
 * 密文使用 "enc:v1:" 前缀标识，读取旧明文值时自动标记 needsMigration 以便无感迁移。
 */
internal object SecurePrefsCrypto {
    private const val TAG = "SecurePrefsCrypto"
    private const val KEYSTORE_PROVIDER = "AndroidKeyStore"
    private const val KEY_ALIAS = "fake115_secure_prefs_aes_key"
    private const val TRANSFORMATION = "AES/GCM/NoPadding"
    internal const val PREFIX = "enc:v1:"
    private const val IV_LENGTH_BYTES = 12
    private const val TAG_LENGTH_BITS = 128

    fun encrypt(plainText: String): String {
        if (plainText.isEmpty()) return ""
        return try {
            encryptWithKey(plainText, getOrCreateKey())
        } catch (e: Exception) {
            if (isRecoverableKeystoreError(e)) {
                Log.w(TAG, "Keystore error during encrypt, recreating key and retrying once", e)
                try {
                    encryptWithKey(plainText, recreateKey())
                } catch (retryError: Exception) {
                    Log.w(TAG, "Failed to encrypt preference value after key recreation", retryError)
                    throw IllegalStateException("本地凭据加密失败，请重试。", retryError)
                }
            } else {
                Log.w(TAG, "Failed to encrypt preference value", e)
                throw IllegalStateException("本地凭据加密失败，请重试。", e)
            }
        }
    }

    fun decrypt(stored: String): DecryptResult {
        if (stored.isEmpty()) return DecryptResult(plainText = "", needsMigration = false)
        if (!stored.startsWith(PREFIX)) {
            return DecryptResult(plainText = stored, needsMigration = true)
        }
        return try {
            val combined = Base64.decode(stored.removePrefix(PREFIX), Base64.NO_WRAP)
            if (combined.size <= IV_LENGTH_BYTES) {
                return DecryptResult(plainText = "", needsMigration = false, corrupted = true)
            }
            val iv = combined.copyOfRange(0, IV_LENGTH_BYTES)
            val cipherBytes = combined.copyOfRange(IV_LENGTH_BYTES, combined.size)
            val cipher = Cipher.getInstance(TRANSFORMATION)
            cipher.init(Cipher.DECRYPT_MODE, getOrCreateKey(), GCMParameterSpec(TAG_LENGTH_BITS, iv))
            val plainBytes = cipher.doFinal(cipherBytes)
            DecryptResult(plainText = String(plainBytes, Charsets.UTF_8), needsMigration = false)
        } catch (e: Exception) {
            Log.w(TAG, "Failed to decrypt preference value, clearing unreadable entry", e)
            DecryptResult(plainText = "", needsMigration = false, corrupted = true)
        }
    }

    internal fun isRecoverableKeystoreError(error: Throwable): Boolean {
        var current: Throwable? = error
        var depth = 0
        while (current != null && depth < 5) {
            if (
                current is KeyStoreException ||
                current is InvalidKeyException ||
                current is UnrecoverableKeyException ||
                current is ProviderException
            ) {
                return true
            }
            current = current.cause
            depth += 1
        }
        return false
    }

    private fun encryptWithKey(plainText: String, key: SecretKey): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        val iv = cipher.iv
        val cipherBytes = cipher.doFinal(plainText.toByteArray(Charsets.UTF_8))
        val combined = ByteArray(iv.size + cipherBytes.size)
        System.arraycopy(iv, 0, combined, 0, iv.size)
        System.arraycopy(cipherBytes, 0, combined, iv.size, cipherBytes.size)
        return PREFIX + Base64.encodeToString(combined, Base64.NO_WRAP)
    }

    @Synchronized
    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
        return generateKey()
    }

    @Synchronized
    private fun recreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE_PROVIDER).apply { load(null) }
        if (keyStore.containsAlias(KEY_ALIAS)) {
            keyStore.deleteEntry(KEY_ALIAS)
        }
        return generateKey()
    }

    private fun generateKey(): SecretKey {
        val keyGenerator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE_PROVIDER)
        val spec = KeyGenParameterSpec.Builder(
            KEY_ALIAS,
            KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
        )
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .setKeySize(256)
            .build()
        keyGenerator.init(spec)
        return keyGenerator.generateKey()
    }
}

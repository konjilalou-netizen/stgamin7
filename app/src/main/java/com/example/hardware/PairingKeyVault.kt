package com.example.hardware

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Log
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Pure Kotlin RFC-4648 Base64 codec compatible with Android API 24+ (minSdk 24) and pure JVM tests.
 */
object Base64Compat {
    private const val ALPHABET = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789+/"

    fun encode(input: ByteArray): String {
        val out = StringBuilder(((input.size + 2) / 3) * 4)
        var i = 0
        while (i < input.size) {
            val b0 = input[i].toInt() and 0xFF
            val b1 = if (i + 1 < input.size) input[i + 1].toInt() and 0xFF else 0
            val b2 = if (i + 2 < input.size) input[i + 2].toInt() and 0xFF else 0
            val triple = (b0 shl 16) or (b1 shl 8) or b2
            out.append(ALPHABET[(triple shr 18) and 0x3F])
            out.append(ALPHABET[(triple shr 12) and 0x3F])
            out.append(if (i + 1 < input.size) ALPHABET[(triple shr 6) and 0x3F] else '=')
            out.append(if (i + 2 < input.size) ALPHABET[triple and 0x3F] else '=')
            i += 3
        }
        return out.toString()
    }

    fun decode(input: String): ByteArray? {
        val cleaned = input.trim().replace('-', '+').replace('_', '/')
        if (cleaned.isEmpty() || cleaned.length % 4 == 1) return null
        val padded = when (cleaned.length % 4) {
            2 -> "$cleaned=="
            3 -> "$cleaned="
            else -> cleaned
        }
        val out = ByteArray((padded.length / 4) * 3)
        var outLen = 0
        var i = 0
        while (i < padded.length) {
            val c0 = decodeChar(padded[i])
            val c1 = decodeChar(padded[i + 1])
            val p2 = padded[i + 2]
            val p3 = padded[i + 3]
            val c2 = if (p2 == '=') 0 else decodeChar(p2)
            val c3 = if (p3 == '=') 0 else decodeChar(p3)
            if (c0 < 0 || c1 < 0 || c2 < 0 || c3 < 0) return null
            if (p2 == '=' && p3 != '=') return null
            val triple = (c0 shl 18) or (c1 shl 12) or (c2 shl 6) or c3
            out[outLen++] = ((triple shr 16) and 0xFF).toByte()
            if (p2 != '=') out[outLen++] = ((triple shr 8) and 0xFF).toByte()
            if (p3 != '=') out[outLen++] = (triple and 0xFF).toByte()
            i += 4
        }
        return out.copyOf(outLen)
    }

    private fun decodeChar(c: Char): Int = when (c) {
        in 'A'..'Z' -> c - 'A'
        in 'a'..'z' -> c - 'a' + 26
        in '0'..'9' -> c - '0' + 52
        '+' -> 62
        '/' -> 63
        else -> -1
    }
}

/**
 * Validated Base64 <-> 8-byte binary codec for Sony PSN Account IDs required by libchiaki.
 * libchiaki expects an exact 8-byte binary `psn_account_id` buffer, NOT raw Base64 ASCII text.
 */
object PsnAccountIdCodec {
    const val REQUIRED_BYTE_LENGTH = 8

    fun decodeBase64To8Bytes(base64Input: String): ByteArray? {
        val decoded = Base64Compat.decode(base64Input) ?: return null
        return if (decoded.size == REQUIRED_BYTE_LENGTH) decoded else null
    }

    fun isValidBase64AccountId(base64Input: String): Boolean =
        decodeBase64To8Bytes(base64Input) != null

    fun encode8BytesToBase64(bytes: ByteArray): String {
        require(bytes.size == REQUIRED_BYTE_LENGTH) {
            "PSN Account ID must be exactly $REQUIRED_BYTE_LENGTH bytes"
        }
        return Base64Compat.encode(bytes)
    }
}

data class StoredPairingCredentials(
    val stationId: String,
    val psnAccountIdBase64: String,
    val registKeyHex: String,
    val rpKeyHex: String,
    val consoleMac: String = "",
    val hostName: String = "",
    val savedAtEpochMs: Long = System.currentTimeMillis()
) {
    fun isComplete(): Boolean = registKeyHex.isNotBlank() && rpKeyHex.isNotBlank()
}

interface PairingKeyStorage {
    fun getString(key: String): String?
    fun putString(key: String, value: String)
    fun remove(key: String)
}

class SharedPrefsPairingStorage(context: Context) : PairingKeyStorage {
    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    override fun getString(key: String): String? = prefs.getString(key, null)
    override fun putString(key: String, value: String) {
        prefs.edit().putString(key, value).apply()
    }
    override fun remove(key: String) {
        prefs.edit().remove(key).apply()
    }

    companion object {
        const val PREFS_NAME = "crown_gaming_pairing_vault"
    }
}

/**
 * Hardware-backed encrypted local vault (AndroidKeyStore AES-256-GCM) for PlayStation Remote Play
 * pairing secrets (`psnAccountId`, `registKey`, `rpKey`) so stations restore pairing automatically
 * without storing plaintext credentials in SharedPreferences.
 */
class PairingKeyVault(
    private val storage: PairingKeyStorage,
    private val fallbackKeyBytesForJvmTests: ByteArray? = null
) {
    constructor(context: Context) : this(SharedPrefsPairingStorage(context), null)

    private val secureRandom = SecureRandom()

    fun save(credentials: StoredPairingCredentials): Boolean {
        return try {
            val fields = listOf(
                credentials.stationId,
                credentials.psnAccountIdBase64.trim(),
                credentials.registKeyHex.trim(),
                credentials.rpKeyHex.trim(),
                credentials.consoleMac.trim(),
                credentials.hostName.trim(),
                credentials.savedAtEpochMs.toString()
            ).joinToString("|") { Base64Compat.encode(it.toByteArray(Charsets.UTF_8)) }

            val encrypted = encrypt(fields.toByteArray(Charsets.UTF_8))
            storage.putString(keyFor(credentials.stationId), encrypted)
            true
        } catch (e: Exception) {
            safeLogWarn("Failed to save encrypted pairing keys for ${credentials.stationId}: ${e.message}")
            false
        }
    }

    fun load(stationId: String): StoredPairingCredentials? {
        val blob = storage.getString(keyFor(stationId)) ?: return null
        return try {
            val plain = String(decrypt(blob), Charsets.UTF_8)
            val parts = plain.split("|").map { encodedField ->
                if (encodedField.isEmpty()) "" else {
                    String(Base64Compat.decode(encodedField) ?: ByteArray(0), Charsets.UTF_8)
                }
            }
            if (parts.size < 6) return null
            StoredPairingCredentials(
                stationId = parts[0].ifBlank { stationId },
                psnAccountIdBase64 = parts[1],
                registKeyHex = parts[2],
                rpKeyHex = parts[3],
                consoleMac = parts[4],
                hostName = parts[5],
                savedAtEpochMs = parts.getOrNull(6)?.toLongOrNull() ?: 0L
            )
        } catch (e: Exception) {
            safeLogWarn("Failed to decrypt pairing keys for $stationId: ${e.message}")
            null
        }
    }

    fun remove(stationId: String) {
        storage.remove(keyFor(stationId))
    }

    private fun keyFor(stationId: String): String = "enc_pair_$stationId"

    private fun getOrCreateSecretKey(): SecretKey {
        if (fallbackKeyBytesForJvmTests != null) {
            return SecretKeySpec(fallbackKeyBytesForJvmTests, "AES")
        }
        return try {
            val keyStore = KeyStore.getInstance(ANDROID_KEYSTORE).apply { load(null) }
            val existing = keyStore.getKey(KEY_ALIAS, null) as? SecretKey
            if (existing != null) return existing

            val keyGen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, ANDROID_KEYSTORE)
            val spec = KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
            keyGen.init(spec)
            keyGen.generateKey()
        } catch (e: Exception) {
            safeLogWarn("AndroidKeyStore unavailable (${e.message}); using app-scoped AES key")
            val stored = storage.getString(LOCAL_FALLBACK_KEY_PREF)
            val raw = stored?.let { Base64Compat.decode(it) } ?: ByteArray(32).also {
                secureRandom.nextBytes(it)
                storage.putString(LOCAL_FALLBACK_KEY_PREF, Base64Compat.encode(it))
            }
            SecretKeySpec(raw, "AES")
        }
    }

    private fun encrypt(plainBytes: ByteArray): String {
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, secretKey)
        val iv = cipher.iv
        val cipherText = cipher.doFinal(plainBytes)
        val combined = ByteArray(1 + iv.size + cipherText.size)
        combined[0] = iv.size.toByte()
        System.arraycopy(iv, 0, combined, 1, iv.size)
        System.arraycopy(cipherText, 0, combined, 1 + iv.size, cipherText.size)
        return Base64Compat.encode(combined)
    }

    private fun decrypt(encoded: String): ByteArray {
        val combined = Base64Compat.decode(encoded) ?: throw IllegalArgumentException("Invalid Base64 vault payload")
        require(combined.size > 14) { "Corrupted encrypted payload" }
        val ivLen = combined[0].toInt() and 0xFF
        require(ivLen in 12..16 && combined.size > 1 + ivLen) { "Invalid GCM IV length" }
        val iv = combined.copyOfRange(1, 1 + ivLen)
        val cipherText = combined.copyOfRange(1 + ivLen, combined.size)
        val secretKey = getOrCreateSecretKey()
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, secretKey, GCMParameterSpec(GCM_TAG_BITS, iv))
        return cipher.doFinal(cipherText)
    }

    private fun safeLogWarn(msg: String) {
        try {
            Log.w(TAG, msg)
        } catch (_: RuntimeException) {
            // Pure JVM unit test without Android Log shim
        }
    }

    companion object {
        private const val TAG = "PairingKeyVault"
        private const val ANDROID_KEYSTORE = "AndroidKeyStore"
        private const val KEY_ALIAS = "crown_gaming_rp_aes_key_v1"
        private const val LOCAL_FALLBACK_KEY_PREF = "_jvm_aes_fallback"
        private const val TRANSFORMATION = "AES/GCM/NoPadding"
        private const val GCM_TAG_BITS = 128
    }
}

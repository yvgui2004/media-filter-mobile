package com.yvgui.mediafilter.data.cloud

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import com.yvgui.mediafilter.domain.cloud.CloudMode
import java.security.KeyStore
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

data class CloudConfig(
    val mode: CloudMode = CloudMode.LOCAL,
    val endpoint: String = "",
    val model: String = "",
    val onlyWifi: Boolean = false,
    val hasKey: Boolean = false,
    val keyLast4: String? = null,
    /** Optional yuan per million tokens; zero means "do not estimate cost". */
    val inputPricePerM: Double = 0.0,
    val outputPricePerM: Double = 0.0,
) {
    /** 配置完整不代表已获准上传；每批仍需确认。 */
    val configured: Boolean
        get() = endpoint.isNotBlank() && model.isNotBlank() && hasKey
}

/**
 * Cloud settings plus the AES-GCM-encrypted API key. The key ciphertext lives in
 * SharedPreferences; the wrapping key never leaves the Android Keystore. Nothing here
 * logs the key or endpoint response.
 */
class CloudConfigStore(context: Context) {

    private val appContext = context.applicationContext
    private val prefs = appContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(readState())
    val state: StateFlow<CloudConfig> = _state.asStateFlow()

    fun setMode(mode: CloudMode) {
        prefs.edit().putInt(KEY_MODE, mode.value).apply()
        refresh()
    }

    fun setEndpoint(endpoint: String) {
        prefs.edit().putString(KEY_ENDPOINT, endpoint).apply()
        refresh()
    }

    fun setModel(model: String) {
        prefs.edit().putString(KEY_MODEL, model).apply()
        refresh()
    }

    fun setOnlyWifi(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_ONLY_WIFI, enabled).apply()
        refresh()
    }

    /** Survives process death so a queue-all session can pick up where it left off. */
    fun setQueueAll(enabled: Boolean) {
        prefs.edit().putBoolean(KEY_QUEUE_ALL, enabled).apply()
    }

    fun isQueueAll(): Boolean = prefs.getBoolean(KEY_QUEUE_ALL, false)

    fun setPricing(inputPerMillion: Double, outputPerMillion: Double) {
        prefs.edit()
            .putString(KEY_PRICE_IN, inputPerMillion.coerceAtLeast(0.0).toString())
            .putString(KEY_PRICE_OUT, outputPerMillion.coerceAtLeast(0.0).toString())
            .apply()
        refresh()
    }

    /** Encrypts and stores the key; returns failure instead of logging the secret. */
    fun saveApiKey(raw: String): Result<Unit> {
        val key = raw.trim()
        if (key.isEmpty()) return Result.failure(IllegalArgumentException("API Key 不能为空"))
        return runCatching {
            val encrypted = encrypt(key)
            prefs.edit()
                .putString(KEY_CIPHER, encrypted)
                .putString(KEY_LAST4, key.takeLast(4))
                .apply()
            refresh()
        }
    }

    fun clearApiKey() {
        prefs.edit().remove(KEY_CIPHER).remove(KEY_LAST4).apply()
        refresh()
    }

    /** Decrypts on demand; returns null when no key or the Keystore entry is gone. */
    fun readApiKey(): String? {
        val encoded = prefs.getString(KEY_CIPHER, null) ?: return null
        return runCatching { decrypt(encoded) }.getOrNull()
    }

    fun last4(): String? = prefs.getString(KEY_LAST4, null)

    private fun readState(): CloudConfig = CloudConfig(
        mode = CloudMode.fromValue(prefs.getInt(KEY_MODE, CloudMode.LOCAL.value)),
        endpoint = prefs.getString(KEY_ENDPOINT, "").orEmpty(),
        model = prefs.getString(KEY_MODEL, "").orEmpty(),
        onlyWifi = prefs.getBoolean(KEY_ONLY_WIFI, false),
        hasKey = prefs.getString(KEY_CIPHER, null) != null,
        keyLast4 = prefs.getString(KEY_LAST4, null),
        inputPricePerM = prefs.getString(KEY_PRICE_IN, null)?.toDoubleOrNull() ?: 0.0,
        outputPricePerM = prefs.getString(KEY_PRICE_OUT, null)?.toDoubleOrNull() ?: 0.0,
    )

    private fun refresh() {
        _state.value = readState()
    }

    // ---------------------------------------------------------------- keystore

    private fun obtainKey(): SecretKey {
        val keyStore = KeyStore.getInstance(KEYSTORE).apply { load(null) }
        (keyStore.getEntry(ALIAS, null) as? KeyStore.SecretKeyEntry)?.secretKey?.let { return it }
        val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, KEYSTORE)
        generator.init(
            KeyGenParameterSpec.Builder(
                ALIAS,
                KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT,
            )
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build(),
        )
        return generator.generateKey()
    }

    private fun encrypt(plain: String): String {
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.ENCRYPT_MODE, obtainKey())
        val ciphertext = cipher.doFinal(plain.toByteArray(Charsets.UTF_8))
        val iv = cipher.iv
        val packed = ByteArray(1 + iv.size + ciphertext.size)
        packed[0] = iv.size.toByte()
        iv.copyInto(packed, destinationOffset = 1)
        ciphertext.copyInto(packed, destinationOffset = 1 + iv.size)
        return Base64.encodeToString(packed, Base64.NO_WRAP)
    }

    private fun decrypt(encoded: String): String {
        val packed = Base64.decode(encoded, Base64.NO_WRAP)
        require(packed.size > 1)
        val ivSize = packed[0].toInt() and 0xFF
        require(ivSize in 1..32 && packed.size > 1 + ivSize)
        val iv = packed.copyOfRange(1, 1 + ivSize)
        val ciphertext = packed.copyOfRange(1 + ivSize, packed.size)
        val cipher = Cipher.getInstance(TRANSFORMATION)
        cipher.init(Cipher.DECRYPT_MODE, obtainKey(), GCMParameterSpec(TAG_BITS, iv))
        return cipher.doFinal(ciphertext).toString(Charsets.UTF_8)
    }

    private companion object {
        const val PREFS = "cloud_config"
        const val KEY_MODE = "mode"
        const val KEY_ENDPOINT = "endpoint"
        const val KEY_MODEL = "model"
        const val KEY_ONLY_WIFI = "only_wifi"
        const val KEY_QUEUE_ALL = "queue_all"
        const val KEY_PRICE_IN = "price_in_per_m"
        const val KEY_PRICE_OUT = "price_out_per_m"
        const val KEY_CIPHER = "api_key_cipher"
        const val KEY_LAST4 = "api_key_last4"

        const val KEYSTORE = "AndroidKeyStore"
        const val ALIAS = "mediafilter_cloud_key"
        const val TRANSFORMATION = "AES/GCM/NoPadding"
        const val TAG_BITS = 128
    }
}

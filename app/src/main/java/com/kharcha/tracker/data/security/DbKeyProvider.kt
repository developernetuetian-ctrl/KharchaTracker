package com.kharcha.tracker.data.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import dagger.hilt.android.qualifiers.ApplicationContext
import java.security.KeyStore
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The SQLCipher passphrase is 32 random bytes, stored only in encrypted form
 * (AES-GCM, wrapping key lives in the Android Keystore and never leaves it).
 */
@Singleton
class DbKeyProvider @Inject constructor(@ApplicationContext context: Context) {
    private val prefs = context.getSharedPreferences("kharcha_keys", Context.MODE_PRIVATE)

    @Synchronized
    fun passphrase(): ByteArray {
        prefs.getString(PREF_WRAPPED, null)?.let { return unwrap(it) }
        val raw = ByteArray(32).also { SecureRandom().nextBytes(it) }
        prefs.edit().putString(PREF_WRAPPED, wrap(raw)).commit()
        return raw
    }

    private fun wrappingKey(): SecretKey {
        val ks = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (ks.getKey(ALIAS, null) as? SecretKey)?.let { return it }
        val gen = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
        gen.init(
            KeyGenParameterSpec.Builder(ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build()
        )
        return gen.generateKey()
    }

    private fun wrap(raw: ByteArray): String {
        val c = Cipher.getInstance(TRANSFORM).apply { init(Cipher.ENCRYPT_MODE, wrappingKey()) }
        return Base64.encodeToString(c.iv + c.doFinal(raw), Base64.NO_WRAP)
    }

    private fun unwrap(encoded: String): ByteArray {
        val all = Base64.decode(encoded, Base64.NO_WRAP)
        val c = Cipher.getInstance(TRANSFORM)
            .apply { init(Cipher.DECRYPT_MODE, wrappingKey(), GCMParameterSpec(128, all, 0, IV_LEN)) }
        return c.doFinal(all, IV_LEN, all.size - IV_LEN)
    }

    private companion object {
        const val ALIAS = "kharcha_db_wrap_key"
        const val PREF_WRAPPED = "db_pass_wrapped"
        const val TRANSFORM = "AES/GCM/NoPadding"
        const val IV_LEN = 12
    }
}

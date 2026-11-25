package com.anand.notes.security

import android.content.Context
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import java.security.KeyStore
import java.security.MessageDigest
import javax.crypto.KeyGenerator
import javax.crypto.Mac
import javax.crypto.SecretKey

/**
 * Stores only a keyed verifier for the four-digit PIN. The HMAC key is non-exportable
 * and held by Android Keystore; the PIN itself is never persisted.
 */
object PinLockManager {
    private const val PREFS = "my_notes_security"
    private const val SALT = "pin_salt"
    private const val VERIFIER = "pin_verifier"
    private const val KEY_ALIAS = "my_notes_pin_hmac_v1"
    private const val AUTO_LOCK = "auto_lock"
    private const val BLOCK_SCREENSHOTS = "block_screenshots"
    private const val DARK_THEME = "dark_theme"

    fun hasPin(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .contains(VERIFIER)

    fun setPin(context: Context, pin: String) {
        require(pin.matches(Regex("\\d{4}"))) { "PIN must contain exactly four digits." }
        val salt = ByteArray(16).also { java.security.SecureRandom().nextBytes(it) }
        val verifier = calculateVerifier(pin, salt)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        check(
            prefs.edit()
                .putString(SALT, Base64.encodeToString(salt, Base64.NO_WRAP))
                .putString(VERIFIER, Base64.encodeToString(verifier, Base64.NO_WRAP))
                .commit()
        ) { "Could not save the PIN settings." }
    }

    fun verify(context: Context, pin: String): Boolean {
        if (!pin.matches(Regex("\\d{4}"))) return false
        return try {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            val saltText = prefs.getString(SALT, null) ?: return false
            val savedText = prefs.getString(VERIFIER, null) ?: return false
            val salt = Base64.decode(saltText, Base64.NO_WRAP)
            val saved = Base64.decode(savedText, Base64.NO_WRAP)
            MessageDigest.isEqual(saved, calculateVerifier(pin, salt))
        } catch (_: Exception) {
            false
        }
    }

    fun clearPin(context: Context) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .remove(SALT).remove(VERIFIER).commit()
    }

    fun isAutoLockEnabled(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(AUTO_LOCK, true)

    fun setAutoLockEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(AUTO_LOCK, enabled).apply()
    }

    fun isDarkTheme(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(DARK_THEME, true)

    fun setDarkTheme(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(DARK_THEME, enabled).apply()
    }

    fun blocksScreenshots(context: Context): Boolean =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            .getBoolean(BLOCK_SCREENSHOTS, false)

    fun setBlockScreenshots(context: Context, enabled: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean(BLOCK_SCREENSHOTS, enabled).apply()
    }

    private fun calculateVerifier(pin: String, salt: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(getOrCreateKey())
        mac.update(salt)
        return mac.doFinal(pin.toByteArray(Charsets.UTF_8))
    }

    private fun getOrCreateKey(): SecretKey {
        val keyStore = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
        (keyStore.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }

        val generator = KeyGenerator.getInstance(
            KeyProperties.KEY_ALGORITHM_HMAC_SHA256,
            "AndroidKeyStore"
        )
        generator.init(
            KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_SIGN or KeyProperties.PURPOSE_VERIFY
            ).setDigests(KeyProperties.DIGEST_SHA256).build()
        )
        return generator.generateKey()
    }
}

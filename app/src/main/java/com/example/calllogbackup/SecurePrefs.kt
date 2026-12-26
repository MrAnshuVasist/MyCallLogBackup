package com.example.calllogbackup

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys

/**
 * Stores the Gmail App Password encrypted (Android Keystore-backed) instead of plaintext
 * SharedPreferences. Falls back to a private file only if the crypto layer is unavailable,
 * so the app keeps working on quirky devices.
 */
object SecurePrefs {
    private const val FILE = "secure_prefs"
    private const val KEY_APP_PASSWORD = "app_password"

    private fun prefs(c: Context): SharedPreferences = try {
        val masterKey = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
        EncryptedSharedPreferences.create(
            FILE,
            masterKey,
            c.applicationContext,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
        )
    } catch (e: Exception) {
        c.applicationContext.getSharedPreferences(FILE + "_fallback", Context.MODE_PRIVATE)
    }

    fun getAppPassword(c: Context): String = try {
        prefs(c).getString(KEY_APP_PASSWORD, "") ?: ""
    } catch (e: Exception) {
        ""
    }

    fun setAppPassword(c: Context, v: String) {
        try {
            prefs(c).edit().putString(KEY_APP_PASSWORD, v.trim()).apply()
        } catch (e: Exception) {
            // Keystore unavailable; keep the app usable even if we cannot persist securely.
        }
    }
}

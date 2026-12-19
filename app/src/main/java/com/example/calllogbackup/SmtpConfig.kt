package com.example.calllogbackup

import android.content.Context

/**
 * Resolves the three values needed to send mail. Values baked in at build time
 * (secrets.properties -> BuildConfig) win, so a pre-configured build needs no typing.
 * Otherwise the app falls back to what the user entered on screen (stored in Prefs).
 */
data class SmtpConfig(val senderEmail: String, val appPassword: String, val destination: String) {

    val isComplete: Boolean
        get() = senderEmail.isNotBlank() && appPassword.isNotBlank() && destination.isNotBlank()

    companion object {
        /** True when the build already ships sender credentials, so those fields are read-only. */
        fun senderBakedIn(): Boolean =
            BuildConfig.SENDER_EMAIL.isNotBlank() && BuildConfig.SENDER_APP_PASSWORD.isNotBlank()

        fun resolve(ctx: Context): SmtpConfig {
            val sender = BuildConfig.SENDER_EMAIL.ifBlank { Prefs.getSenderEmail(ctx) }
            val password = BuildConfig.SENDER_APP_PASSWORD.ifBlank { Prefs.getAppPassword(ctx) }
            val destination = Prefs.getEmail(ctx).ifBlank { BuildConfig.DEFAULT_DESTINATION }
            return SmtpConfig(sender.trim(), password.trim(), destination.trim())
        }
    }
}

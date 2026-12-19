package com.example.calllogbackup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import javax.mail.AuthenticationFailedException

sealed class SyncOutcome {
    data class Success(val count: Int) : SyncOutcome()
    data class Failure(val message: String) : SyncOutcome()
}

/** Shared by the WorkManager worker and the "Sync Now" button. Must run off the main thread. */
object SyncRunner {

    @Synchronized
    fun run(ctx: Context): SyncOutcome {
        val app = ctx.applicationContext
        val outcome = try {
            doSync(app)
        } catch (e: AuthenticationFailedException) {
            SyncOutcome.Failure(
                "Gmail rejected the sign-in. Check the sender address and that the App Password " +
                    "is correct and still active (create one at myaccount.google.com/apppasswords)."
            )
        } catch (e: Exception) {
            SyncOutcome.Failure(e.message ?: e.javaClass.simpleName)
        }

        when (outcome) {
            is SyncOutcome.Success ->
                Prefs.addLog(app, SyncLogEntry(System.currentTimeMillis(), outcome.count, true, "OK"))
            is SyncOutcome.Failure ->
                Prefs.addLog(app, SyncLogEntry(System.currentTimeMillis(), 0, false, outcome.message))
        }
        return outcome
    }

    private fun doSync(ctx: Context): SyncOutcome {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED
        ) return SyncOutcome.Failure("Call log permission not granted")

        val config = SmtpConfig.resolve(ctx)
        if (config.destination.isBlank()) return SyncOutcome.Failure("No destination email set")
        if (config.senderEmail.isBlank()) return SyncOutcome.Failure("No sender Gmail set")
        if (config.appPassword.isBlank()) return SyncOutcome.Failure("No Gmail App Password set")

        val since = Prefs.getLastSynced(ctx)
        val entries = CallLogReader.read(ctx, since)
        if (entries.isEmpty()) return SyncOutcome.Success(0)

        // UTF-8 BOM so Excel opens non-ASCII names correctly.
        val csv = "\uFEFF" + CallLogReader.toCsv(entries)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        SmtpSender.send(
            senderEmail = config.senderEmail,
            appPassword = config.appPassword,
            to = config.destination,
            subject = "Call log backup - ${entries.size} entries",
            body = "Attached: ${entries.size} call log entries backed up by My Call Log Backup.",
            attachmentName = "call_log_$stamp.csv",
            attachment = csv.toByteArray(Charsets.UTF_8)
        )
        Prefs.setLastSynced(ctx, entries.maxOf { it.dateMillis })
        return SyncOutcome.Success(entries.size)
    }
}

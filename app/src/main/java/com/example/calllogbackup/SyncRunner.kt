package com.example.calllogbackup

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import com.google.android.gms.auth.UserRecoverableAuthException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

sealed class SyncOutcome {
    data class Success(val count: Int, val cleanupWarning: String? = null) : SyncOutcome()
    data class Failure(val message: String) : SyncOutcome()
    /** Google needs the user to approve access once; launch [intent] from an Activity. */
    data class NeedsConsent(val intent: Intent?) : SyncOutcome()
}

/** Shared by the WorkManager worker and the "Sync Now" button. Must run off the main thread. */
object SyncRunner {

    @Synchronized
    fun run(ctx: Context): SyncOutcome {
        val app = ctx.applicationContext
        val outcome = try {
            doSync(app)
        } catch (e: UserRecoverableAuthException) {
            SyncOutcome.NeedsConsent(e.intent)
        } catch (e: Exception) {
            SyncOutcome.Failure(e.message ?: e.javaClass.simpleName)
        }

        when (outcome) {
            is SyncOutcome.Success ->
                Prefs.addLog(
                    app,
                    SyncLogEntry(
                        System.currentTimeMillis(),
                        outcome.count,
                        true,
                        outcome.cleanupWarning ?: "OK"
                    )
                )
            is SyncOutcome.Failure ->
                Prefs.addLog(app, SyncLogEntry(System.currentTimeMillis(), 0, false, outcome.message))
            is SyncOutcome.NeedsConsent ->
                Prefs.addLog(
                    app,
                    SyncLogEntry(System.currentTimeMillis(), 0, false, "Open the app and tap Sync Now to approve Google access")
                )
        }
        return outcome
    }

    private fun doSync(ctx: Context): SyncOutcome {
        if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.READ_CALL_LOG)
            != PackageManager.PERMISSION_GRANTED
        ) return SyncOutcome.Failure("Call log permission not granted")

        val to = Prefs.getEmail(ctx)
        if (to.isBlank()) return SyncOutcome.Failure("No destination email set")
        val account = Prefs.getAccount(ctx)
        if (account.isBlank()) return SyncOutcome.Failure("No Google account selected")

        val since = Prefs.getLastSynced(ctx)
        val entries = CallLogReader.read(ctx, since)
        if (entries.isEmpty()) return SyncOutcome.Success(0)

        // UTF-8 BOM so Excel opens non-ASCII names correctly.
        val csv = "\uFEFF" + CallLogReader.toCsv(entries)
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        val sendResult = GmailSender.send(
            ctx = ctx,
            accountName = account,
            to = to,
            subject = "Call log backup - ${entries.size} entries",
            body = "Attached: ${entries.size} call log entries backed up by My Call Log Backup.",
            attachmentName = "call_log_$stamp.csv",
            attachment = csv.toByteArray(Charsets.UTF_8)
        )
        // The message is already sent even if moving it to Trash failed; don't resend it.
        Prefs.setLastSynced(ctx, entries.maxOf { it.dateMillis })
        return SyncOutcome.Success(entries.size, sendResult.cleanupWarning)
    }
}

package com.example.calllogbackup

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import androidx.core.content.ContextCompat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
        } catch (e: Exception) {
            // SmtpException already carries Gmail's own reply text; others fall back to the class.
            SyncOutcome.Failure(e.message ?: e.javaClass.simpleName)
        }

        when (outcome) {
            is SyncOutcome.Success ->
                Prefs.addLog(app, SyncLogEntry(System.currentTimeMillis(), outcome.count, true, "OK"))
            is SyncOutcome.Failure -> {
                Prefs.addLog(app, SyncLogEntry(System.currentTimeMillis(), 0, false, outcome.message))
                Notifier.failure(app, outcome.message)
            }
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

        val rawCsv = CallLogReader.toCsv(entries)
        // UTF-8 BOM so Excel opens non-ASCII names correctly in the attachment.
        val csv = "\uFEFF" + rawCsv
        val stamp = SimpleDateFormat("yyyyMMdd_HHmm", Locale.US).format(Date())
        // Include the data inline in the body too, so it arrives even if a mail client hides the
        // attachment. Cap the inline rows so a big first sync does not produce a huge body; the
        // full data is always in the attachment.
        val maxInlineRows = 100
        val lines = rawCsv.split("\n")
        val inlineCsv = if (lines.size > maxInlineRows + 1) {
            lines.take(maxInlineRows + 1).joinToString("\n") +
                "\n...(${lines.size - 1 - maxInlineRows} more rows in the attached CSV)"
        } else {
            rawCsv
        }
        val body = buildString {
            append(entries.size).append(" call log entries backed up by My Call Log Backup.")
            append("\n\n")
            append(inlineCsv)
        }
        SmtpSender.send(
            senderEmail = config.senderEmail,
            appPassword = config.appPassword,
            to = config.destination,
            subject = "Call log backup - ${entries.size} entries",
            body = body,
            attachmentName = "call_log_$stamp.csv",
            attachment = csv.toByteArray(Charsets.UTF_8)
        )
        Prefs.setLastSynced(ctx, entries.maxOf { it.dateMillis })
        return SyncOutcome.Success(entries.size)
    }
}

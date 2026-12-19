package com.example.calllogbackup

import android.content.Context
import android.provider.CallLog
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CallEntry(
    val number: String,
    val name: String,
    val type: String,
    val durationSec: Long,
    val dateMillis: Long
)

object CallLogReader {

    /** Reads calls newer than [sinceMillis], oldest first. Requires READ_CALL_LOG. */
    fun read(ctx: Context, sinceMillis: Long): List<CallEntry> {
        val projection = arrayOf(
            CallLog.Calls.NUMBER,
            CallLog.Calls.CACHED_NAME,
            CallLog.Calls.TYPE,
            CallLog.Calls.DURATION,
            CallLog.Calls.DATE
        )
        val result = ArrayList<CallEntry>()
        ctx.contentResolver.query(
            CallLog.Calls.CONTENT_URI,
            projection,
            "${CallLog.Calls.DATE} > ?",
            arrayOf(sinceMillis.toString()),
            "${CallLog.Calls.DATE} ASC"
        )?.use { c ->
            val iNum = c.getColumnIndexOrThrow(CallLog.Calls.NUMBER)
            val iName = c.getColumnIndexOrThrow(CallLog.Calls.CACHED_NAME)
            val iType = c.getColumnIndexOrThrow(CallLog.Calls.TYPE)
            val iDur = c.getColumnIndexOrThrow(CallLog.Calls.DURATION)
            val iDate = c.getColumnIndexOrThrow(CallLog.Calls.DATE)
            while (c.moveToNext()) {
                result.add(
                    CallEntry(
                        number = c.getString(iNum) ?: "",
                        name = c.getString(iName) ?: "",
                        type = typeLabel(c.getInt(iType)),
                        durationSec = c.getLong(iDur),
                        dateMillis = c.getLong(iDate)
                    )
                )
            }
        }
        return result
    }

    private fun typeLabel(t: Int) = when (t) {
        CallLog.Calls.INCOMING_TYPE -> "Incoming"
        CallLog.Calls.OUTGOING_TYPE -> "Outgoing"
        CallLog.Calls.MISSED_TYPE -> "Missed"
        CallLog.Calls.VOICEMAIL_TYPE -> "Voicemail"
        CallLog.Calls.REJECTED_TYPE -> "Rejected"
        CallLog.Calls.BLOCKED_TYPE -> "Blocked"
        CallLog.Calls.ANSWERED_EXTERNALLY_TYPE -> "Answered externally"
        else -> "Other"
    }

    /** Builds the CSV text (UTF-8 BOM added by the caller when encoding). */
    fun toCsv(entries: List<CallEntry>): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss", Locale.US)
        val sb = StringBuilder("Date,Number,Name,Type,Duration (sec)\r\n")
        for (e in entries) {
            sb.append(csv(fmt.format(Date(e.dateMillis)))).append(',')
                .append(csv(e.number)).append(',')
                .append(csv(safeText(e.name))).append(',')
                .append(csv(e.type)).append(',')
                .append(e.durationSec).append("\r\n")
        }
        return sb.toString()
    }

    private fun csv(s: String) = "\"" + s.replace("\"", "\"\"") + "\""

    /** Prevents spreadsheet formula injection from contact names. */
    private fun safeText(s: String) =
        if (s.isNotEmpty() && s[0] in "=+-@") "'$s" else s
}

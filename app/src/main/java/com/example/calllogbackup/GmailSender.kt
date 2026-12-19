package com.example.calllogbackup

import android.accounts.Account
import android.content.Context
import android.util.Base64
import com.google.android.gms.auth.GoogleAuthUtil
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Sends mail through the Gmail API using the Google account already signed in on this phone.
 * No password is ever entered or stored; the token comes from Google Play services.
 */
object GmailSender {
    const val SCOPE =
        "oauth2:https://www.googleapis.com/auth/gmail.send https://www.googleapis.com/auth/gmail.modify"
    private const val ENDPOINT = "https://gmail.googleapis.com/gmail/v1/users/me/messages/send"
    private const val MESSAGES_ENDPOINT = "https://gmail.googleapis.com/gmail/v1/users/me/messages"

    data class SendResult(val cleanupWarning: String? = null)

    /** Returns a short access token. May throw UserRecoverableAuthException (needs consent UI). */
    fun getToken(ctx: Context, accountName: String): String =
        GoogleAuthUtil.getToken(ctx, Account(accountName, "com.google"), SCOPE)

    fun send(
        ctx: Context,
        accountName: String,
        to: String,
        subject: String,
        body: String,
        attachmentName: String,
        attachment: ByteArray
    ): SendResult {
        val token = getToken(ctx, accountName)
        val raw = Base64.encodeToString(
            buildMime(to, subject, body, attachmentName, attachment),
            Base64.URL_SAFE or Base64.NO_WRAP
        )
        val payload = JSONObject().put("raw", raw).toString().toByteArray(Charsets.UTF_8)

        val conn = URL(ENDPOINT).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "POST"
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.doOutput = true
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            conn.outputStream.use { it.write(payload) }

            val code = conn.responseCode
            if (code == 401) {
                // Stale token: drop it so the next attempt fetches a fresh one.
                GoogleAuthUtil.clearToken(ctx, token)
                throw IllegalStateException("Auth token expired, will retry next sync")
            }
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.readText()?.take(300) ?: ""
                throw IllegalStateException("Gmail API error $code $err")
            }
            val messageId = JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
                .optString("id")
            if (messageId.isBlank()) {
                return SendResult("Gmail sent the backup but did not return its message ID.")
            }
            return try {
                gmailRequest(token, "POST", "$MESSAGES_ENDPOINT/$messageId/trash")
                SendResult()
            } catch (e: Exception) {
                SendResult(e.message ?: "Gmail could not move the backup email to Trash.")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Moves only this app's sent backup messages to Trash. */
    fun trashAppSentMessages(ctx: Context, accountName: String): Int {
        val token = getToken(ctx, accountName)
        val query = URLEncoder.encode(
            "in:sent subject:\"Call log backup\" \"backed up by My Call Log Backup\"",
            "UTF-8"
        )
        val messageIds = mutableListOf<String>()
        var pageToken: String? = null

        do {
            val pageUrl = buildString {
                append("$MESSAGES_ENDPOINT?q=$query&maxResults=500")
                pageToken?.let {
                    append("&pageToken=").append(URLEncoder.encode(it, "UTF-8"))
                }
            }
            val page = gmailRequest(token, "GET", pageUrl)
            val messages = page.optJSONArray("messages")
            if (messages != null) {
                for (i in 0 until messages.length()) {
                    messages.getJSONObject(i).optString("id")
                        .takeIf { it.isNotBlank() }
                        ?.let(messageIds::add)
                }
            }
            pageToken = page.optString("nextPageToken").takeIf { it.isNotBlank() }
        } while (pageToken != null)

        var trashedCount = 0
        try {
            messageIds.forEach { id ->
                gmailRequest(token, "POST", "$MESSAGES_ENDPOINT/$id/trash")
                trashedCount++
            }
        } catch (e: Exception) {
            throw IllegalStateException(
                "Could not move all app emails to Trash ($trashedCount of ${messageIds.size} moved): ${e.message}",
                e
            )
        }
        return trashedCount
    }

    private fun gmailRequest(token: String, method: String, url: String): JSONObject {
        val conn = URL(url).openConnection() as HttpURLConnection
        try {
            conn.requestMethod = method
            conn.connectTimeout = 20_000
            conn.readTimeout = 60_000
            conn.setRequestProperty("Authorization", "Bearer $token")
            conn.setRequestProperty("Content-Type", "application/json; charset=UTF-8")
            if (method == "POST") conn.doOutput = true

            val code = conn.responseCode
            if (code !in 200..299) {
                val err = conn.errorStream?.bufferedReader()?.readText()?.take(300) ?: ""
                throw IllegalStateException("Gmail API error $code $err")
            }
            return JSONObject(conn.inputStream.bufferedReader().use { it.readText() })
        } finally {
            conn.disconnect()
        }
    }

    private fun buildMime(
        to: String,
        subject: String,
        body: String,
        attachmentName: String,
        attachment: ByteArray
    ): ByteArray {
        val boundary = "----=_CallLogBackup_" + System.currentTimeMillis()
        val b64 = { data: ByteArray -> Base64.encodeToString(data, Base64.CRLF) }
        val encSubject = "=?UTF-8?B?" +
            Base64.encodeToString(subject.toByteArray(Charsets.UTF_8), Base64.NO_WRAP) + "?="

        val sb = StringBuilder()
        sb.append("To: ").append(to).append("\r\n")
        sb.append("Subject: ").append(encSubject).append("\r\n")
        sb.append("MIME-Version: 1.0\r\n")
        sb.append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append("\"\r\n\r\n")

        sb.append("--").append(boundary).append("\r\n")
        sb.append("Content-Type: text/plain; charset=UTF-8\r\n")
        sb.append("Content-Transfer-Encoding: base64\r\n\r\n")
        sb.append(b64(body.toByteArray(Charsets.UTF_8))).append("\r\n")

        sb.append("--").append(boundary).append("\r\n")
        sb.append("Content-Type: text/csv; charset=UTF-8; name=\"").append(attachmentName).append("\"\r\n")
        sb.append("Content-Disposition: attachment; filename=\"").append(attachmentName).append("\"\r\n")
        sb.append("Content-Transfer-Encoding: base64\r\n\r\n")
        sb.append(b64(attachment)).append("\r\n")

        sb.append("--").append(boundary).append("--\r\n")
        return sb.toString().toByteArray(Charsets.US_ASCII)
    }
}

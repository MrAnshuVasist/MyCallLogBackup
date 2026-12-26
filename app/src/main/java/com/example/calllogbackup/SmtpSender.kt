package com.example.calllogbackup

import android.util.Base64
import java.io.BufferedReader
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.Socket
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

/** Raised when the SMTP server rejects a step; the message carries the server's own reply. */
class SmtpException(message: String) : IOException(message)

/**
 * Minimal SMTP client that sends the backup over Gmail using an App Password.
 * It talks the protocol directly (EHLO -> STARTTLS -> AUTH LOGIN -> DATA), so there is no
 * JavaMail / javax.activation content-handler dependency to misbehave on Android, and any
 * failure surfaces Gmail's exact response text. Must be called off the main thread.
 */
object SmtpSender {

    private const val HOST = "smtp.gmail.com"
    private const val PORT = 587
    private const val CRLF = "\r\n"

    fun send(
        senderEmail: String,
        appPassword: String,
        to: String,
        subject: String,
        body: String,
        attachmentName: String,
        attachment: ByteArray
    ) {
        // Gmail App Passwords are displayed with spaces; SMTP needs them removed.
        val password = appPassword.replace(" ", "")
        val mime = buildMime(senderEmail, to, subject, body, attachmentName, attachment)

        val plain = Socket()
        plain.connect(InetSocketAddress(HOST, PORT), 20_000)
        plain.soTimeout = 60_000
        try {
            var reader = BufferedReader(InputStreamReader(plain.getInputStream(), Charsets.US_ASCII))
            var out: OutputStream = plain.getOutputStream()

            expect(reader, 220)                       // server greeting
            command(out, reader, "EHLO localhost", 250)
            command(out, reader, "STARTTLS", 220)

            // Upgrade the existing socket to TLS and keep talking on it.
            val tls = (SSLSocketFactory.getDefault() as SSLSocketFactory)
                .createSocket(plain, HOST, PORT, true) as SSLSocket
            tls.soTimeout = 60_000
            tls.startHandshake()
            reader = BufferedReader(InputStreamReader(tls.getInputStream(), Charsets.US_ASCII))
            out = tls.getOutputStream()

            command(out, reader, "EHLO localhost", 250)

            // AUTH LOGIN: base64 username, then base64 password.
            command(out, reader, "AUTH LOGIN", 334)
            command(out, reader, b64(senderEmail), 334)
            command(out, reader, b64(password), 235)

            command(out, reader, "MAIL FROM:<$senderEmail>", 250)
            command(out, reader, "RCPT TO:<$to>", 250)
            command(out, reader, "DATA", 354)

            // Dot-stuff any line that begins with '.', then end with <CRLF>.<CRLF>.
            val safeBody = mime.replace("$CRLF.", "$CRLF..")
            write(out, safeBody + CRLF + "." + CRLF)
            expect(reader, 250)

            runCatching { command(out, reader, "QUIT", 221) }
            tls.close()
        } finally {
            if (!plain.isClosed) plain.close()
        }
    }

    private fun b64(s: String): String =
        Base64.encodeToString(s.toByteArray(Charsets.UTF_8), Base64.NO_WRAP)

    private fun write(out: OutputStream, text: String) {
        out.write(text.toByteArray(Charsets.US_ASCII))
        out.flush()
    }

    /** Sends one command line and checks the reply code. */
    private fun command(out: OutputStream, reader: BufferedReader, line: String, expected: Int) {
        write(out, line + CRLF)
        expect(reader, expected)
    }

    /** Reads a (possibly multi-line) SMTP reply and verifies its code. */
    private fun expect(reader: BufferedReader, expected: Int) {
        val lines = StringBuilder()
        var code = -1
        while (true) {
            val line = reader.readLine()
                ?: throw SmtpException("Mail server closed the connection unexpectedly.")
            lines.append(line).append('\n')
            if (line.length >= 3) code = line.substring(0, 3).toIntOrNull() ?: code
            // A continuation line has '-' as the 4th char; a space means this is the last line.
            if (line.length < 4 || line[3] != '-') break
        }
        if (code != expected) {
            throw SmtpException(hint(code, lines.toString().trim()))
        }
    }

    private fun hint(code: Int, reply: String): String = when (code) {
        535 -> "Gmail rejected the login (535). Use a 16-character App Password from " +
            "myaccount.google.com/apppasswords (2-Step Verification must be on), not your normal " +
            "password. Server said: $reply"
        534 -> "Gmail needs an App Password for this account (534). Create one at " +
            "myaccount.google.com/apppasswords. Server said: $reply"
        else -> "Mail server error $code: $reply"
    }

    private fun buildMime(
        from: String,
        to: String,
        subject: String,
        body: String,
        attachmentName: String,
        attachment: ByteArray
    ): String {
        val boundary = "----=_CallLogBackup_" + System.currentTimeMillis()
        val encSubject = "=?UTF-8?B?" +
            Base64.encodeToString(subject.toByteArray(Charsets.UTF_8), Base64.NO_WRAP) + "?="
        val bodyB64 = Base64.encodeToString(body.toByteArray(Charsets.UTF_8), Base64.CRLF).trim()
        val fileB64 = Base64.encodeToString(attachment, Base64.CRLF).trim()

        return buildString {
            append("From: ").append(from).append(CRLF)
            append("To: ").append(to).append(CRLF)
            append("Subject: ").append(encSubject).append(CRLF)
            append("MIME-Version: 1.0").append(CRLF)
            append("Content-Type: multipart/mixed; boundary=\"").append(boundary).append("\"").append(CRLF)
            append(CRLF)

            append("--").append(boundary).append(CRLF)
            append("Content-Type: text/plain; charset=UTF-8").append(CRLF)
            append("Content-Transfer-Encoding: base64").append(CRLF).append(CRLF)
            append(bodyB64).append(CRLF)

            append("--").append(boundary).append(CRLF)
            append("Content-Type: text/csv; charset=UTF-8; name=\"").append(attachmentName).append("\"").append(CRLF)
            append("Content-Disposition: attachment; filename=\"").append(attachmentName).append("\"").append(CRLF)
            append("Content-Transfer-Encoding: base64").append(CRLF).append(CRLF)
            append(fileB64).append(CRLF)

            append("--").append(boundary).append("--").append(CRLF)
        }
    }
}

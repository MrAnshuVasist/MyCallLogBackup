package com.example.calllogbackup

import java.util.Properties
import javax.activation.DataHandler
import javax.mail.Authenticator
import javax.mail.Message
import javax.mail.PasswordAuthentication
import javax.mail.Session
import javax.mail.Transport
import javax.mail.internet.InternetAddress
import javax.mail.internet.MimeBodyPart
import javax.mail.internet.MimeMessage
import javax.mail.internet.MimeMultipart
import javax.mail.util.ByteArrayDataSource

/**
 * Sends the backup as a plain SMTP email using a Gmail App Password.
 * No Google Cloud Console, OAuth client, or SHA-1 registration is involved, so it can never
 * fail with UnregisteredOnApiConsole. Must be called off the main thread.
 */
object SmtpSender {

    private const val HOST = "smtp.gmail.com"
    private const val PORT = "587"

    fun send(
        senderEmail: String,
        appPassword: String,
        to: String,
        subject: String,
        body: String,
        attachmentName: String,
        attachment: ByteArray
    ) {
        val props = Properties().apply {
            put("mail.smtp.auth", "true")
            put("mail.smtp.starttls.enable", "true")
            put("mail.smtp.host", HOST)
            put("mail.smtp.port", PORT)
            put("mail.smtp.connectiontimeout", "20000")
            put("mail.smtp.timeout", "60000")
            put("mail.smtp.writetimeout", "60000")
        }

        // Gmail App Passwords are shown with spaces for readability; SMTP wants them removed.
        val cleanPassword = appPassword.replace(" ", "")

        val session = Session.getInstance(props, object : Authenticator() {
            override fun getPasswordAuthentication() =
                PasswordAuthentication(senderEmail, cleanPassword)
        })

        val textPart = MimeBodyPart().apply { setText(body, "UTF-8") }
        val filePart = MimeBodyPart().apply {
            val source = ByteArrayDataSource(attachment, "text/csv; charset=UTF-8")
            dataHandler = DataHandler(source)
            fileName = attachmentName
        }

        val message = MimeMessage(session).apply {
            setFrom(InternetAddress(senderEmail))
            setRecipients(Message.RecipientType.TO, InternetAddress.parse(to))
            setSubject(subject, "UTF-8")
            setContent(MimeMultipart().apply {
                addBodyPart(textPart)
                addBodyPart(filePart)
            })
        }

        Transport.send(message)
    }
}

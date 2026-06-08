package com.example

import jakarta.mail.Authenticator
import jakarta.mail.Message
import jakarta.mail.PasswordAuthentication
import jakarta.mail.Session
import jakarta.mail.Transport
import jakarta.mail.internet.InternetAddress
import jakarta.mail.internet.MimeMessage
import org.slf4j.LoggerFactory
import java.util.Properties

/**
 * Simple SMTP mailer. Reads config from environment variables:
 *
 *   SMTP_HOST  — hostname (default: 127.0.0.1)
 *   SMTP_PORT  — port (default: 1025)
 *   SMTP_USER  — username (omit for unauthenticated, e.g. local Mailpit)
 *   SMTP_PASS  — password / API key (omit for unauthenticated)
 *   SMTP_FROM  — from address (default: noreply@viaaccess.dev)
 *
 * Local dev:  SMTP_HOST=127.0.0.1, SMTP_PORT=1025 → Mailpit, no auth
 * Production: SMTP_HOST=smtp.resend.com, SMTP_PORT=587, SMTP_USER=resend, SMTP_PASS=<api-key>
 */
object SmtpMailer {
    private val log = LoggerFactory.getLogger(SmtpMailer::class.java)

    private val host = System.getenv("SMTP_HOST") ?: "127.0.0.1"
    private val port = System.getenv("SMTP_PORT") ?: "1025"
    private val user = System.getenv("SMTP_USER")
    private val pass = System.getenv("SMTP_PASS")
    val from = System.getenv("SMTP_FROM") ?: "noreply@viaaccess.dev"

    private val session: Session by lazy {
        val props = Properties().apply {
            put("mail.smtp.host", host)
            put("mail.smtp.port", port)
            if (user != null) {
                put("mail.smtp.auth", "true")
                put("mail.smtp.starttls.enable", "true")
                put("mail.smtp.ssl.protocols", "TLSv1.2")
            }
        }
        if (user != null && pass != null) {
            Session.getInstance(props, object : Authenticator() {
                override fun getPasswordAuthentication() = PasswordAuthentication(user, pass)
            })
        } else {
            Session.getInstance(props)
        }
    }

    fun send(to: String, subject: String, body: String) {
        try {
            val msg = MimeMessage(session)
            msg.setFrom(InternetAddress(from, "ViaAccess"))
            msg.addRecipient(Message.RecipientType.TO, InternetAddress(to))
            msg.setSubject(subject)
            msg.setText(body)
            Transport.send(msg)
            log.info("Email sent to $to: $subject")
        } catch (e: Exception) {
            log.warn("Failed to send email to $to: ${e.message}")
        }
    }
}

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
 * Local dev:  SMTP_HOST=127.0.0.1, SMTP_PORT=1025 → Mailpit, no auth (plain SMTP)
 * Production: SMTP_HOST=smtp.resend.com, SMTP_PORT=465, SMTP_USER=resend, SMTP_PASS=<api-key> (SMTPS/implicit SSL)
 */
object SmtpMailer {
    private val log = LoggerFactory.getLogger(SmtpMailer::class.java)

    // All config is read inside send() so that CRaC checkpoints don't freeze
    // build-time values. Render injects SMTP_HOST/PORT/USER/PASS at container
    // start, after restore — reading here would capture the wrong (or absent) values.
    fun send(to: String, subject: String, body: String) {
        val host = System.getenv("SMTP_HOST") ?: return  // no SMTP configured — skip silently
        val port = System.getenv("SMTP_PORT") ?: "1025"
        val user = System.getenv("SMTP_USER")
        val pass = System.getenv("SMTP_PASS")
        val from = System.getenv("SMTP_FROM") ?: "noreply@gateloom.dev"

        try {
            val props = Properties().apply {
                put("mail.smtps.host", host)
                put("mail.smtps.port", port)
                put("mail.smtps.connectiontimeout", "10000")
                put("mail.smtps.timeout", "10000")
                put("mail.smtps.writetimeout", "10000")
                put("mail.transport.protocol", "smtps")
                if (user != null) {
                    put("mail.smtps.auth", "true")
                    put("mail.smtps.ssl.protocols", "TLSv1.2")
                }
            }
            val session = if (user != null && pass != null) {
                Session.getInstance(props, object : Authenticator() {
                    override fun getPasswordAuthentication() = PasswordAuthentication(user, pass)
                })
            } else {
                Session.getInstance(props)
            }
            val msg = MimeMessage(session)
            msg.setFrom(InternetAddress(from, "Gateloom"))
            msg.addRecipient(Message.RecipientType.TO, InternetAddress(to))
            msg.setSubject(subject)
            msg.setText(body)
            if (user != null && pass != null) {
                session.getTransport("smtps").use { t ->
                    t.connect(host, port.toInt(), user, pass)
                    t.sendMessage(msg, msg.allRecipients)
                }
            } else {
                Transport.send(msg)
            }
            log.info("Email sent to $to: $subject")
        } catch (e: Exception) {
            log.warn("Failed to send email to $to: ${e.message}")
        }
    }
}

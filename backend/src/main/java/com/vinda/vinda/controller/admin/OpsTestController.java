package com.vinda.vinda.controller.admin;

import com.vinda.vinda.config.SecurityRoles;
import io.sentry.Sentry;
import io.sentry.SentryLevel;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.http.ResponseEntity;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;

/**
 * Temporary ops verification endpoints for OPS_READINESS_BATCH_2026-04-25.
 *
 * <p>Two operational sanity checks the orchestrator cannot run autonomously
 * (they require AI-external observation: a mailbox + the Sentry dashboard).
 * Both endpoints are admin-gated and produce a structured response so the
 * caller can correlate the trigger time with the downstream confirmation.
 *
 * <p>Why a temp controller and not the existing EmailNotificationService API:
 * adding a public "send arbitrary email" method would widen the production
 * surface for a debug use-case. Keeping the wiring local + admin-gated is
 * safer and easier to remove post-validation.
 *
 * <p>Removal: drop this file once OPS readiness gate is signed off (post 2026-04-25).
 */
/*
 * F4-05 (2026-05-06): @Profile("!prod") at class level — defense-in-depth so this
 * temp ops controller cannot be reached in production even if @PreAuthorize is
 * accidentally weakened. Endpoints send arbitrary email + Sentry events; in prod
 * they have no business existing. Class is bean-loaded only in dev/staging.
 */
@Slf4j
@RestController
@RequestMapping("/api/admin/ops")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_ADMIN)
@Profile("!prod")
public class OpsTestController {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.from:}")
    private String mailFrom;

    @Value("${sentry.dsn:}")
    private String sentryDsn;

    /**
     * Sends a test email via the production Resend SMTP pipeline.
     *
     * <p>Used to verify deliverability end-to-end (compose -> Resend -> inbox).
     * The orchestrator can confirm the SMTP send returned without throwing,
     * but cannot observe inbox arrival -- the CEO must check the recipient
     * mailbox to close the loop.
     */
    @PostMapping("/test-email")
    public ResponseEntity<Map<String, Object>> testEmail(@Valid @RequestBody TestEmailRequest req) {
        Map<String, Object> resp = new HashMap<>();
        String triggeredAt = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        resp.put("triggeredAt", triggeredAt);
        resp.put("to", req.getTo());
        resp.put("from", mailFrom);

        if (mailFrom == null || mailFrom.isBlank()) {
            resp.put("status", "error");
            resp.put("message", "MAIL_FROM not configured on server");
            log.warn("[OpsTest][Email] Aborted -- MAIL_FROM not set");
            return ResponseEntity.status(503).body(resp);
        }

        String subject = req.getSubject() != null && !req.getSubject().isBlank()
                ? req.getSubject()
                : "VINDA OPS Test " + triggeredAt;

        try {
            MimeMessage message = mailSender.createMimeMessage();
            // Multipart=true so we send text/plain + text/html alternatives -- mirrors
            // EmailNotificationServiceImpl.sendMimeMessageWithFrom (R-EMAIL-01) so the
            // deliverability test exercises the same MIME shape as production traffic.
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");
            helper.setFrom(new InternetAddress(mailFrom, "VINDA", "UTF-8"));
            helper.setReplyTo("support@vinda.app");
            helper.setTo(req.getTo());
            helper.setSubject(subject);

            String plain = "VINDA ops deliverability test\n\nTriggered at: " + triggeredAt
                    + "\nFrom: " + mailFrom
                    + "\nTo: " + req.getTo()
                    + "\n\nIf you can read this, Resend delivered successfully.";
            String html = "<p><strong>VINDA ops deliverability test</strong></p>"
                    + "<ul>"
                    + "<li>Triggered at: " + triggeredAt + "</li>"
                    + "<li>From: " + mailFrom + "</li>"
                    + "<li>To: " + req.getTo() + "</li>"
                    + "</ul>"
                    + "<p>If you can read this, Resend delivered successfully.</p>";
            helper.setText(plain, html);

            mailSender.send(message);

            log.info("[OpsTest][Email] Sent to={} subject='{}' triggeredAt={}",
                    req.getTo(), subject, triggeredAt);
            resp.put("status", "ok");
            resp.put("subject", subject);
            resp.put("message", "Email accepted by SMTP server. Verify mailbox arrival to close the loop.");
            return ResponseEntity.ok(resp);
        } catch (Exception e) {
            log.error("[OpsTest][Email] FAILED to={} reason={}", req.getTo(), e.getMessage(), e);
            // Surface the SMTP error to the operator -- in production this would leak
            // server detail, but admin-only access + temp endpoint makes this acceptable
            // for an ops smoke check.
            resp.put("status", "error");
            resp.put("message", "SMTP send failed: " + e.getMessage());
            return ResponseEntity.status(500).body(resp);
        }
    }

    /**
     * Captures a synthetic Sentry message + exception to verify ingestion.
     *
     * <p>Issues both a {@code captureMessage} (info-level) and a
     * {@code captureException} (synthetic RuntimeException) so the CEO can
     * confirm both code paths show up on the Sentry dashboard. Sentry's
     * default discard behaviour when DSN is empty is logged as a warning.
     */
    @PostMapping("/test-sentry")
    public ResponseEntity<Map<String, Object>> testSentry() {
        Map<String, Object> resp = new HashMap<>();
        String triggeredAt = LocalDateTime.now().format(DateTimeFormatter.ISO_LOCAL_DATE_TIME);
        resp.put("triggeredAt", triggeredAt);

        boolean dsnConfigured = sentryDsn != null && !sentryDsn.isBlank();
        resp.put("dsnConfigured", dsnConfigured);

        if (!dsnConfigured) {
            // Sentry SDK silently no-ops when DSN is empty -- callers would see false
            // success without this explicit branch. Fail loud so the CEO knows the
            // dashboard will not receive anything.
            resp.put("status", "warning");
            resp.put("message", "SENTRY_DSN not configured -- captureMessage call will silently no-op");
            log.warn("[OpsTest][Sentry] DSN not configured, no event will be sent");
            return ResponseEntity.status(503).body(resp);
        }

        String message = "VINDA OPS readiness test " + triggeredAt;
        try {
            // Two events to validate both ingestion paths (logs + errors panel)
            Sentry.captureMessage(message, SentryLevel.INFO);
            Sentry.captureException(new RuntimeException("VINDA OPS synthetic exception " + triggeredAt));
            log.info("[OpsTest][Sentry] Captured message + exception triggeredAt={}", triggeredAt);
            resp.put("status", "ok");
            resp.put("message", message);
            resp.put("note", "Two events sent (info message + synthetic exception). "
                    + "Verify both appear in Sentry dashboard within ~60s.");
            return ResponseEntity.ok(resp);
        } catch (Exception e) {
            log.error("[OpsTest][Sentry] capture failed: {}", e.getMessage(), e);
            resp.put("status", "error");
            resp.put("message", "Sentry capture failed: " + e.getMessage());
            return ResponseEntity.status(500).body(resp);
        }
    }

    /** Request body for {@link #testEmail(TestEmailRequest)}. */
    @Data
    public static class TestEmailRequest {
        @NotBlank
        @Email
        private String to;

        // Optional -- defaults to "VINDA OPS Test <timestamp>" if omitted.
        private String subject;
    }
}

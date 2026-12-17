package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.AppointmentActor;
import java.math.BigDecimal;
import com.vinda.vinda.service.extractor.ParticipantExtractor;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.notification.template.AppointmentCancelledEmailTemplate;
import com.vinda.vinda.service.notification.template.AppointmentCreatedEmailTemplate;
import com.vinda.vinda.service.notification.template.AppointmentReminderEmailTemplate;
import com.vinda.vinda.service.notification.template.AppointmentRescheduledEmailTemplate;
import com.vinda.vinda.service.notification.template.BaseEmailLayout;
import com.vinda.vinda.service.notification.template.ManualBookingTentativeEmailTemplate;
import com.vinda.vinda.service.notification.template.ConsumerLinkConfirmationEmailTemplate;
import com.vinda.vinda.service.notification.template.ConsumerPermissionGrantedEmailTemplate;
import com.vinda.vinda.service.notification.template.ConsumerPermissionRevokedEmailTemplate;
import com.vinda.vinda.service.notification.template.ConsumerRevocationNoticeEmailTemplate;
import com.vinda.vinda.service.notification.template.ConsumerWelcomeEmailTemplate;
import com.vinda.vinda.service.notification.template.OwnerWelcomeEmailTemplate;
import com.vinda.vinda.service.notification.template.DepositPaymentSuccessEmailTemplate;
import com.vinda.vinda.service.notification.template.EmailTemplate;
import com.vinda.vinda.service.notification.template.HtmlToPlainTextUtil;
import com.vinda.vinda.service.notification.template.RemainingPaymentFailedClientEmailTemplate;
import com.vinda.vinda.service.notification.template.RemainingPaymentFailedOwnerEmailTemplate;
import com.vinda.vinda.service.notification.template.RemainingPaymentSuccessEmailTemplate;
import com.vinda.vinda.service.notification.template.ProfessionalInvitationEmailTemplate;
import com.vinda.vinda.service.notification.template.TrialReminder7DEmailTemplate;
import com.vinda.vinda.service.notification.template.TrialReminder3DEmailTemplate;
import com.vinda.vinda.service.notification.template.TrialReminder1DEmailTemplate;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

/**
 * Email notification service for appointment lifecycle events and billing notifications.
 *
 * All emails are sent as HTML using the shared BaseEmailLayout.
 * Failures are logged but not propagated — email must never block
 * the main appointment or scheduler flow.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmailNotificationServiceImpl implements EmailNotificationService {

    private final JavaMailSender mailSender;
    private final AppointmentCreatedEmailTemplate    createdTemplate;
    private final AppointmentRescheduledEmailTemplate rescheduledTemplate;
    private final AppointmentCancelledEmailTemplate  cancelledTemplate;
    private final AppointmentReminderEmailTemplate   reminderTemplate;
    // CM1 Bug F1 (2026-05-23): template separado para PENDING manual — NO dice "confirmado".
    private final ManualBookingTentativeEmailTemplate manualBookingTentativeTemplate;
    private final ParticipantExtractor participantExtractor;

    // Owner lifecycle templates — injected via @RequiredArgsConstructor
    private final OwnerWelcomeEmailTemplate                ownerWelcomeTemplate;

    // Consumer lifecycle templates — injected via @RequiredArgsConstructor
    private final ConsumerWelcomeEmailTemplate             consumerWelcomeTemplate;
    private final ConsumerPermissionGrantedEmailTemplate   consumerPermissionGrantedTemplate;
    private final ConsumerPermissionRevokedEmailTemplate   consumerPermissionRevokedTemplate;
    private final ConsumerRevocationNoticeEmailTemplate    consumerRevocationNoticeTemplate;
    private final ConsumerLinkConfirmationEmailTemplate    consumerLinkConfirmationTemplate;

    // Caso B — professional invitation to users without a VINDA account
    private final ProfessionalInvitationEmailTemplate professionalInvitationEmailTemplate;

    // Trial reminder templates — dedicated classes per reminder day (2026-04-21)
    private final TrialReminder7DEmailTemplate trialReminder7DTemplate;
    private final TrialReminder3DEmailTemplate trialReminder3DTemplate;
    private final TrialReminder1DEmailTemplate trialReminder1DTemplate;

    // LF-3 payment notification templates (2026-04-28) — V1.0 EMAIL ONLY, no WhatsApp
    private final DepositPaymentSuccessEmailTemplate       depositPaymentSuccessTemplate;
    private final RemainingPaymentSuccessEmailTemplate     remainingPaymentSuccessTemplate;
    private final RemainingPaymentFailedClientEmailTemplate remainingPaymentFailedClientTemplate;
    private final RemainingPaymentFailedOwnerEmailTemplate  remainingPaymentFailedOwnerTemplate;

    @Value("${spring.mail.from:}")
    private String mailFrom;

    @Value("${spring.mail.host:}")
    private String mailHost;

    /**
     * Billing sender address override for trial/subscription emails.
     * Separate from the appointment mailFrom (noreply@vinda.app) to allow owners
     * to reply to billing questions directly. CEO will create billing@vinda.app in
     * Resend/DNS post-launch; until then sends will bounce (accepted, D3 2026-04-19).
     */
    private static final String BILLING_FROM = "billing@vinda.app";

    /**
     * PV-12: Log email configuration status at startup for production diagnostics.
     */
    @jakarta.annotation.PostConstruct
    void logEmailConfig() {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("===== EMAIL DISABLED: MAIL_FROM not configured. Set MAIL_FROM env var to enable appointment emails. =====");
        } else {
            log.info("===== EMAIL ENABLED: from={}, host={} =====", mailFrom, mailHost);
        }
    }

    // ── Public API — Appointment emails ──────────────────────────────────────
    //
    // WAVE-C4 fix CAT09-P-017 (audit 2026-04-25): every public send* method runs @Async on
    // the existing "taskExecutor" pool (5 core / 10 max / 100 queue, see AsyncConfig).
    // Rationale: SMTP timeouts (connect=5s, read=5s, write=5s = up to 15s worst case for Resend
    // hiccups) used to block the request thread. Booking, cancel, reschedule, OTP confirmation
    // and webhook handlers can now return without waiting for the SMTP roundtrip. All methods
    // already returned void + swallowed exceptions internally, so fire-and-forget semantics
    // are preserved. Caller never had a return value to inspect — only side effect was the
    // latency of the call itself.

    @Async("taskExecutor")
    @Override
    public void sendAppointmentCreated(Appointment appointment) {
        sendHtmlEmail(appointment, createdTemplate);
    }

    @Async("taskExecutor")
    @Override
    public void sendAppointmentRescheduled(Appointment appointment,
                                           java.time.LocalDateTime oldStartAt,
                                           java.time.LocalDateTime oldEndAt) {
        sendHtmlEmail(appointment, rescheduledTemplate, oldStartAt, oldEndAt);
    }

    @Async("taskExecutor")
    @Override
    public void sendAppointmentCancelled(Appointment appointment, AppointmentActor cancelledBy) {
        sendHtmlEmail(appointment, cancelledTemplate, cancelledBy);
    }

    @Async("taskExecutor")
    @Override
    public void sendAppointmentReminder(Appointment appointment, int hoursBefore) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[ReminderEmail] MAIL_FROM not configured — reminder email skipped for appointment id={}", appointment.getId());
            return;
        }
        try {
            String clientEmail = resolveClientEmail(appointment);
            if (clientEmail == null) {
                log.warn("[ReminderEmail] No client email found for appointment id={}", appointment.getId());
                return;
            }

            String subject = reminderTemplate.buildSubject(appointment, hoursBefore);
            String htmlBody = reminderTemplate.buildBody(appointment, hoursBefore);

            // R-EMAIL-05: reminders are recurring → add List-Unsubscribe header
            sendMimeMessage(clientEmail, subject, htmlBody, true);
            log.info("[ReminderEmail] Reminder ({}h) sent to {} for appointment id={}", hoursBefore, clientEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[ReminderEmail] Error sending reminder for appointment id={}: {}", appointment.getId(), e.getMessage());
            // Non-propagating — scheduler must continue with remaining appointments
        }
    }

    // N-35: Email to professional on new booking
    @Async("taskExecutor")
    @Override
    public void sendAppointmentCreatedToProfessional(Appointment appointment) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[ProfessionalEmail] MAIL_FROM not configured — skipping for appointment id={}", appointment.getId());
            return;
        }
        if (appointment.getProfessional() == null
                || appointment.getProfessional().getUserAccount() == null) {
            log.debug("[ProfessionalEmail] No professional/userAccount on appointment id={} — skipping", appointment.getId());
            return;
        }
        String professionalEmail = appointment.getProfessional().getUserAccount().getEmail();
        if (professionalEmail == null || professionalEmail.isBlank()) {
            log.warn("[ProfessionalEmail] Professional has no email for appointment id={}", appointment.getId());
            return;
        }
        try {
            String subject = createdTemplate.buildSubjectForProfessional(appointment);
            String htmlBody = createdTemplate.buildBodyForProfessional(appointment);
            sendMimeMessage(professionalEmail, subject, htmlBody);
            log.info("[ProfessionalEmail] New-booking email sent to professional {} for appointment id={}",
                    professionalEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[ProfessionalEmail] Failed to send email to professional for appointment id={}: {}",
                    appointment.getId(), e.getMessage());
        }
    }

    // Walk-in confirmation email
    @Async("taskExecutor")
    @Override
    public void sendWalkInConfirmation(String recipientEmail, Appointment appointment) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[WalkInEmail] MAIL_FROM not configured — walk-in confirmation skipped for appointment id={}", appointment.getId());
            return;
        }
        if (recipientEmail == null || recipientEmail.isBlank()) {
            log.warn("[WalkInEmail] No recipient email — skipping for appointment id={}", appointment.getId());
            return;
        }
        try {
            String subject  = createdTemplate.buildSubject(appointment);
            String htmlBody = createdTemplate.buildBody(appointment);
            sendMimeMessage(recipientEmail, subject, htmlBody);
            log.info("[WalkInEmail] Confirmation sent to walk-in {} for appointment id={}", recipientEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[WalkInEmail] Failed to send confirmation to {} for appointment id={}: {}",
                    recipientEmail, appointment.getId(), e.getMessage());
        }
    }

    // ── Owner lifecycle emails ────────────────────────────────────────────────

    @Async("taskExecutor")
    @Override
    public void sendOwnerWelcome(String ownerEmail, String ownerName, String companyName,
                                 String planName, Long companyId, boolean isProfessional) {
        // Defense-in-depth (R-46): wizard upstream bloquea creación de empresa sin email verificado;
        // este guard confirma la invariante. CEO 2026-05-09: "técnicamente A y B son lo mismo".
        if (ownerEmail == null || ownerEmail.isBlank()) {
            log.warn("[OwnerWelcome] No owner email — skipping welcome for company '{}'", companyName);
            return;
        }
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[OwnerWelcome] MAIL_FROM not configured — owner welcome skipped for {}", ownerEmail);
            return;
        }
        try {
            String subject  = ownerWelcomeTemplate.buildSubject(ownerName);
            String htmlBody = ownerWelcomeTemplate.buildBody(ownerName, companyName, planName,
                                                             companyId, isProfessional);
            sendMimeMessage(ownerEmail, subject, htmlBody);
            log.info("[OwnerWelcome] Welcome email sent to owner {} for company '{}'", ownerEmail, companyName);
        } catch (Exception e) {
            // Non-propagating — email must never block the company creation flow
            log.error("[OwnerWelcome] Failed to send welcome email to {}: {}", ownerEmail, e.getMessage());
        }
    }

    // ── Consumer lifecycle emails ─────────────────────────────────────────────

    @Async("taskExecutor")
    @Override
    public void sendConsumerWelcome(String consumerEmail, String consumerName) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[ConsumerWelcome] MAIL_FROM not configured — welcome email skipped for {}", consumerEmail);
            return;
        }
        if (consumerEmail == null || consumerEmail.isBlank()) {
            log.warn("[ConsumerWelcome] No consumer email — skipping welcome");
            return;
        }
        try {
            String subject  = consumerWelcomeTemplate.buildSubject();
            String htmlBody = consumerWelcomeTemplate.buildBody(consumerName);
            sendMimeMessage(consumerEmail, subject, htmlBody);
            log.info("[ConsumerWelcome] Welcome email sent to {}", consumerEmail);
        } catch (Exception e) {
            // Non-propagating — email must never block the OTP verification flow
            log.error("[ConsumerWelcome] Failed to send welcome email to {}: {}", consumerEmail, e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendConsumerPermissionGranted(String consumerEmail, String consumerName, String businessName) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[ConsumerPermissionGranted] MAIL_FROM not configured — skipping for {}", consumerEmail);
            return;
        }
        if (consumerEmail == null || consumerEmail.isBlank()) {
            log.warn("[ConsumerPermissionGranted] No consumer email — skipping");
            return;
        }
        try {
            String subject  = consumerPermissionGrantedTemplate.buildSubject(businessName);
            String htmlBody = consumerPermissionGrantedTemplate.buildBody(consumerName, businessName);
            sendMimeMessage(consumerEmail, subject, htmlBody);
            log.info("[ConsumerPermissionGranted] Email sent to {} for business {}", consumerEmail, businessName);
        } catch (Exception e) {
            log.error("[ConsumerPermissionGranted] Failed for {}: {}", consumerEmail, e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendConsumerPermissionRevoked(String consumerEmail, String consumerName, String businessName) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[ConsumerPermissionRevoked] MAIL_FROM not configured — skipping for {}", consumerEmail);
            return;
        }
        if (consumerEmail == null || consumerEmail.isBlank()) {
            log.warn("[ConsumerPermissionRevoked] No consumer email — skipping");
            return;
        }
        try {
            String subject  = consumerPermissionRevokedTemplate.buildSubject(businessName);
            String htmlBody = consumerPermissionRevokedTemplate.buildBody(consumerName, businessName);
            sendMimeMessage(consumerEmail, subject, htmlBody);
            log.info("[ConsumerPermissionRevoked] Email sent to {} for business {}", consumerEmail, businessName);
        } catch (Exception e) {
            log.error("[ConsumerPermissionRevoked] Failed for {}: {}", consumerEmail, e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendConsumerRevocationNotice(String consumerEmail, String consumerName,
                                              String businessName, String auditTrailNumber) {
        // Ley 25.326 Art. 16: mandatory notice — attempt even if MAIL_FROM missing; log prominently
        if (mailFrom == null || mailFrom.isBlank()) {
            log.error("[ConsumerRevocationNotice] MAIL_FROM not configured — LEGAL NOTICE SKIPPED for {}. "
                    + "Configure MAIL_FROM to comply with Ley 25.326 Art. 16.", consumerEmail);
            return;
        }
        if (consumerEmail == null || consumerEmail.isBlank()) {
            log.error("[ConsumerRevocationNotice] No consumer email — LEGAL NOTICE SKIPPED. "
                    + "Manual follow-up required (Ley 25.326 Art. 16).");
            return;
        }
        try {
            String subject  = consumerRevocationNoticeTemplate.buildSubject();
            String htmlBody = consumerRevocationNoticeTemplate.buildBody(consumerName, businessName, auditTrailNumber);
            sendMimeMessage(consumerEmail, subject, htmlBody);
            log.info("[ConsumerRevocationNotice] Ley 25.326 Art. 16 notice sent to {} for business {}",
                    consumerEmail, businessName);
        } catch (Exception e) {
            // Non-propagating but logged at ERROR — legal obligation failed
            log.error("[ConsumerRevocationNotice] FAILED to send Ley 25.326 Art. 16 notice to {}: {}. "
                    + "Manual follow-up required.", consumerEmail, e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendConsumerLinkConfirmation(String consumerEmail, String consumerName, String businessName) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[ConsumerLinkConfirmation] MAIL_FROM not configured — skipping for {}", consumerEmail);
            return;
        }
        if (consumerEmail == null || consumerEmail.isBlank()) {
            log.warn("[ConsumerLinkConfirmation] No consumer email — skipping");
            return;
        }
        try {
            String subject  = consumerLinkConfirmationTemplate.buildSubject(businessName);
            String htmlBody = consumerLinkConfirmationTemplate.buildBody(consumerName, businessName);
            sendMimeMessage(consumerEmail, subject, htmlBody);
            log.info("[ConsumerLinkConfirmation] Link confirmation sent to {} for business {}", consumerEmail, businessName);
        } catch (Exception e) {
            log.error("[ConsumerLinkConfirmation] Failed for {}: {}", consumerEmail, e.getMessage());
        }
    }

    // ── Professional invitation to new users (Caso B — no VINDA account) ───────

    /**
     * Caso B: Sends invitation email to a recipient who does NOT have a VINDA account yet.
     * The invitation was already persisted in ProfessionalInvitation before this call.
     * Fire-and-forget: failures are logged but not propagated — the invitation is saved
     * regardless of email delivery success (consistent with all other lifecycle emails).
     */
    @Async("taskExecutor")
    @Override
    public void sendProfessionalInvitationToNewUser(String recipientEmail, String companyName,
                                                     String inviterEmail, String role,
                                                     long expiryDays, String customMessage,
                                                     String uniqueToken) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[InvitationToNewUser] MAIL_FROM not configured — skipping invite email to {}",
                    recipientEmail);
            return;
        }
        if (recipientEmail == null || recipientEmail.isBlank()) {
            log.warn("[InvitationToNewUser] recipientEmail is blank — skipping");
            return;
        }
        try {
            String subject  = professionalInvitationEmailTemplate.buildSubject(companyName);
            String htmlBody = professionalInvitationEmailTemplate.buildBody(
                    companyName, inviterEmail, role, expiryDays, customMessage, uniqueToken);
            sendMimeMessage(recipientEmail, subject, htmlBody);
            // Frente 9 (token leak en logs): NUNCA loguear el uniqueToken completo. Si fuese
            // necesario debugear ownership de un token, masquear los primeros 8 chars únicamente.
            log.info("[InvitationToNewUser] Invitation email sent to {} for company '{}' (token-link: {})",
                    recipientEmail, companyName, uniqueToken != null ? "yes" : "no");
        } catch (Exception e) {
            // Non-propagating — invitation persisted; email failure is secondary (same policy as
            // all other lifecycle emails). Owner can resend manually if needed.
            log.error("[InvitationToNewUser] Failed to send invite email to {} for company '{}': {}",
                    recipientEmail, companyName, e.getMessage());
        }
    }

    // ── Trial expiry billing emails (D3 2026-04-19, templates extracted 2026-04-21) ──

    @Async("taskExecutor")
    @Override
    public void sendTrialReminder7Days(Company company) {
        // 7-day reminder: informational, sent at 8AM via TrialReminderScheduler
        String ownerName = resolveOwnerFirstName(company);
        String html = trialReminder7DTemplate.buildBody(ownerName, company.getName());
        sendBillingEmail(company, html, trialReminder7DTemplate.buildSubject(), "[TrialReminder7Days]");
    }

    @Async("taskExecutor")
    @Override
    public void sendTrialReminder3Days(Company company) {
        // 3-day reminder: moderate urgency, delegates to dedicated template class
        String ownerName = resolveOwnerFirstName(company);
        String html = trialReminder3DTemplate.buildBody(ownerName, company.getName());
        sendBillingEmail(company, html, trialReminder3DTemplate.buildSubject(), "[TrialReminder3Days]");
    }

    @Async("taskExecutor")
    @Override
    public void sendTrialReminderLastDay(Company company) {
        // Last-day reminder: high urgency, delegates to dedicated template class
        String ownerName = resolveOwnerFirstName(company);
        String html = trialReminder1DTemplate.buildBody(ownerName, company.getName());
        sendBillingEmail(company, html, trialReminder1DTemplate.buildSubject(), "[TrialReminderLastDay]");
    }

    @Async("taskExecutor")
    @Override
    public void sendTrialSuspended(Company company) {
        sendBillingEmail(company, buildTrialSuspendedHtml(company),
                "Tu prueba terminó — reactivá con un click", "[TrialSuspended]");
    }

    @Async("taskExecutor")
    @Override
    public void sendSubscriptionActivated(Company company) {
        // B04 (2026-04-21): confirmación post-webhook MP de reactivación exitosa.
        // Fire-and-forget — si el envío falla, el cambio a ACTIVE en Company ya está commiteado;
        // no queremos revertirlo por un email caído (misma política que sendTrialSuspended).
        sendBillingEmail(company, buildSubscriptionActivatedHtml(company),
                "Tu cuenta VINDA está activa nuevamente", "[SubscriptionActivated]");
    }

    /**
     * Builds the HTML body for the subscription-reactivated confirmation email (B04, 2026-04-21).
     */
    private String buildSubscriptionActivatedHtml(Company company) {
        String ownerName = resolveOwnerFirstName(company);
        String greeting = ownerName != null ? "Hola, " + ownerName + "!" : "Hola!";
        String billingUrl = "https://vinda.app/owner/billing";

        StringBuilder body = new StringBuilder();
        body.append(BaseEmailLayout.heading(greeting));
        body.append(BaseEmailLayout.paragraph(
                "Tu reactivación se confirmó y " + BaseEmailLayout.escapeHtml(company.getName())
                        + " vuelve a estar activa."));
        body.append(BaseEmailLayout.paragraph(
                "Ya podés volver a usar VINDA sin interrupciones. El próximo cobro se realiza "
                        + "automáticamente con la tarjeta guardada."));
        body.append(BaseEmailLayout.ctaButton("Ir a mi cuenta", billingUrl));
        body.append(BaseEmailLayout.divider());
        body.append(BaseEmailLayout.note(
                "Si no reconocés esta reactivación, respondé este email y revisamos al instante."));
        return BaseEmailLayout.wrap(
                "Tu cuenta VINDA está activa nuevamente",
                body.toString());
    }

    /**
     * Sends a billing email to the company owner.
     * Uses billing@vinda.app as sender (override over the default appointment mailFrom).
     * Fails silently — billing emails must not crash the scheduler.
     */
    private void sendBillingEmail(Company company, String htmlBody, String subject, String logTag) {
        if (company.getOwner() == null || company.getOwner().getEmail() == null
                || company.getOwner().getEmail().isBlank()) {
            log.warn("{} companyId={} has no owner email — skipping", logTag, company.getId());
            return;
        }
        String ownerEmail = company.getOwner().getEmail();
        try {
            // billing@vinda.app as From — distinct from noreply appointment emails so
            // owners can reply directly with billing questions (D3 2026-04-19)
            sendMimeMessageWithFrom(ownerEmail, subject, htmlBody, BILLING_FROM, true);
            log.info("{} email sent to {} for companyId={}", logTag, ownerEmail, company.getId());
        } catch (Exception e) {
            log.error("{} Failed to send email to {} for companyId={}: {}",
                    logTag, ownerEmail, company.getId(), e.getMessage(), e);
            // Non-propagating — scheduler must continue processing remaining companies
        }
    }

    /** Builds the HTML body for the trial-suspended notification (day 31+). */
    private String buildTrialSuspendedHtml(Company company) {
        String ownerName = resolveOwnerFirstName(company);
        String greeting = ownerName != null ? "Hola, " + ownerName + "!" : "Hola!";
        String billingUrl = "https://vinda.app/owner/billing";

        StringBuilder body = new StringBuilder();
        body.append(BaseEmailLayout.heading(greeting));
        body.append(BaseEmailLayout.paragraph(
                "Tu período de prueba gratuita en VINDA terminó."));
        body.append(BaseEmailLayout.paragraph(
                "Tu cuenta de " + BaseEmailLayout.escapeHtml(company.getName())
                + " está suspendida. Reactivala en un click para recuperar el acceso completo."));
        body.append(BaseEmailLayout.ctaButton("Reactivar mi cuenta", billingUrl));
        body.append(BaseEmailLayout.divider());
        body.append(BaseEmailLayout.note(
                "Si tenés alguna pregunta, respondé este email y te ayudamos."));
        return BaseEmailLayout.wrap(
                "Tu prueba terminó — reactivá tu cuenta en VINDA",
                body.toString());
    }

    /** Resolves the owner's first name for the greeting. Returns null if unavailable. */
    private String resolveOwnerFirstName(Company company) {
        if (company.getOwner() == null) return null;
        String fullName = company.getOwner().getFullName();
        if (fullName == null || fullName.isBlank()) return null;
        String trimmed = fullName.trim();
        int spaceIdx = trimmed.indexOf(' ');
        return spaceIdx > 0 ? trimmed.substring(0, spaceIdx) : trimmed;
    }

    // ── LF-3 Payment notification emails (2026-04-28) ────────────────────────
    // V1.0 EMAIL ONLY — anti-pattern: no WhatsApp (CEO directiva Punto 2=A).
    // Fire-and-forget pattern matches existing billing/trial emails — never block the webhook.

    @Async("taskExecutor")
    @Override
    public void sendDepositPaymentSuccess(Appointment appointment, BigDecimal depositAmount,
                                          BigDecimal remainingAmount) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[DepositSuccess] MAIL_FROM not configured — skipping for appointment id={}", appointment.getId());
            return;
        }
        String clientEmail = resolveClientEmail(appointment);
        if (clientEmail == null) {
            log.warn("[DepositSuccess] No client email for appointment id={}", appointment.getId());
            return;
        }
        try {
            String subject  = depositPaymentSuccessTemplate.buildSubject(appointment);
            String htmlBody = depositPaymentSuccessTemplate.buildBody(appointment, depositAmount, remainingAmount);
            sendMimeMessage(clientEmail, subject, htmlBody);
            log.info("[DepositSuccess] Email sent to {} for appointment id={}", clientEmail, appointment.getId());
        } catch (Exception e) {
            // Non-propagating — webhook must not fail due to email errors
            log.error("[DepositSuccess] Failed to send for appointment id={}: {}", appointment.getId(), e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendRemainingPaymentSuccess(Appointment appointment, BigDecimal amountPaid) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[RemainingSuccess] MAIL_FROM not configured — skipping for appointment id={}", appointment.getId());
            return;
        }
        String clientEmail = resolveClientEmail(appointment);
        if (clientEmail == null) {
            log.warn("[RemainingSuccess] No client email for appointment id={}", appointment.getId());
            return;
        }
        try {
            String subject  = remainingPaymentSuccessTemplate.buildSubject(appointment);
            String htmlBody = remainingPaymentSuccessTemplate.buildBody(appointment, amountPaid);
            sendMimeMessage(clientEmail, subject, htmlBody);
            log.info("[RemainingSuccess] Email sent to {} for appointment id={}", clientEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[RemainingSuccess] Failed to send for appointment id={}: {}", appointment.getId(), e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendRemainingPaymentFailedToClient(Appointment appointment, BigDecimal pendingAmount) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[RemainingFailedClient] MAIL_FROM not configured — skipping for appointment id={}", appointment.getId());
            return;
        }
        String clientEmail = resolveClientEmail(appointment);
        if (clientEmail == null) {
            log.warn("[RemainingFailedClient] No client email for appointment id={}", appointment.getId());
            return;
        }
        try {
            String subject  = remainingPaymentFailedClientTemplate.buildSubject(appointment);
            String htmlBody = remainingPaymentFailedClientTemplate.buildBody(appointment, pendingAmount);
            sendMimeMessage(clientEmail, subject, htmlBody);
            log.info("[RemainingFailedClient] Email sent to {} for appointment id={}", clientEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[RemainingFailedClient] Failed for appointment id={}: {}", appointment.getId(), e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendRemainingPaymentFailedToOwner(Appointment appointment, BigDecimal failedAmount) {
        // Owner alert: cobro fallido = revenue en riesgo para Laura — usar billing@ para que destaque
        if (appointment.getCompany() == null || appointment.getCompany().getOwner() == null
                || appointment.getCompany().getOwner().getEmail() == null
                || appointment.getCompany().getOwner().getEmail().isBlank()) {
            log.warn("[RemainingFailedOwner] No owner email for companyId={} appointment id={}",
                    appointment.getCompany() != null ? appointment.getCompany().getId() : "null",
                    appointment.getId());
            return;
        }
        String ownerEmail = appointment.getCompany().getOwner().getEmail();
        try {
            String subject  = remainingPaymentFailedOwnerTemplate.buildSubject(appointment);
            String htmlBody = remainingPaymentFailedOwnerTemplate.buildBody(appointment, failedAmount);
            // billing@vinda.app sender: revenue alerts should stand out in owner inbox
            // (same rationale as trial reminder emails — D3 2026-04-19)
            sendMimeMessageWithFrom(ownerEmail, subject, htmlBody, BILLING_FROM, false);
            log.info("[RemainingFailedOwner] Alert sent to owner {} for appointment id={}", ownerEmail, appointment.getId());
        } catch (Exception e) {
            // Non-propagating — webhook must not fail due to email errors
            log.error("[RemainingFailedOwner] Failed to alert owner {} for appointment id={}: {}",
                    ownerEmail, appointment.getId(), e.getMessage());
        }
    }

    // ── Internal helpers ──────────────────────────────────────────────────────

    /**
     * Sends an HTML email using the given template.
     * Resolves the client email via ParticipantExtractor.
     * Never throws — failures are logged silently.
     */
    private void sendHtmlEmail(Appointment appointment, EmailTemplate template, Object... context) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.warn("[EmailNotification] MAIL_FROM not configured — emails disabled. Set MAIL_FROM env var. Skipping appointment id={}", appointment.getId());
            return;
        }
        try {
            ClientProfile client = participantExtractor.extractClient(appointment);
            String clientEmail = null;
            if (client != null && client.getUserAccount() != null) {
                clientEmail = client.getUserAccount().getEmail();
            }
            if (clientEmail == null) {
                log.warn("[EmailNotification] No client email for appointment id={}", appointment.getId());
                return;
            }

            String subject  = template.buildSubject(appointment);
            String htmlBody = template.buildBody(appointment, context);

            sendMimeMessage(clientEmail, subject, htmlBody);
            log.info("[EmailNotification] HTML email sent to {} for appointment id={}", clientEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[EmailNotification] Failed to send email for appointment id={}: {}", appointment.getId(), e.getMessage(), e);
        }
    }

    /** Resolves the reminder recipient: bookedByUser email first, then ClientProfile fallback. */
    private String resolveClientEmail(Appointment appointment) {
        if (appointment.getBookedByUser() != null
                && appointment.getBookedByUser().getEmail() != null) {
            return appointment.getBookedByUser().getEmail();
        }
        ClientProfile client = participantExtractor.extractClient(appointment);
        if (client != null && client.getUserAccount() != null) {
            return client.getUserAccount().getEmail();
        }
        return null;
    }

    /**
     * Sends a multipart/alternative MimeMessage (text/plain + text/html).
     * Throws on SMTP failure so the caller can log it.
     *
     * @param isRecurring  true for reminders and daily briefing — adds List-Unsubscribe header
     *                     per R-EMAIL-05. Appointment confirmations/cancellations pass false.
     */
    private void sendMimeMessage(String to, String subject, String htmlBody) throws Exception {
        sendMimeMessage(to, subject, htmlBody, false);
    }

    private void sendMimeMessage(String to, String subject, String htmlBody,
                                 boolean isRecurring) throws Exception {
        // Delegate to the overload with the default appointment sender
        sendMimeMessageWithFrom(to, subject, htmlBody, mailFrom, isRecurring);
    }

    /**
     * Sends a MimeMessage with an explicit From address override.
     * Used by billing emails to send from billing@vinda.app instead of the default
     * appointment sender (noreply@vinda.app) — allows owner replies for billing questions.
     */
    private void sendMimeMessageWithFrom(String to, String subject, String htmlBody,
                                         String fromAddress, boolean isRecurring) throws Exception {
        MimeMessage message = mailSender.createMimeMessage();

        // R-EMAIL-01: multipart=true enables text/plain + text/html alternative parts.
        // HTML-only mail triggers SpamAssassin MIME_HTML_ONLY (+0.1..+1.5 score penalty).
        MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

        if (fromAddress != null && !fromAddress.isBlank()) {
            // R-EMAIL-02: friendly display name — inbox shows "VINDA <billing@vinda.app>" or
            // "VINDA <noreply@vinda.app>" depending on caller. fromAddress is the explicit override.
            helper.setFrom(new InternetAddress(fromAddress, "VINDA", "UTF-8"));
        }

        // R-EMAIL-03: Reply-To points to a monitored mailbox. Without this, user replies
        // to noreply@ bounce silently, which some clients treat as a negative engagement signal.
        helper.setReplyTo("support@vinda.app");

        helper.setTo(to);
        helper.setSubject(subject);

        // R-EMAIL-01: two-arg setText sets both plain-text (first arg) and HTML (second arg)
        // parts in a multipart/alternative container. Email clients pick the best part.
        String plainText = HtmlToPlainTextUtil.convert(htmlBody);
        helper.setText(plainText, htmlBody);

        if (isRecurring) {
            // R-EMAIL-05: List-Unsubscribe header for recurring emails (reminders + daily briefing).
            // Gmail/Yahoo bulk-sender rules (Feb 2024) increasingly expect this header on recurring mail.
            // Full one-click HTTP unsubscribe endpoint is deferred post-launch (requires token HMAC +
            // UserAccount.emailPreferences field + Cloudflare mailbox). Today: mailto: only.
            message.addHeader("List-Unsubscribe", "<mailto:unsubscribe@vinda.app>");
            message.addHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");
        }

        mailSender.send(message);
    }

    @Async("taskExecutor")
    @Override
    public void sendRemainingPaymentLinkToClient(Appointment appointment, String paymentUrl) {
        // A-08 (2026-05-26): @Async prevents blocking the scheduler thread pool (same pattern as
        // sendDepositPaymentSuccess L537). SMTP send can take 2-5s — schedulers have a fixed pool.
        String clientEmail = resolveClientEmail(appointment);
        if (clientEmail == null) {
            log.warn("[RemainingPaymentLink] No client email for appointment id={}", appointment.getId());
            return;
        }
        try {
            // A-08 security: serviceName is owner-supplied (set when creating the service).
            // A malicious owner could inject HTML/script via serviceName — escapeHtml mandatory.
            String serviceName = appointment.getService() != null
                    ? BaseEmailLayout.escapeHtml(appointment.getService().getName())
                    : "Turno";
            // paymentUrl is system-generated (PayPal/MP URL) — escapeHtml guards against
            // unexpected chars in future URL formats breaking the href attribute.
            String safePaymentUrl = BaseEmailLayout.escapeHtml(paymentUrl);
            String subject = "Completa el pago de tu turno - " + serviceName;
            String htmlBody = "<p>Hola,</p>" +
                    "<p>Tu turno de <strong>" + serviceName + "</strong> esta proximo. " +
                    "Para confirmarlo completamente, realizá el pago del saldo restante:</p>" +
                    "<p><a href='" + safePaymentUrl + "' style='background-color:#6366f1;color:white;padding:12px 24px;text-decoration:none;border-radius:6px;'>Pagar saldo restante</a></p>";
            sendMimeMessage(clientEmail, subject, htmlBody);
            log.info("[RemainingPaymentLink] Link sent to client {} for appointment id={}", clientEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[RemainingPaymentLink] Failed to send link for appointment id={}: {}", appointment.getId(), e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendPaymentOverdueAutoCancelled(Appointment appointment) {
        // A-08 (2026-05-26): @Async — called from PaymentOverdueScheduler which runs in
        // a cron thread; SMTP must not block the scheduler's single execution thread.
        String clientEmail = resolveClientEmail(appointment);
        if (clientEmail == null) {
            log.warn("[PaymentOverdueCancelled] No client email for appointment id={}", appointment.getId());
            return;
        }
        try {
            // A-08 security: escapeHtml on serviceName (owner-supplied, XSS risk via email HTML).
            String serviceName = appointment.getService() != null
                    ? BaseEmailLayout.escapeHtml(appointment.getService().getName())
                    : "Turno";
            String subject = "Tu turno fue cancelado por falta de pago";
            String htmlBody = "<p>Hola,</p><p>Tu turno de <strong>" + serviceName + "</strong> fue <strong>cancelado automaticamente</strong> porque no se registro el pago del saldo restante dentro del plazo.</p>";
            sendMimeMessage(clientEmail, subject, htmlBody);
            log.info("[PaymentOverdueCancelled] Notification sent to {} for appointment id={}", clientEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[PaymentOverdueCancelled] Failed for appointment id={}: {}", appointment.getId(), e.getMessage());
        }
    }

    @Async("taskExecutor")
    @Override
    public void sendPaymentOverdueAlertToOwner(Appointment appointment) {
        // A-08 (2026-05-26): @Async — same scheduler context as sendPaymentOverdueAutoCancelled.
        // Owner alert is sent from BILLING_FROM to stand out in the owner's inbox.
        if (appointment.getCompany() == null || appointment.getCompany().getOwner() == null
                || appointment.getCompany().getOwner().getEmail() == null) {
            log.warn("[PaymentOverdueOwner] No owner email for appointment id={}", appointment.getId());
            return;
        }
        String ownerEmail = appointment.getCompany().getOwner().getEmail();
        try {
            // A-08 security: escapeHtml on serviceName — owner may configure service names with
            // special chars; even in owner-facing email, defense-in-depth applies.
            String serviceName = appointment.getService() != null
                    ? BaseEmailLayout.escapeHtml(appointment.getService().getName())
                    : "Turno";
            String subject = "[VINDA] Turno pendiente de pago - accion requerida";
            String htmlBody = "<p>El saldo restante del turno de <strong>" + serviceName + "</strong> no fue abonado. El turno quedo en estado <strong>PENDIENTE DE REVISION</strong>.</p>";
            sendMimeMessageWithFrom(ownerEmail, subject, htmlBody, BILLING_FROM, false);
            log.info("[PaymentOverdueOwner] Alert sent to owner {} for appointment id={}", ownerEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[PaymentOverdueOwner] Failed for appointment id={}: {}", appointment.getId(), e.getMessage());
        }
    }

    // ==================== CONFIRMACIÓN MANUAL / FLUJO LAURA (V1.0 2026-05-21) ====================

    @Override
    @Async("taskExecutor")
    public void sendManualBookingExpired(Appointment appointment) {
        // Notificación al CLIENTE (no al owner) — el owner eligió no confirmar en tiempo.
        // Inline HTML simple (sin template dedicado en V1.0 — mismo patrón que sendPaymentOverdueAutoCancelled).
        String clientEmail = resolveClientEmail(appointment);
        if (clientEmail == null || clientEmail.isBlank()) {
            log.warn("[ManualBookingExpired] No client email for appointment id={}", appointment.getId());
            return;
        }
        try {
            String serviceName = appointment.getService() != null ? appointment.getService().getName() : "tu servicio";
            String companyName = appointment.getCompany() != null ? appointment.getCompany().getName() : "la empresa";
            // FIX-A (2026-05-22): companyName se interpola en el subject (texto plano del email,
            // no HTML) — no requiere escapeHtml acá. El body sí requiere escape (ver buildManualBookingExpiredHtml).
            String subject = "Tu reserva en " + companyName + " fue cancelada";
            String htmlBody = buildManualBookingExpiredHtml(serviceName, companyName);
            sendMimeMessage(clientEmail, subject, htmlBody);
            log.info("[ManualBookingExpired] Notification sent to {} for appointment id={}", clientEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[ManualBookingExpired] Failed for appointment id={}: {}", appointment.getId(), e.getMessage());
        }
    }

    /**
     * Builds the HTML body for the manual booking expired notification (CLIENT-facing).
     * <p>
     * FIX-A (2026-05-22 Agent C): escapeHtml() obligatorio en TODO user-input interpolado en HTML
     * — serviceName y companyName provienen de fuentes mutables (Company.name editable por owner,
     * Service.name editable por owner). Sin escape, un owner malicioso podría inyectar
     * {@code <script>} u otros HTML controles via el nombre de empresa/servicio. Patrón replica
     * el de buildSubscriptionActivatedHtml (línea 460) + buildTrialSuspendedHtml (línea 509).
     * <p>
     * Package-private para testabilidad pure-function (sin Spring context).
     */
    static String buildManualBookingExpiredHtml(String serviceName, String companyName) {
        return "<p>Hola,</p>"
                + "<p>Tu reserva de <strong>" + BaseEmailLayout.escapeHtml(serviceName) + "</strong> en <strong>"
                + BaseEmailLayout.escapeHtml(companyName) + "</strong> "
                + "fue cancelada automaticamente porque no fue confirmada a tiempo por el equipo.</p>"
                + "<p>Podes volver a reservar cuando quieras. Si tenes dudas, contactate directamente con el negocio.</p>";
    }

    @Override
    @Async("taskExecutor")
    public void sendManualBookingPendingNotification(Appointment appointment) {
        // Notificación al OWNER/COORDINADOR que hay una nueva reserva esperando confirmación.
        // Inline HTML simple (V1.0 MVP).
        if (appointment.getCompany() == null || appointment.getCompany().getOwner() == null
                || appointment.getCompany().getOwner().getEmail() == null) {
            log.warn("[ManualBookingPending] No owner email for appointment id={}", appointment.getId());
            return;
        }
        String ownerEmail = appointment.getCompany().getOwner().getEmail();
        try {
            String clientName = appointment.getClientName() != null ? appointment.getClientName() : "un cliente";
            String serviceName = appointment.getService() != null ? appointment.getService().getName() : "un servicio";
            String subject = "[VINDA] Nueva reserva pendiente de confirmacion";
            String htmlBody = buildManualBookingPendingHtml(clientName, serviceName);
            sendMimeMessage(ownerEmail, subject, htmlBody);
            log.info("[ManualBookingPending] Notification sent to owner {} for appointment id={}", ownerEmail, appointment.getId());
        } catch (Exception e) {
            log.error("[ManualBookingPending] Failed for appointment id={}: {}", appointment.getId(), e.getMessage());
        }
    }

    /**
     * Builds the HTML body for the manual booking pending notification (OWNER-facing).
     * <p>
     * FIX-A (2026-05-22 Agent C): escapeHtml() obligatorio en clientName (campo libre del booking form,
     * 100% user-input no validado contra HTML) y serviceName (editable por owner). Sin escape,
     * un cliente malicioso podría inyectar HTML/script en el nombre que el owner verá en su email.
     * <p>
     * Package-private para testabilidad pure-function (sin Spring context).
     */
    static String buildManualBookingPendingHtml(String clientName, String serviceName) {
        return "<p>Hay una nueva reserva de <strong>" + BaseEmailLayout.escapeHtml(clientName) + "</strong> para <strong>"
                + BaseEmailLayout.escapeHtml(serviceName) + "</strong> esperando tu confirmacion.</p>"
                + "<p>Ingresa al panel de VINDA para confirmar o rechazar la reserva.</p>";
    }

    // ==================== CM1 BUG F1 (CEO 2026-05-23 voto A) ====================

    /**
     * CM1 Bug F1: envía email al CLIENTE cuando la reserva queda en PENDING manual.
     * Reemplaza sendAppointmentCreated() que decía "Turno confirmado" (copy FALSO).
     * Subject: "Recibimos tu reserva — en proceso". Body: usa Company.postBookingMessage
     * del owner + datos del coordinador (WhatsApp como TEXTO, NO link clickeable).
     * <p>
     * Async + fire-and-forget — patrón consistente con el resto de lifecycle emails.
     * Falla silenciosamente: el turno ya fue persistido antes del dispatch del event listener.
     */
    @Async("taskExecutor")
    @Override
    public void sendManualBookingTentative(Appointment appointment) {
        sendHtmlEmail(appointment, manualBookingTentativeTemplate);
    }
}

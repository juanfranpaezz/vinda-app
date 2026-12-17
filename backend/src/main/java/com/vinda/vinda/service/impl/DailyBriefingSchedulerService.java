package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.professional.TodayBriefingDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.multitenancy.TenantContext;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.service.BriefingService;
import com.vinda.vinda.service.ExpoPushService;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.service.notification.template.DailyBriefingEmailTemplate;
import com.vinda.vinda.service.notification.template.HtmlToPlainTextUtil;
import com.vinda.vinda.util.PiiMaskUtil;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * F2-4: Daily Professional Briefing Scheduler.
 *
 * Runs every 30 minutes. For each active company, checks if the current time
 * matches the company's configured briefing time (briefingHour:briefingMinute).
 * If it matches (within a ±14-minute window), dispatches briefings to all active
 * professionals of that company who have at least 1 appointment today.
 *
 * Push notification: always (to professionals with a device token).
 * Email: opt-in only (ProfessionalProfile.dailyBriefingEmailEnabled = true).
 *
 * Multi-tenant: each company has its own briefing time. Queries are scoped by company.
 * Dedup: not needed — the 30-minute window is smaller than the minimum briefing interval (24h).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class DailyBriefingSchedulerService {

    private final CompanyRepository                      companyRepository;
    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final BriefingService                        briefingService;
    private final RealTimeNotificationService            realTimeNotificationService;
    private final ExpoPushService                        expoPushService;
    private final DailyBriefingEmailTemplate             emailTemplate;
    private final JavaMailSender                         mailSender;
    // WAVE-B4 fix CAT09-P-005 (audit 2026-04-25): self-injection so internal calls reach the
    // Spring AOP proxy that activates @Async. Direct `this.sendEmailBriefing(...)` would skip the proxy.
    private final org.springframework.context.ApplicationContext applicationContext;

    @Value("${spring.mail.from:}")
    private String mailFrom;

    // ─────────────────────────────────────────────────────────────────────────
    // CRON: every 30 minutes
    // ─────────────────────────────────────────────────────────────────────────

    @Scheduled(cron = "0 0,30 * * * *", zone = "America/Argentina/Buenos_Aires")
    public void dispatchMorningBriefings() {
        TenantContext.clear();
        ZoneId artZone = ZoneId.of("America/Argentina/Buenos_Aires");
        LocalTime now = LocalTime.now(artZone);
        LocalDate today = LocalDate.now(artZone);

        log.info("[Briefing] Ciclo iniciado a las {}", now);

        List<Company> activeCompanies = companyRepository.findByIsActiveTrue();
        int dispatched = 0;

        for (Company company : activeCompanies) {
            try {
                if (isWithinBriefingWindow(company, now)) {
                    dispatched += TenantContext.runAsTenant(company.getId(),
                            () -> processBriefingForCompany(company, today));
                }
            } catch (Exception e) {
                log.error("[Briefing] Error procesando empresa {}: {}", company.getId(), e.getMessage());
            }
        }

        log.info("[Briefing] Ciclo completado. {} briefings enviados", dispatched);
    }

    /**
     * Returns true if the current time falls within a ±14-minute window around
     * the company's configured briefing time.
     * This ensures each 30-minute cron tick covers one briefing slot per company.
     */
    private boolean isWithinBriefingWindow(Company company, LocalTime now) {
        int hour = company.getBriefingHour() != null ? company.getBriefingHour() : 7;
        int minute = company.getBriefingMinute() != null ? company.getBriefingMinute() : 30;
        LocalTime briefingTime = LocalTime.of(hour, minute);
        long diffMinutes = Math.abs(java.time.Duration.between(briefingTime, now).toMinutes());
        return diffMinutes <= 14;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public int processBriefingForCompany(Company company, LocalDate today) {
        List<ProfessionalCompanyAssignment> assignments =
                assignmentRepository.findByCompanyAndIsActiveTrue(company);

        if (assignments.isEmpty()) {
            log.debug("[Briefing] Empresa {} sin profesionales activos", company.getId());
            return 0;
        }

        int sent = 0;
        for (ProfessionalCompanyAssignment assignment : assignments) {
            try {
                sent += sendBriefingToProfessional(assignment.getProfessional(), company, today);
            } catch (Exception e) {
                log.error("[Briefing] Error enviando briefing prof={} empresa={}: {}",
                        assignment.getProfessional().getId(), company.getId(), e.getMessage());
            }
        }
        return sent;
    }

    private int sendBriefingToProfessional(ProfessionalProfile professional, Company company, LocalDate today) {
        TodayBriefingDTO briefing = briefingService.getBriefingForDate(professional, company.getId(), today);

        // Skip if no appointments today
        if (briefing.getTotalAppointments() == 0) {
            log.debug("[Briefing] Sin turnos hoy — skipping prof={}", professional.getId());
            return 0;
        }

        UserAccount userAccount = professional.getUserAccount();
        if (userAccount == null) return 0;

        // Push notification (always, if device token exists)
        sendPushBriefing(userAccount, briefing);

        // In-app notification via WebSocket/realtime
        sendInAppBriefing(userAccount, professional, briefing, company);

        // Email (opt-in only) — WAVE-B4 fix CAT09-P-005: dispatched via self-proxy so @Async takes effect.
        // Calling `this.sendEmailBriefing(...)` would bypass the AOP proxy → would run sync.
        if (Boolean.TRUE.equals(professional.getDailyBriefingEmailEnabled())) {
            applicationContext.getBean(DailyBriefingSchedulerService.class)
                    .sendEmailBriefing(professional, userAccount, briefing, today);
        }

        return 1;
    }

    private void sendPushBriefing(UserAccount userAccount, TodayBriefingDTO briefing) {
        try {
            int total = briefing.getTotalAppointments();
            String nextInfo = "";
            if (briefing.getNextAppointment() != null) {
                var next = briefing.getNextAppointment();
                String name = next.getClientName() != null ? next.getClientName() : "cliente";
                String time = next.getStartTime() != null
                        ? next.getStartTime().format(java.time.format.DateTimeFormatter.ofPattern("HH:mm")) : "";
                nextInfo = " Próximo: " + name + " a las " + time + ".";
            }
            String title = "Tu agenda de hoy";
            String body = "Tenés " + total + (total == 1 ? " turno" : " turnos") + " hoy." + nextInfo;

            Map<String, Object> data = new HashMap<>();
            data.put("type", "DAILY_BRIEFING");
            data.put("totalAppointments", total);
            data.put("deepLink", "vinda://professional/today-briefing");

            expoPushService.sendPushToUser(userAccount, title, body, data);
        } catch (Exception e) {
            log.warn("[Briefing] Push falló para user={}: {}", PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getMessage());
        }
    }

    private void sendInAppBriefing(UserAccount userAccount, ProfessionalProfile professional,
                                   TodayBriefingDTO briefing, Company company) {
        try {
            Map<String, Object> data = new HashMap<>();
            data.put("totalAppointments", briefing.getTotalAppointments());
            data.put("companyId", company.getId());
            data.put("companyName", company.getName());
            if (briefing.getNextAppointment() != null) {
                data.put("nextClientName", briefing.getNextAppointment().getClientName());
                data.put("nextTime", briefing.getNextAppointment().getStartTime() != null
                        ? briefing.getNextAppointment().getStartTime().toString() : null);
            }
            realTimeNotificationService.createAndSendNotification(
                    userAccount, NotificationType.DAILY_BRIEFING, data);
        } catch (Exception e) {
            log.warn("[Briefing] In-app notification falló para user={}: {}", PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getMessage());
        }
    }

    /**
     * WAVE-B4 fix CAT09-P-005 (audit 2026-04-25): @Async — runs on the taskExecutor pool.
     * SMTP timeouts (3 × 5s = 15s worst case) used to block the scheduler thread sequentially per
     * professional × per company. With 50 companies × 5 profs each, the cron could exceed its
     * 30-min interval before completing. Async dispatch returns immediately; failures are logged
     * inside the method (not propagated to caller — fire-and-forget intentional for non-critical email).
     * SecurityContext propagation is handled by AsyncConfig's DelegatingSecurityContextExecutor.
     */
    @Async("taskExecutor")
    public void sendEmailBriefing(ProfessionalProfile professional, UserAccount userAccount,
                                   TodayBriefingDTO briefing, LocalDate today) {
        if (mailFrom == null || mailFrom.isBlank()) {
            log.debug("[Briefing] Email deshabilitado (MAIL_FROM no configurado)");
            return;
        }
        String recipientEmail = userAccount.getEmail();
        if (recipientEmail == null || recipientEmail.isBlank()) return;

        try {
            String firstName = extractFirstName(professional.getFullName());
            String subject = emailTemplate.buildSubject(firstName, briefing);
            String html = emailTemplate.buildBody(firstName, briefing);

            MimeMessage message = mailSender.createMimeMessage();

            // R-EMAIL-01: multipart=true enables text/plain + text/html alternative parts.
            MimeMessageHelper helper = new MimeMessageHelper(message, true, "UTF-8");

            // R-EMAIL-02: friendly display name — inbox shows "VINDA <noreply@vinda.app>".
            helper.setFrom(new InternetAddress(mailFrom, "VINDA", "UTF-8"));

            // R-EMAIL-03: Reply-To points to a monitored mailbox, not noreply@.
            helper.setReplyTo("support@vinda.app");

            helper.setTo(recipientEmail);
            helper.setSubject(subject);

            // R-EMAIL-01: both plain-text and HTML parts set via two-arg setText.
            String plainText = HtmlToPlainTextUtil.convert(html);
            helper.setText(plainText, html);

            // R-EMAIL-05: daily briefing is recurring → add List-Unsubscribe header.
            // mailto: only; HTTP one-click endpoint is deferred post-launch.
            message.addHeader("List-Unsubscribe", "<mailto:unsubscribe@vinda.app>");
            message.addHeader("List-Unsubscribe-Post", "List-Unsubscribe=One-Click");

            mailSender.send(message);

            log.debug("[Briefing] Email enviado a prof={} email={}", professional.getId(), recipientEmail);
        } catch (Exception e) {
            log.error("[Briefing] Error enviando email briefing a {}: {}", recipientEmail, e.getMessage());
        }
    }

    private String extractFirstName(String fullName) {
        if (fullName == null || fullName.isBlank()) return "profesional";
        return fullName.split("\\s+")[0];
    }
}

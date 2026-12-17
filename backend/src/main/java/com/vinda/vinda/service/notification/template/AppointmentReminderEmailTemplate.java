package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.util.PhoneUtils;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;

/**
 * HTML email template for appointment-reminder notifications (N hours before).
 * Implements Template Method Pattern.
 *
 * Recipients: client (bookedByUser email, fallback to ClientProfile).
 * Trigger:    NotificationReminderServiceImpl.sendClientReminder() — scheduled N hours before.
 * Contains:   Date/time/service/business details + WhatsApp CTA button if business has phone.
 *
 * The heading is dynamic:
 *   - hoursBefore >= 20  → "turno mañana"
 *   - hoursBefore == 1   → "turno en 1 hora"
 *   - otherwise          → "turno en X horas"
 */
@Component
public class AppointmentReminderEmailTemplate implements EmailTemplate {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public String buildSubject(Appointment appointment) {
        // Default fallback (no hoursBefore) — generic subject
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "tu estudio";
        return "Recordatorio de turno — " + businessName;
    }

    /**
     * Overloaded subject builder that uses the actual hoursBefore value.
     * Called by EmailNotificationServiceImpl.sendAppointmentReminder(appointment, hoursBefore).
     */
    public String buildSubject(Appointment appointment, int hoursBefore) {
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "tu estudio";
        return "Recordatorio de turno (" + resolveTimeLabel(hoursBefore) + ") — " + businessName;
    }

    @Override
    public String buildBody(Appointment appointment, Object... context) {
        // Extract hoursBefore from context if provided; default to 24 (legacy callers)
        int hoursBefore = 24;
        if (context != null && context.length > 0 && context[0] instanceof Number) {
            hoursBefore = ((Number) context[0]).intValue();
        }

        String clientName   = resolveClientName(appointment);
        String serviceName  = appointment.getService() != null
                ? appointment.getService().getName() : "tu servicio";
        String dateStr      = resolveDate(appointment);
        String timeStr      = resolveTime(appointment);
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "el estudio";
        String branchName   = appointment.getBranch() != null
                ? appointment.getBranch().getName() : null;

        // WhatsApp link — only if the business has a phone number configured
        String businessPhone = null;
        if (appointment.getBranch() != null) {
            businessPhone = appointment.getBranch().getPhone();
        }
        if ((businessPhone == null || businessPhone.isBlank()) && appointment.getCompany() != null) {
            businessPhone = appointment.getCompany().getPhone();
        }
        String waUrl = PhoneUtils.buildClientToBusinessUrl(businessPhone, businessName, dateStr, timeStr);

        // Dynamic heading and greeting based on actual hoursBefore
        String timeLabel   = resolveTimeLabel(hoursBefore);
        String headingText = "Recordatorio: " + timeLabel;
        String greetingText;
        if (hoursBefore >= 20) {
            greetingText = "Hola " + clientName + ", te recordamos tu turno programado para mañana.";
        } else if (hoursBefore == 1) {
            greetingText = "Hola " + clientName + ", tu turno comienza en 1 hora.";
        } else {
            greetingText = "Hola " + clientName + ", tu turno comienza en " + hoursBefore + " horas.";
        }

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading(headingText));
        body.append(BaseEmailLayout.paragraph(greetingText));

        // Appointment details box
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Fecha", dateStr));
        details.append(BaseEmailLayout.detailRow("Hora", timeStr));
        details.append(BaseEmailLayout.detailRow("Negocio", businessName
                + (branchName != null && !branchName.isBlank() ? " — " + branchName : "")));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        // WhatsApp CTA button (primary action if available)
        if (waUrl != null) {
            body.append(BaseEmailLayout.ctaButton("Contactar por WhatsApp", waUrl));
        }

        body.append(BaseEmailLayout.paragraph(
                "Si necesitás cancelar o reprogramar, contactá directamente al negocio."));

        String preheader = "Tu turno en " + businessName + " es el " + dateStr + " a las " + timeStr + ". ¡No te olvides!";
        return BaseEmailLayout.wrap(preheader, body.toString());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    /**
     * Returns a human-readable time label for the reminder.
     * Examples: "mañana", "en 2 horas", "en 1 hora"
     */
    private String resolveTimeLabel(int hoursBefore) {
        if (hoursBefore >= 20) return "turno mañana";
        if (hoursBefore == 1) return "turno en 1 hora";
        return "turno en " + hoursBefore + " horas";
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private String resolveDate(Appointment appointment) {
        if (appointment.getDate() != null) {
            return appointment.getDate().format(DATE_FMT);
        }
        if (appointment.getStartAt() != null) {
            return appointment.getStartAt().toLocalDate().format(DATE_FMT);
        }
        return "";
    }

    private String resolveTime(Appointment appointment) {
        if (appointment.getStartTime() != null) {
            return appointment.getStartTime().format(TIME_FMT);
        }
        if (appointment.getStartAt() != null) {
            return appointment.getStartAt().toLocalTime().format(TIME_FMT);
        }
        return "";
    }

    private String resolveClientName(Appointment appointment) {
        if (appointment.getBookedForFamilyMember() != null
                && appointment.getBookedForFamilyMember().getName() != null) {
            return appointment.getBookedForFamilyMember().getName();
        }
        if (appointment.getClient() != null) {
            return appointment.getClient().getFullName();
        }
        if (appointment.getClientName() != null && !appointment.getClientName().isBlank()) {
            return appointment.getClientName();
        }
        return "cliente";
    }
}

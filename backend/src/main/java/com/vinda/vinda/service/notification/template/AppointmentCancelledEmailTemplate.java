package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.enums.AppointmentActor;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;

/**
 * HTML email template for appointment-cancelled notifications.
 * Implements Template Method Pattern.
 *
 * Recipients: client (via ParticipantExtractor in EmailNotificationServiceImpl).
 * Trigger:    AppointmentEventListener on AppointmentCancelledEvent.
 * Context[0]: AppointmentActor cancelledBy (optional). Refactor 2026-04-27.
 */
@Component
public class AppointmentCancelledEmailTemplate implements EmailTemplate {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public String buildSubject(Appointment appointment) {
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "VINDA";
        return "Turno cancelado — " + businessName;
    }

    @Override
    public String buildBody(Appointment appointment, Object... context) {
        String clientName       = getClientName(appointment);
        String professionalName = getProfessionalName(appointment);
        String serviceName      = appointment.getService() != null
                ? appointment.getService().getName() : "Servicio";
        String businessName     = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "el negocio";
        String dateStr          = resolveDate(appointment);
        String timeStr          = resolveTime(appointment);
        AppointmentActor cancelledBy = context.length > 0 ? (AppointmentActor) context[0] : null;

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("Turno cancelado"));

        String cancellerText = buildCancellerText(cancelledBy);
        body.append(BaseEmailLayout.paragraph(
                "Hola " + clientName + ", " + cancellerText));

        // Cancelled appointment details box
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Profesional", professionalName));
        details.append(BaseEmailLayout.detailRow("Fecha", dateStr));
        details.append(BaseEmailLayout.detailRow("Hora", timeStr));
        if (appointment.getCancellationReason() != null
                && !appointment.getCancellationReason().isBlank()) {
            details.append(BaseEmailLayout.detailRow(
                    "Motivo", appointment.getCancellationReason()));
        }
        body.append(BaseEmailLayout.infoBox(details.toString()));

        body.append(BaseEmailLayout.paragraph(
                "Si querés reprogramar, podés reservar un nuevo turno directamente en " + businessName + "."));

        return BaseEmailLayout.wrap(
                "Tu turno del " + dateStr + " en " + businessName + " fue cancelado",
                body.toString());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private String buildCancellerText(AppointmentActor cancelledBy) {
        // Refactor 2026-04-27: AppointmentActor reemplaza UserRole. Si el negocio canceló
        // (OWNER/PROFESSIONAL/SYSTEM), copy distinto que si lo hizo el cliente.
        if (cancelledBy == AppointmentActor.OWNER
                || cancelledBy == AppointmentActor.PROFESSIONAL
                || cancelledBy == AppointmentActor.SYSTEM) {
            return "te informamos que el negocio canceló tu turno.";
        }
        // CLIENT cancelled o unknown
        return "te confirmamos la cancelación de tu turno.";
    }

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

    private String getProfessionalName(Appointment appointment) {
        if (appointment.getProfessional() != null) {
            return appointment.getProfessional().getFullName();
        }
        return "Profesional";
    }

    private String getClientName(Appointment appointment) {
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

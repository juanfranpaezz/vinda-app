package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.enums.AppointmentModality;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;

/**
 * HTML email template for appointment-rescheduled notifications.
 * Implements Template Method Pattern.
 *
 * Recipients: client (via ParticipantExtractor in EmailNotificationServiceImpl).
 * Trigger:    AppointmentEventListener on AppointmentRescheduledEvent.
 * Context[0]: LocalDateTime oldStartAt (optional).
 * Context[1]: LocalDateTime oldEndAt (optional — unused in body, kept for future).
 */
@Component
public class AppointmentRescheduledEmailTemplate implements EmailTemplate {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public String buildSubject(Appointment appointment) {
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "VINDA";
        return "Tu turno fue reprogramado — " + businessName;
    }

    @Override
    public String buildBody(Appointment appointment, Object... context) {
        String clientName       = getClientName(appointment);
        String professionalName = getProfessionalName(appointment);
        String serviceName      = appointment.getService() != null
                ? appointment.getService().getName() : "Servicio";
        String businessName     = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "el negocio";
        String newDateStr       = resolveDate(appointment);
        String newTimeStr       = resolveTime(appointment);
        long   durationMin      = calcDuration(appointment);

        LocalDateTime oldStartAt = context.length > 0 ? (LocalDateTime) context[0] : null;
        String oldDateStr = oldStartAt != null
                ? oldStartAt.toLocalDate().format(DATE_FMT) : null;
        String oldTimeStr = oldStartAt != null
                ? oldStartAt.toLocalTime().format(TIME_FMT) : null;

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("Tu turno fue reprogramado"));

        body.append(BaseEmailLayout.paragraph(
                "Hola " + clientName + ", el siguiente turno fue reprogramado en " + businessName + "."));

        // Old vs new time comparison
        if (oldDateStr != null) {
            StringBuilder before = new StringBuilder();
            before.append(BaseEmailLayout.detailRow("Fecha anterior", oldDateStr));
            before.append(BaseEmailLayout.detailRow("Hora anterior", oldTimeStr));
            body.append(BaseEmailLayout.infoBox(before.toString()));
            body.append(BaseEmailLayout.divider());
        }

        // New appointment details
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Profesional", professionalName));
        details.append(BaseEmailLayout.detailRow("Nueva fecha", newDateStr));
        details.append(BaseEmailLayout.detailRow("Nueva hora", newTimeStr));
        if (durationMin > 0) {
            details.append(BaseEmailLayout.detailRow("Duración", durationMin + " minutos"));
        }
        details.append(BaseEmailLayout.detailRow("Modalidad", formatModality(appointment.getModality())));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        if (appointment.getModality() == AppointmentModality.VIRTUAL) {
            body.append(BaseEmailLayout.paragraph(
                    "Es un turno virtual. Tu profesional te compartirá el enlace o medio de contacto."));
        }

        body.append(BaseEmailLayout.paragraph(
                "Si esto no es correcto o necesitás cancelar, contactá directamente a " + businessName + "."));

        String preheader = "Tu turno en " + businessName + " fue reprogramado para el "
                + newDateStr + " a las " + newTimeStr;
        return BaseEmailLayout.wrap(preheader, body.toString());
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

    private long calcDuration(Appointment appointment) {
        if (appointment.getStartAt() != null && appointment.getEndAt() != null) {
            return java.time.Duration.between(appointment.getStartAt(), appointment.getEndAt()).toMinutes();
        }
        if (appointment.getStartTime() != null && appointment.getEndTime() != null) {
            return java.time.Duration.between(appointment.getStartTime(), appointment.getEndTime()).toMinutes();
        }
        return 0;
    }

    private String formatModality(AppointmentModality modality) {
        if (modality == null) return "Presencial";
        return modality == AppointmentModality.IN_PERSON ? "Presencial" : "Virtual";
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

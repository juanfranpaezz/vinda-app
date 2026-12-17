package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.enums.AppointmentModality;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;

/**
 * HTML email template for appointment-created notifications.
 * Implements Template Method Pattern.
 *
 * Recipients: client (via ParticipantExtractor in EmailNotificationServiceImpl).
 * Trigger:    AppointmentEventListener on AppointmentCreatedEvent.
 */
@Component
public class AppointmentCreatedEmailTemplate implements EmailTemplate {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm");

    @Override
    public String buildSubject(Appointment appointment) {
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "VINDA";
        return "Turno confirmado — " + businessName;
    }

    @Override
    public String buildBody(Appointment appointment, Object... context) {
        String clientName    = getClientName(appointment);
        String professionalName = getProfessionalName(appointment);
        String serviceName   = appointment.getService() != null
                ? appointment.getService().getName() : "Servicio";
        String businessName  = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "el negocio";
        String branchName    = appointment.getBranch() != null
                ? appointment.getBranch().getName() : null;
        String dateStr       = resolveDate(appointment);
        String timeStr       = resolveTime(appointment);
        long   durationMin   = calcDuration(appointment);
        String modality      = formatModality(appointment.getModality());

        StringBuilder body = new StringBuilder();

        // Greeting
        body.append(BaseEmailLayout.heading("¡Hola, " + clientName + "! Tu turno está confirmado."));

        body.append(BaseEmailLayout.paragraph(
                "Te confirmamos tu reserva en " + businessName + ". "
                + "A continuación encontrás los detalles de tu turno."));

        // Appointment details box
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Profesional", professionalName));
        details.append(BaseEmailLayout.detailRow("Fecha", dateStr));
        // Multi-TZ V1.0: si la sucursal tiene timezone explícito, mostrámoslo junto a la hora
        // para evitar no-shows de clientes internacionales (Laura argentina con pacientes USA/Spain).
        // El email no puede convertir a la TZ del cliente (no la sabe), pero deja clarísimo el huso
        // del negocio. Frontend ya hace dual-display al renderizar el calendar.
        details.append(BaseEmailLayout.detailRow("Hora", timeStr + resolveTimezoneSuffix(appointment)));
        details.append(BaseEmailLayout.detailRow("Duración", durationMin + " minutos"));
        if (branchName != null && !branchName.isBlank()) {
            details.append(BaseEmailLayout.detailRow("Sede", branchName));
        }
        details.append(BaseEmailLayout.detailRow("Modalidad", modality));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        if (appointment.getModality() == AppointmentModality.VIRTUAL) {
            // CRIT-02 (B5 2026-04-25): meeting link must render as real <a href> via ctaButton,
            // NOT as paragraph() text — paragraph escapes HTML, so the URL would appear literal.
            // Test: AppointmentCreatedEmailTemplateTest$MeetingLinkRenderingTests.
            String streamingUrl = appointment.getStreamingUrl();
            if (streamingUrl != null && !streamingUrl.isBlank()) {
                body.append(BaseEmailLayout.paragraph(
                        "Es un turno virtual. Hacé clic en el botón para unirte a la sesión."));
                body.append(BaseEmailLayout.ctaButton("Unirse a la sesión virtual", streamingUrl));
            } else {
                body.append(BaseEmailLayout.paragraph(
                        "Es un turno virtual. Tu profesional te compartirá el enlace o medio de contacto."));
            }
        }

        body.append(BaseEmailLayout.paragraph(
                "Si necesitás cancelar o reprogramar, por favor contactá directamente al negocio."));

        return BaseEmailLayout.wrap(
                "Tu turno en " + businessName + " está confirmado para el " + dateStr + " a las " + timeStr,
                body.toString());
    }

    // ── N-35: Professional notification ──────────────────────────────────────

    /**
     * Email subject for the professional notification on new booking.
     */
    public String buildSubjectForProfessional(Appointment appointment) {
        String clientName = getClientName(appointment);
        return "Nuevo turno: " + clientName;
    }

    /**
     * Email body for the professional notification on new booking.
     */
    public String buildBodyForProfessional(Appointment appointment) {
        String professionalName = getProfessionalName(appointment);
        String clientName       = getClientName(appointment);
        String serviceName      = appointment.getService() != null
                ? appointment.getService().getName() : "Servicio";
        String businessName     = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "tu negocio";
        String dateStr          = resolveDate(appointment);
        String timeStr          = resolveTime(appointment);
        long   durationMin      = calcDuration(appointment);

        StringBuilder body = new StringBuilder();
        body.append(BaseEmailLayout.heading("¡Hola, " + professionalName + "! Tenés un nuevo turno."));
        body.append(BaseEmailLayout.paragraph(
                "Se acaba de reservar un turno para vos en " + businessName + "."));

        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Cliente", clientName));
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Fecha", dateStr));
        details.append(BaseEmailLayout.detailRow("Hora", timeStr));
        if (durationMin > 0) {
            details.append(BaseEmailLayout.detailRow("Duración", durationMin + " minutos"));
        }
        body.append(BaseEmailLayout.infoBox(details.toString()));

        body.append(BaseEmailLayout.paragraph(
                "Podés ver todos tus turnos del día en la agenda de VINDA."));

        return BaseEmailLayout.wrap(
                "Nuevo turno de " + clientName + " el " + dateStr + " a las " + timeStr,
                body.toString());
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

    /**
     * Devuelve un sufijo legible para concatenar a la hora del email cuando la sucursal
     * tiene una timezone significativa (no-Argentina o virtual con TZ explícita). Para
     * empresas locales AR retornamos "" — el dato no agrega valor y satura el email.
     *
     * Ej: " hora Argentina", " hora New York", " (Europe/Madrid)".
     * Mantenemos el formato amigable (no IANA raw) en el caso conocido AR.
     */
    private String resolveTimezoneSuffix(Appointment appointment) {
        if (appointment.getBranch() == null) return "";
        String tz = appointment.getBranch().getTimezone();
        if (tz == null || tz.isBlank()) return "";
        // Negocio argentino: dejamos el sufijo "hora Argentina" para que clientes en otras TZ
        // tengan al menos un anchor textual al recibir el mail (no podemos saber su TZ desde el server).
        if (tz.startsWith("America/Argentina/")) {
            return " hora Argentina";
        }
        // Otros TZ: mostramos el último segmento legible (ej. "Madrid", "New_York" → "New York")
        String last = tz.contains("/") ? tz.substring(tz.lastIndexOf('/') + 1) : tz;
        return " hora " + last.replace('_', ' ');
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

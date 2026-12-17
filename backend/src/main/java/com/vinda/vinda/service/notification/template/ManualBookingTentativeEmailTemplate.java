package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import org.springframework.stereotype.Component;

import java.time.format.DateTimeFormatter;

/**
 * HTML email template for manual-confirmation bookings (Flujo Laura V1.0).
 *
 * Trigger: AppointmentEventListener → EmailNotificationService.sendManualBookingTentative()
 * cuando appointment.isManualPendingConfirm()=true (la coordinadora confirma manualmente).
 *
 * Bug F1 (CEO 2026-05-23 voto A): el template AppointmentCreatedEmailTemplate hardcodea
 * "Turno confirmado" en subject + body. Para reservas PENDING manual, ese copy es FALSO —
 * el turno NO está confirmado hasta que la coordinadora (Andy) llame al cliente.
 * Si la cliente lee "confirmado" y se presenta sin que Andy confirme → trust break grave
 * (caso María paciente ansiosa primera vez con Laura).
 *
 * Coherencia con frontend: BookingSuccessTentative.jsx muestra al cliente en pantalla
 * "Recibimos tu reserva — en proceso" + el postBookingMessage del owner + datos de coordinador.
 * Este email replica el mismo mensaje y datos en el inbox del cliente.
 *
 * UX-LOCK: NO usa palabra "confirmado" en TODO el cuerpo. El coordinatorWhatsapp se
 * renderiza como TEXTO PLANO (no link clickeable wa.me) per UX-LOCK Sub-D 2026-05-22 —
 * la coordinadora controla cuándo iniciar contacto, no el cliente.
 */
@Component
public class ManualBookingTentativeEmailTemplate implements EmailTemplate {

    private static final DateTimeFormatter DATE_FMT =
            DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT =
            DateTimeFormatter.ofPattern("HH:mm");

    /**
     * Subject: explícitamente NO usa "confirmado". Variante "en proceso" replica
     * el copy del frontend BookingSuccessTentative (coherencia cross-channel).
     */
    @Override
    public String buildSubject(Appointment appointment) {
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "VINDA";
        return "Recibimos tu reserva — en proceso";
    }

    /**
     * Body: usa Company.postBookingMessage como copy principal del owner (literal),
     * cae a copy genérico si está null. Datos del turno en infoBox + datos del
     * coordinador (nombre + WhatsApp como TEXTO, NO link).
     */
    @Override
    public String buildBody(Appointment appointment, Object... context) {
        String clientName       = getClientName(appointment);
        String serviceName      = appointment.getService() != null
                ? appointment.getService().getName() : "Servicio";
        Company company         = appointment.getCompany();
        String businessName     = company != null ? company.getName() : "el negocio";
        String professionalName = getProfessionalName(appointment);
        String dateStr          = resolveDate(appointment);
        String timeStr          = resolveTime(appointment);
        // postBookingMessage es speech configurable del owner (Company.postBookingMessage TEXT max 2000).
        // Si está null → fallback a copy genérico VINDA.
        String postBookingMsg   = company != null && company.getPostBookingMessage() != null
                && !company.getPostBookingMessage().isBlank()
                ? company.getPostBookingMessage()
                : "Recibimos tu solicitud de reserva. En las próximas 24 horas hábiles, "
                + "el equipo se va a contactar para confirmar tu turno y coordinar los detalles.";
        String coordinatorName  = company != null ? company.getCoordinatorName() : null;
        String coordinatorWa    = company != null ? company.getCoordinatorWhatsapp() : null;

        StringBuilder body = new StringBuilder();

        // Greeting — explícitamente NO "tu turno está confirmado"
        body.append(BaseEmailLayout.heading("¡Hola, " + clientName + "! Recibimos tu reserva."));

        // Copy literal del owner (postBookingMessage) — usado verbatim sin agregar texto VINDA propio.
        // R-46 (defensa marca propietaria): el owner controla el speech post-reserva; VINDA no agrega
        // texto que confunda al cliente sobre el estado real del turno.
        body.append(BaseEmailLayout.paragraph(postBookingMsg));

        // Detail box — datos del turno solicitado (NO confirmado).
        // Header del box: "Datos de tu reserva pendiente" — refuerza estado real.
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        if (professionalName != null && !professionalName.isBlank()) {
            details.append(BaseEmailLayout.detailRow("Profesional", professionalName));
        }
        if (!dateStr.isEmpty()) {
            details.append(BaseEmailLayout.detailRow("Fecha solicitada", dateStr));
        }
        if (!timeStr.isEmpty()) {
            details.append(BaseEmailLayout.detailRow("Hora solicitada",
                    timeStr + resolveTimezoneSuffix(appointment)));
        }
        body.append(BaseEmailLayout.infoBox(details.toString()));

        // Sección coordinador — UX-LOCK Sub-D 2026-05-22:
        // WhatsApp se muestra como TEXTO (no link wa.me clickeable). Razón: la coordinadora
        // controla cuándo iniciar contacto — si el cliente puede clickear y mandar mensaje sin
        // contexto, rompe el flujo de Andy llamando primero (ver PO Configuración Manual Sub-D).
        // Caso real: María ansiosa clickea wa.me y manda 3 mensajes seguidos → Andy se interrumpe
        // del flujo + María queda en limbo si Andy no responde de inmediato.
        if (coordinatorName != null && !coordinatorName.isBlank()) {
            body.append(BaseEmailLayout.divider());
            body.append(BaseEmailLayout.heading("¿Quién te va a contactar?"));
            StringBuilder coordDetails = new StringBuilder();
            coordDetails.append(BaseEmailLayout.detailRow("Coordinador/a", coordinatorName));
            if (coordinatorWa != null && !coordinatorWa.isBlank()) {
                // UX-LOCK Sub-D: TEXTO plano, NO ctaButton ni href wa.me. El cliente lo guarda
                // como contacto pero NO inicia conversación — Andy llama primero.
                coordDetails.append(BaseEmailLayout.detailRow("WhatsApp", coordinatorWa));
            }
            body.append(BaseEmailLayout.infoBox(coordDetails.toString()));
        }

        body.append(BaseEmailLayout.paragraph(
                "Si necesitás cancelar tu reserva o tenés alguna duda, esperá a que el equipo "
                + "se contacte y comentalo en ese momento."));

        // Preheader (inbox preview text) — replica el subject "en proceso".
        return BaseEmailLayout.wrap(
                "Recibimos tu reserva en " + businessName + " — el equipo se contacta pronto",
                body.toString());
    }

    // ── helpers (paralelos a AppointmentCreatedEmailTemplate; código duplicado por
    //    simplicidad — los templates son aplanados sin herencia para que cada uno sea
    //    auto-contenido. Refactor a util compartido = deuda V1.1 si emergen más templates) ─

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

    private String resolveTimezoneSuffix(Appointment appointment) {
        if (appointment.getBranch() == null) return "";
        String tz = appointment.getBranch().getTimezone();
        if (tz == null || tz.isBlank()) return "";
        if (tz.startsWith("America/Argentina/")) {
            return " hora Argentina";
        }
        String last = tz.contains("/") ? tz.substring(tz.lastIndexOf('/') + 1) : tz;
        return " hora " + last.replace('_', ' ');
    }

    private String getProfessionalName(Appointment appointment) {
        if (appointment.getProfessional() != null) {
            return appointment.getProfessional().getFullName();
        }
        return null;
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

package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

/**
 * Email template sent to the OWNER (Laura) when a client's remaining balance payment FAILS.
 *
 * Trigger: MercadoPagoPaymentServiceImpl.sendPaymentNotifications() on REJECTED for remaining payment.
 * Recipient: the company owner (owner email from Company.owner.email).
 * Sender: billing@vinda.app (billing alerts — same sender as trial emails so owner sees it clearly).
 * Tone: alert / actionable — owner needs to know immediately to decide (cancel, call client, waive).
 *
 * LF-3 (2026-04-28) — V1.0 EMAIL ONLY (no WhatsApp — CEO directiva Punto 2=A).
 *
 * Owner alert identity: this is a REVENUE alert. Cobro fallido = revenue perdido potencial.
 * The email is intentionally direct and specific (client name, date, amount) so Laura can
 * act without opening the dashboard.
 */
@Component
public class RemainingPaymentFailedOwnerEmailTemplate {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");
    private static final String DASHBOARD_URL = "https://vinda.app/owner/appointments";

    public String buildSubject(Appointment appointment) {
        String clientName = appointment.getClientName() != null
                ? appointment.getClientName() : "un cliente";
        return "Cobro fallido: " + clientName + " no pagó el saldo";
    }

    /**
     * Builds the remaining-payment-failed alert email for the owner.
     *
     * @param appointment   the appointment with a failed remaining payment
     * @param failedAmount  the amount that was NOT collected
     * @return complete HTML string
     */
    public String buildBody(Appointment appointment, BigDecimal failedAmount) {
        String clientName   = appointment.getClientName() != null ? appointment.getClientName() : "El cliente";
        String serviceName  = appointment.getService() != null ? appointment.getService().getName() : "el servicio";
        String dateStr      = resolveDate(appointment);
        String timeStr      = resolveTime(appointment);
        String amountStr    = formatAmount(failedAmount);

        // Resolve owner first name for greeting — owner may be null in edge cases
        String ownerGreeting = "Hola!";
        if (appointment.getCompany() != null && appointment.getCompany().getOwner() != null) {
            String fullName = appointment.getCompany().getOwner().getFullName();
            if (fullName != null && !fullName.isBlank()) {
                String firstName = fullName.trim();
                int space = firstName.indexOf(' ');
                ownerGreeting = "Hola, " + (space > 0 ? firstName.substring(0, space) : firstName) + "!";
            }
        }

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading(ownerGreeting));
        body.append(BaseEmailLayout.paragraph(
                "El cobro del saldo restante de " + BaseEmailLayout.escapeHtml(clientName)
                + " no pudo procesarse."));

        // Appointment and failure details
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Cliente", clientName));
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Fecha turno", dateStr));
        details.append(BaseEmailLayout.detailRow("Hora turno", timeStr));
        details.append(BaseEmailLayout.detailRow("Saldo no cobrado", "$ " + amountStr));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        body.append(BaseEmailLayout.paragraph(
                "Podés revisar el turno desde tu panel y decidir si cancelarlo, "
                + "contactar al cliente para regularizar, o dejarlo como está."));

        body.append(BaseEmailLayout.ctaButton("Ver turno en panel", DASHBOARD_URL));

        body.append(BaseEmailLayout.divider());

        body.append(BaseEmailLayout.note(
                "Este alerta se envió automáticamente porque el pago fue rechazado por MercadoPago. "
                + "Si ya lo resolviste con el cliente, ignorá este email."));

        String preheader = "Cobro fallido: " + clientName + " — saldo $ " + amountStr
                + " no cobrado. Turno " + dateStr + " " + timeStr + ".";
        return BaseEmailLayout.wrap(preheader, body.toString());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private String resolveDate(Appointment appointment) {
        if (appointment.getDate() != null) return appointment.getDate().format(DATE_FMT);
        if (appointment.getStartAt() != null) return appointment.getStartAt().toLocalDate().format(DATE_FMT);
        return "";
    }

    private String resolveTime(Appointment appointment) {
        if (appointment.getStartTime() != null) return appointment.getStartTime().format(TIME_FMT);
        if (appointment.getStartAt() != null) return appointment.getStartAt().toLocalTime().format(TIME_FMT);
        return "";
    }

    private String formatAmount(BigDecimal amount) {
        if (amount == null) return "0";
        return String.format("%,.0f", amount.doubleValue()).replace(",", ".");
    }
}

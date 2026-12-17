package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

/**
 * Email template sent to the client when their REMAINING BALANCE (saldo restante) payment
 * is confirmed by MercadoPago.
 *
 * Trigger: MercadoPagoPaymentServiceImpl.sendPaymentNotifications() on APPROVED for remaining payment.
 * Recipient: the client (bookedByUser or ClientProfile email).
 * Sender: noreply@vinda.app (appointment flow — not billing).
 *
 * LF-3 (2026-04-28) — V1.0 EMAIL ONLY (no WhatsApp — CEO directiva Punto 2=A).
 */
@Component
public class RemainingPaymentSuccessEmailTemplate {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    public String buildSubject(Appointment appointment) {
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "el negocio";
        return "Pago completo confirmado — " + businessName;
    }

    /**
     * Builds the remaining-payment-confirmed email body.
     *
     * @param appointment   the appointment whose remaining balance was confirmed
     * @param amountPaid    the remaining amount charged
     * @return complete HTML string
     */
    public String buildBody(Appointment appointment, BigDecimal amountPaid) {
        String clientName   = resolveClientName(appointment);
        String serviceName  = appointment.getService() != null ? appointment.getService().getName() : "tu turno";
        String businessName = appointment.getCompany() != null ? appointment.getCompany().getName() : "el negocio";
        String dateStr      = resolveDate(appointment);
        String timeStr      = resolveTime(appointment);
        String amountStr    = formatAmount(amountPaid);

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("¡Pago completo!"));
        body.append(BaseEmailLayout.paragraph(
                "Hola, " + BaseEmailLayout.escapeHtml(clientName)
                + "! El saldo restante de tu turno fue pagado exitosamente."));

        // Payment summary box
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Negocio", businessName));
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Fecha", dateStr));
        details.append(BaseEmailLayout.detailRow("Hora", timeStr));
        details.append(BaseEmailLayout.detailRow("Saldo pagado", "$ " + amountStr));
        body.append(BaseEmailLayout.infoBox(details.toString()));

        body.append(BaseEmailLayout.paragraph(
                "Tu turno está confirmado y el pago total está acreditado. ¡Nos vemos el " + dateStr + "!"));

        body.append(BaseEmailLayout.note(
                "Si tenés alguna pregunta, contactá directamente al negocio."));

        String preheader = "Pago completo de $ " + amountStr + " confirmado para tu turno en "
                + businessName + " el " + dateStr + ".";
        return BaseEmailLayout.wrap(preheader, body.toString());
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private String resolveClientName(Appointment appointment) {
        if (appointment.getBookedForFamilyMember() != null
                && appointment.getBookedForFamilyMember().getName() != null) {
            return appointment.getBookedForFamilyMember().getName();
        }
        if (appointment.getClient() != null && appointment.getClient().getFullName() != null) {
            return appointment.getClient().getFullName();
        }
        if (appointment.getClientName() != null && !appointment.getClientName().isBlank()) {
            return appointment.getClientName();
        }
        return "cliente";
    }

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

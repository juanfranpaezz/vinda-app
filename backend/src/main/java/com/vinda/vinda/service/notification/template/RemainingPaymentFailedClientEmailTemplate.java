package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

/**
 * Email template sent to the CLIENT when their remaining balance (saldo restante) payment FAILS.
 *
 * Trigger: MercadoPagoPaymentServiceImpl.sendPaymentNotifications() on REJECTED for remaining payment.
 * Recipient: the client (bookedByUser or ClientProfile email).
 * Sender: noreply@vinda.app (appointment flow — not billing).
 * Tone: clear / actionable — client needs to pay or contact the business. No panic.
 *
 * LF-3 (2026-04-28) — V1.0 EMAIL ONLY (no WhatsApp — CEO directiva Punto 2=A).
 *
 * Race condition note: this email is sent fire-and-forget AFTER the webhook status is persisted.
 * If the webhook fires and the email service is down, the email is lost (accepted V1.0 — no retry queue).
 * The in-app PAYMENT_FAILED notification is sent in parallel via RealTimeNotificationService.
 */
@Component
public class RemainingPaymentFailedClientEmailTemplate {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    public String buildSubject(Appointment appointment) {
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "el negocio";
        return "Problema con el pago de tu turno — " + businessName;
    }

    /**
     * Builds the remaining-payment-failed email body for the client.
     *
     * @param appointment   the appointment with a failed remaining payment
     * @param pendingAmount the amount that was NOT collected (so client knows how much to pay)
     * @return complete HTML string
     */
    public String buildBody(Appointment appointment, BigDecimal pendingAmount) {
        String clientName   = resolveClientName(appointment);
        String serviceName  = appointment.getService() != null ? appointment.getService().getName() : "tu turno";
        String businessName = appointment.getCompany() != null ? appointment.getCompany().getName() : "el negocio";
        String dateStr      = resolveDate(appointment);
        String timeStr      = resolveTime(appointment);
        String amountStr    = formatAmount(pendingAmount);

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("No pudimos cobrar el saldo de tu turno"));
        body.append(BaseEmailLayout.paragraph(
                "Hola, " + BaseEmailLayout.escapeHtml(clientName)
                + ". El cobro del saldo restante de tu turno no pudo procesarse."));

        // Appointment details box
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Negocio", businessName));
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Fecha", dateStr));
        details.append(BaseEmailLayout.detailRow("Hora", timeStr));
        if (pendingAmount != null && pendingAmount.compareTo(BigDecimal.ZERO) > 0) {
            details.append(BaseEmailLayout.detailRow("Saldo pendiente", "$ " + amountStr));
        }
        body.append(BaseEmailLayout.infoBox(details.toString()));

        body.append(BaseEmailLayout.paragraph(
                "Esto puede ocurrir si la tarjeta no tiene fondos suficientes, venció o fue bloqueada. "
                + "Contactá directamente al negocio para regularizar el pago y confirmar tu turno."));

        body.append(BaseEmailLayout.note(
                "Si ya resolviste el problema con el negocio, ignorá este mensaje."));

        String preheader = "El cobro del saldo de tu turno en " + businessName
                + " el " + dateStr + " no pudo procesarse. Contactá al negocio.";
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

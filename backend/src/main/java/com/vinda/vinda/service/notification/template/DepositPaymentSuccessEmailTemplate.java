package com.vinda.vinda.service.notification.template;

import com.vinda.vinda.model.entity.Appointment;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.time.format.DateTimeFormatter;

/**
 * Email template sent to the client when their DEPOSIT (seña) payment is confirmed by MercadoPago.
 *
 * Trigger: MercadoPagoPaymentServiceImpl.sendPaymentNotifications() on APPROVED + depositType=DEPOSIT.
 * Recipient: the client (bookedByUser or ClientProfile email).
 * Sender: noreply@vinda.app (appointment flow — not billing).
 *
 * LF-3 (2026-04-28) — V1.0 EMAIL ONLY (no WhatsApp — CEO directiva Punto 2=A).
 */
@Component
public class DepositPaymentSuccessEmailTemplate {

    private static final DateTimeFormatter DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter TIME_FMT = DateTimeFormatter.ofPattern("HH:mm");

    public String buildSubject(Appointment appointment) {
        String businessName = appointment.getCompany() != null
                ? appointment.getCompany().getName() : "el negocio";
        return "Seña confirmada — " + businessName;
    }

    /**
     * Builds the deposit-confirmed email body.
     *
     * @param appointment       the appointment whose deposit was confirmed
     * @param depositAmount     the amount that was charged as deposit (may differ from onlinePaymentAmount
     *                          when showing % context to client)
     * @param remainingAmount   the remaining balance the client will pay later (null = no remaining)
     * @return complete HTML string
     */
    public String buildBody(Appointment appointment, BigDecimal depositAmount, BigDecimal remainingAmount) {
        String clientName   = resolveClientName(appointment);
        String serviceName  = appointment.getService() != null ? appointment.getService().getName() : "tu turno";
        String businessName = appointment.getCompany() != null ? appointment.getCompany().getName() : "el negocio";
        String dateStr      = resolveDate(appointment);
        String timeStr      = resolveTime(appointment);

        String depositStr   = formatAmount(depositAmount);

        StringBuilder body = new StringBuilder();

        body.append(BaseEmailLayout.heading("¡Seña recibida!"));
        body.append(BaseEmailLayout.paragraph(
                "Hola, " + BaseEmailLayout.escapeHtml(clientName) + "! Tu seña fue confirmada exitosamente."));

        // Payment summary box
        StringBuilder details = new StringBuilder();
        details.append(BaseEmailLayout.detailRow("Negocio", businessName));
        details.append(BaseEmailLayout.detailRow("Servicio", serviceName));
        details.append(BaseEmailLayout.detailRow("Fecha", dateStr));
        details.append(BaseEmailLayout.detailRow("Hora", timeStr));
        details.append(BaseEmailLayout.detailRow("Seña abonada", "$ " + depositStr));
        if (remainingAmount != null && remainingAmount.compareTo(BigDecimal.ZERO) > 0) {
            details.append(BaseEmailLayout.detailRow("Saldo restante", "$ " + formatAmount(remainingAmount)));
        }
        body.append(BaseEmailLayout.infoBox(details.toString()));

        if (remainingAmount != null && remainingAmount.compareTo(BigDecimal.ZERO) > 0) {
            // LF-3: inform client that remaining balance will be charged before the appointment
            body.append(BaseEmailLayout.paragraph(
                    "El saldo restante ($ " + formatAmount(remainingAmount)
                    + ") se cobrará automáticamente antes de tu turno. "
                    + "Cuando esté disponible el link de pago, te lo enviaremos por email."));
        }

        body.append(BaseEmailLayout.note(
                "Si tenés alguna pregunta, contactá directamente al negocio."));

        String preheader = "Seña de $ " + depositStr + " confirmada para tu turno en " + businessName
                + " el " + dateStr + ".";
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
        // Format with dot as thousands separator, comma as decimal — AR style
        // Using plain toPlainString + strip trailing zeros for V1.0 simplicity
        return String.format("%,.0f", amount.doubleValue()).replace(",", ".");
    }
}

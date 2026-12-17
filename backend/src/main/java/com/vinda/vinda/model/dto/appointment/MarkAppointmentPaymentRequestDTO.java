package com.vinda.vinda.model.dto.appointment;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Request para registrar o desmarcar el pago manual de un turno (PAGO-01).
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class MarkAppointmentPaymentRequestDTO {

    @NotNull(message = "paid es obligatorio")
    private Boolean paid;

    /**
     * Requerido cuando paid = true. Valores: CASH, CARD, TRANSFER, MERCADO_PAGO, OTHER.
     */
    private String paymentMethod;

    /**
     * Monto opcional.
     */
    private BigDecimal amount;

    /**
     * Tipo de pago en el flujo de confirmación manual (V1.0 Laura).
     * Valores: "DEPOSIT" (seña), "REMAINING" (saldo restante), null = pago único completo.
     * Null = comportamiento legacy PAGO-01 (un solo pago total, campo paymentMethod).
     * Cuando paymentType != null, se persiste en manualPaymentMethodDeposit o
     * manualPaymentMethodRemaining según el tipo.
     */
    private String paymentType;
}

package com.vinda.vinda.model.dto.payment.paypal;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Request body para POST /api/paypal/orders — payload que envía el frontend
 * (Smart Button JS) cuando el cliente arranca el flujo de pago PayPal.
 *
 * <p>El backend deriva la {@code companyId} y la cuenta destinataria (owner vs profesional)
 * desde el {@code appointmentId} — NO se pasa companyId acá para cerrar IDOR
 * (R-04 + R2-IDOR-02). El campo {@code isRemainingPayment} distingue seña (siempre owner)
 * de saldo restante (puede ir al profesional vía split LF-7).
 *
 * @see PaypalOrderDTO response devuelta.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePaypalOrderRequestDTO {

    /** ID del turno que se está pagando. Multi-tenant + ownership validados server-side. */
    @NotNull(message = "appointmentId es requerido")
    private Long appointmentId;

    /**
     * TRUE = saldo restante (intenta split al profesional). FALSE = seña (siempre owner).
     * Si el frontend no lo manda → default false (seña), por compat con clientes viejos.
     */
    @Builder.Default
    private Boolean isRemainingPayment = Boolean.FALSE;
}

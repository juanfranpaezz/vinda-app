package com.vinda.vinda.model.dto.payment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;

/**
 * Response DTO after creating a MercadoPago Checkout Pro preference.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentPreferenceResponseDTO {

    /** MercadoPago preference ID. */
    private String preferenceId;

    /**
     * Redirect URL for Checkout Pro (production).
     * Frontend should redirect the client here to complete the payment.
     */
    private String initPoint;

    /**
     * Redirect URL for Checkout Pro (sandbox/testing).
     */
    private String sandboxInitPoint;

    /**
     * MP M-04: The resolved checkout URL to use — backend picks initPoint or sandboxInitPoint
     * based on the mercadopago.sandbox flag. Frontend should always redirect to this field
     * and ignore initPoint/sandboxInitPoint directly.
     */
    private String checkoutUrl;

    /** Amount that will be charged (deposit or full price). */
    private BigDecimal amount;

    /** Currency code (e.g. ARS). */
    private String currency;

    /** Appointment ID this preference belongs to. */
    private Long appointmentId;
}

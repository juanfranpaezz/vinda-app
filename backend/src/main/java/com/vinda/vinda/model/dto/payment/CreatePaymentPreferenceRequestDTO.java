package com.vinda.vinda.model.dto.payment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import jakarta.validation.constraints.NotNull;

/**
 * Request DTO for creating a MercadoPago Checkout Pro preference.
 * POST /api/payments/create-preference
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreatePaymentPreferenceRequestDTO {

    /** ID of the appointment to pay for. */
    @NotNull(message = "appointmentId es requerido")
    private Long appointmentId;

    /**
     * ID of the company (used to load the correct MP access token).
     * Must match the company that owns the appointment.
     */
    @NotNull(message = "companyId es requerido")
    private Long companyId;
}

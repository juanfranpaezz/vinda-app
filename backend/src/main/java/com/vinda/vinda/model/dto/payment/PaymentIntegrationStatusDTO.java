package com.vinda.vinda.model.dto.payment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response DTO for the MercadoPago connection status of a company.
 * Returned by GET /api/integrations/mercadopago/status?companyId=X
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class PaymentIntegrationStatusDTO {

    /** Whether the company has an active MercadoPago integration. */
    private boolean connected;

    /** MercadoPago user ID of the connected account (null if not connected). */
    private String mpUserId;

    /** Public key for frontend MP SDK initialization (null if not connected). */
    private String publicKey;
}

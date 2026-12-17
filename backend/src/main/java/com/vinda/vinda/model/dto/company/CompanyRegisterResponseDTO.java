package com.vinda.vinda.model.dto.company;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;
import lombok.ToString;

import java.time.LocalDateTime;

/**
 * DTO de respuesta para registro de empresa.
 *
 * Aplica Builder Pattern para construcción flexible.
 *
 * Billing fields added (Fase B 2026-04-19) so SetupComplete.jsx can render:
 *  - trial countdown ("Tu prueba termina en 30 días")
 *  - payment method confirmation card ("Visa •••• 4242 guardada")
 * without an extra round-trip to /api/owner/billing/status.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CompanyRegisterResponseDTO {
    private Long companyId;
    private Long ownerId;
    private String companyName;
    private String configurationPreset;
    /**
     * Nuevo JWT con role=OWNER emitido tras el setup.
     * El cliente debe reemplazar el token existente con este.
     * @ToString.Exclude evita que el token completo aparezca en logs.
     */
    @ToString.Exclude
    private String newToken;

    // ==================== BILLING FIELDS (Fase B 2026-04-19) ====================

    /** Plan selected in wizard step 6 (ESENCIAL/ASISTENTE/SECRETARIA/OFICINA). */
    private SubscriptionPlan subscriptionPlan;

    /**
     * End of 30-day trial period. SetupComplete.jsx uses this for countdown display.
     * Always set on complete-setup; null only for legacy companies pre-Fase A.
     */
    private LocalDateTime trialEndsAt;

    /**
     * Card brand if owner provided a token in wizard step 7 ("visa", "master", etc.).
     * Null if owner skipped step 7 ("Lo hago después" escape hatch).
     */
    private String paymentMethodBrand;

    /**
     * Last four digits of saved card for UI display ("Visa •••• 4242").
     * Null if no card on file.
     */
    private String paymentMethodLastFour;
}

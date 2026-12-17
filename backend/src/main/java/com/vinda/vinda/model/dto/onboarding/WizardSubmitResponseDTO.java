package com.vinda.vinda.model.dto.onboarding;

import lombok.*;

import java.time.LocalDateTime;

/**
 * Respuesta de POST /api/owner/business-onboarding/wizard.
 *
 * <p>Refactor 2026-05-06 (flujo único de registro): retornado SÓLO en 201 (creación
 * exitosa). Los casos 409 (OwnerAlreadyExistsException) y 412 (EmailNotVerifiedException)
 * usan ApiError vía GlobalExceptionHandler — no devuelven este DTO. Por eso
 * {@code alreadyExisted} queda en false siempre post-refactor (el flag se mantiene
 * por compatibilidad con el frontend businessOnboardingAPI.js que aún lo lee).
 *
 * <p>{@code trialEndsAt} en formato ISO-8601 (Jackson serializa LocalDateTime a array
 * por defecto — configurar en ObjectMapper del proyecto si se requiere string ISO).
 * Se recomienda verificar la configuración de {@code ObjectMapper} en el proyecto
 * (jackson-datatype-jsr310) para asegurar serialización ISO-8601.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class WizardSubmitResponseDTO {

    /** ID de la empresa creada. */
    private Long companyId;

    /** ID del owner (UserAccount). */
    private Long ownerId;

    /** Plan activo de la empresa (puede ser el deducido o el elegido por el owner). */
    private String plan;

    /** Ciclo de facturación (MONTHLY / ANNUAL). */
    private String billingCycle;

    /** Fin del período de trial (subscriptionStartedAt + 30 días). */
    private LocalDateTime trialEndsAt;

    /**
     * Indica si el registro fue idempotente (el email ya existía como owner).
     * Frontend usa este flag para logging / analytics — no afecta el flujo.
     */
    private boolean alreadyExisted;

    /**
     * JWT de acceso para que el wizard pueda redirigir al dashboard sin pasar por /login.
     * NULL si el sistema no genera token automático post-wizard (V1.0: requiere login manual).
     *
     * V1.5: considerar devolver token directamente para reducir fricción.
     */
    private String accessToken;
}

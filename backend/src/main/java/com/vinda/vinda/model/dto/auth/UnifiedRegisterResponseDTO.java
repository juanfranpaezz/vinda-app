package com.vinda.vinda.model.dto.auth;

import com.vinda.vinda.model.enums.SubscriptionPlan;
// Refactor 2026-04-27: intendedRole pasa a String — ver UnifiedRegisterRequestDTO para razón.
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Response from POST /api/auth/register-unified (2026-04-25).
 *
 * Echoes back the persisted intent fields so the frontend can render the
 * correct post-signup screen ("verificá tu email" vs "ingresá el código SMS")
 * without a follow-up GET.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UnifiedRegisterResponseDTO {

    private Long userId;
    private String email;
    private String intendedRole; // refactor 2026-04-27: ver nota arriba
    private SubscriptionPlan intendedPlan;

    /** True if the verification email was successfully dispatched. */
    @Builder.Default
    private Boolean verificationEmailSent = true;

    /**
     * What the frontend should do next:
     * VERIFY_EMAIL → user must click email link before login (OWNER, or CONSUMER without phone)
     * VERIFY_OTP   → user must enter 6-digit code sent to phone (CONSUMER with phone)
     * LOGIN        → user can log in directly (dev auto-verify O register-with-invitation 2026-05-16:
     *                la posesión del email ya fue demostrada al abrir el link único del email)
     * ALREADY_EXISTS → email duplicate (frontend muestra CTA "iniciar sesión")
     * INVITATION_TOKEN_INVALID → token expirado/usado/inválido en register-with-invitation
     *                            (frontend debe mostrar mensaje + fallback al flow normal)
     * INVITATION_EMAIL_MISMATCH → email del request NO coincide con inviteeEmail del token
     *                              (frontend debe explicar: "el email debe ser el de la invitación")
     * ERROR        → fallo genérico server-side (frontend muestra retry)
     */
    private String nextStep;

    /** Echo of the OTP channel when nextStep=VERIFY_OTP (WHATSAPP / SMS_FALLBACK). Null otherwise. */
    private String otpChannel;
}

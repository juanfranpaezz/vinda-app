package com.vinda.vinda.model.dto.auth;

import com.vinda.vinda.model.enums.SubscriptionPlan;
// Refactor 2026-04-27: el campo intendedRole pasa de UserRole a String porque post-refactor
// UserRole ya NO contiene CLIENT — el frontend sigue mandando "CLIENT" o "OWNER" para
// indicar el intent del signup. Mover a String desacopla el DTO del enum interno.
// Ver UnifiedRegisterServiceImpl para validación de valores aceptados.
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Unified registration payload (2026-04-25) — replaces the role-specific
 * /register-owner and /consumer-register endpoints with a single shape that
 * captures the user's intent (OWNER vs CONSUMER) plus an optional pre-selected
 * plan for OWNER intent.
 *
 * Why intent fields are persisted (not derived): UserAccount.role stays CLIENT
 * until /owner/complete-setup promotes to OWNER, so the system needs an
 * independent signal of "what the user said they wanted at signup" to drive
 * first-login routing (checkout vs setup-trial vs consumer-home).
 *
 * Validation is enforced both via bean validation (annotations below) and
 * service-layer cross-field checks (e.g. intendedPlan must be null when
 * intendedRole=CLIENT — see UnifiedRegisterService).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UnifiedRegisterRequestDTO {

    @NotBlank(message = "El nombre es obligatorio")
    @Size(min = 2, max = 100, message = "El nombre debe tener entre 2 y 100 caracteres")
    private String name;

    @NotBlank(message = "El email es obligatorio")
    @Email(message = "El email debe tener un formato válido")
    private String email;

    @NotBlank(message = "La contraseña es obligatoria")
    @Size(min = 8, message = "La contraseña debe tener al menos 8 caracteres")
    private String password;

    /**
     * Optional. If supplied for CONSUMER intent and validates as E.164, an OTP
     * is sent in addition to the email verification. For OWNER intent it is
     * stored as the contact phone but no OTP is sent at signup.
     */
    private String phone;

    /**
     * Required. OWNER = will run business-setup wizard. CLIENT = consumer-only.
     * Other roles (PROFESSIONAL/SUPERVISOR/ADMINISTRATOR) are NOT valid here —
     * they are assigned via UserRoleAssignment after a company exists.
     *
     * C-phase M-01 (2026-04-27): @NotBlank en lugar de @NotNull. Antes "" (empty string)
     * pasaba la validación y el service-layer lo trataba silenciosamente como consumer
     * puro (intendedRole=NULL en DB) — corrompía analytics + DTO contract mentiroso.
     * Pentest D3b T9d-confirm reprodujo el caso. Ahora "" rechaza con 400 antes del service.
     */
    @NotBlank(message = "intendedRole es obligatorio (OWNER o CLIENT)")
    private String intendedRole; // refactor 2026-04-27: ver nota de import arriba

    /**
     * Optional for OWNER intent (null = "aún no decidí" → 30-day trial flow).
     * MUST be null when intendedRole=CLIENT (server-side rejected with 400).
     * Allowed values: ESENCIAL, ASISTENTE, SECRETARIA, OFICINA.
     */
    private SubscriptionPlan intendedPlan;

    // Ley 25.326 Art 5.2 — explicit informed consent required at registration (OR-07).
    // Server pins to TosAcceptanceFilter.CURRENT_* regardless of value sent (MEDIUM-1
    // 2026-04-24: prevents pre-accepting future doc versions). Client-supplied integer
    // is logged for analytics only.
    @NotNull(message = "Debés aceptar los Términos y Condiciones para registrarte")
    private Integer acceptedTosVersion;

    @NotNull(message = "Debés aceptar la Política de Privacidad para registrarte")
    private Integer acceptedPrivacyVersion;

    /**
     * Optional opt-in for marketing communications. Defaults to false if absent
     * (Ley 25.326 default: explicit opt-in required for non-transactional comms).
     */
    @Builder.Default
    private Boolean marketingConsent = false;

    /**
     * Token único cripto-seguro presente solo en el flow "register-with-invitation" (Caso B
     * con link directo del email — 2026-05-16). Cuando viene:
     *
     * 1. El backend valida que (a) existe, (b) no expiró, (c) no se usó (tokenUsedAt=null),
     *    (d) la invitación está PENDING, (e) el `email` del request COINCIDE con `inviteeEmail`
     *    de la invitación (frente 4: previene que un atacante con el token registre otro email).
     * 2. Marca el token como usado (tokenUsedAt=now + @Version optimistic lock — frente 2 race).
     * 3. Crea el user con emailVerified=true (frente 6 + decisión CEO 2026-05-16: la posesión
     *    del email queda demostrada al abrir el link único — skip verify-email step).
     * 4. Auto-acepta la invitación.
     *
     * Si está null → flow normal (verify-email).
     *
     * Validación: opcional; cuando presente debe ser un UUID v4 válido (36 chars exactos con
     * 4 guiones), validación lazy en el service (no @Pattern aquí para no fallar en otras shapes).
     *
     * NO es Bearer/JWT — es un opaque token validado contra la fila ProfessionalInvitation.
     */
    private String invitationToken;
}

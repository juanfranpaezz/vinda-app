package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.auth.InvitationVerifyResponseDTO;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterRequestDTO;
import com.vinda.vinda.model.dto.auth.UnifiedRegisterResponseDTO;

import java.util.Optional;

/**
 * Single-entry registration service (2026-04-25) — replaces caller-side switching
 * between /register-owner and /consumer-register with one operation that captures
 * the user's intent (OWNER vs CONSUMER) and the optional pre-selected plan.
 *
 * Internally delegates the heavy lifting to existing services:
 *   - OWNER flow → UserAccountService.registerOwner + EmailVerificationService
 *   - CONSUMER flow with phone → ConsumerAuthService.registerConsumer (OTP path)
 *   - CONSUMER flow without phone → owner-style email registration with role=CLIENT
 *
 * After delegation, the service writes the intent fields onto UserAccount so that
 * AuthenticationFacade.authenticate() can compute redirectAfterLogin on first login.
 */
public interface UnifiedRegisterService {

    /**
     * Registers a new user end-to-end and dispatches the appropriate verification
     * channel (email link for OWNER, OTP for CONSUMER+phone, email link for CONSUMER
     * without phone).
     *
     * @param dto registration payload (validated server-side, including cross-field
     *            rule that intendedPlan must be null when intendedRole=CLIENT)
     * @return response with userId, persisted intent fields, and the next step the
     *         frontend should render (VERIFY_EMAIL or VERIFY_OTP)
     * @throws com.vinda.vinda.exception.InvalidEntityException on validation failure
     *         (duplicate email, invalid plan/role combo, invalid phone format)
     */
    UnifiedRegisterResponseDTO register(UnifiedRegisterRequestDTO dto);

    /**
     * Verifica un invitationToken (Caso B link directo, 2026-05-16).
     *
     * Valida: existe + no expirado + no usado (tokenUsedAt=null) + invitación en PENDING.
     * Si CUALQUIERA falla → devuelve Optional.empty() (el controller responde 410 Gone genérico).
     *
     * Frente seguridad 5 (enumeration): NO se distingue motivo en el output. Un atacante
     * que prueba UUIDs aleatorios NO puede diferenciar "no existe" vs "usado" vs "expirado".
     *
     * Multi-tenant note: read-only — el cliente NO elige companyId; la company queda
     * determinada por la invitation row (frente 4: tenant isolation gratuito).
     *
     * Operación NO consume el token (no marca tokenUsedAt). El consume real ocurre en
     * register() cuando dto.invitationToken viene seteado.
     *
     * @param token UUID v4 del invitationToken (validado a length/format en el controller)
     * @return Optional con DTO si válido, empty si inválido por cualquier razón
     */
    Optional<InvitationVerifyResponseDTO> verifyInvitationToken(String token);
}

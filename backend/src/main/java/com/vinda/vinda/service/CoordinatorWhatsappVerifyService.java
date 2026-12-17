package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.company.settings.CoordinatorSendCodeResponse;
import com.vinda.vinda.model.dto.company.settings.CoordinatorVerifyCodeResponse;
import com.vinda.vinda.model.entity.Company;

/**
 * Verifica el WhatsApp del coordinador de una empresa via OTP por Meta Cloud API.
 *
 * Flujo:
 *   1. sendCode(company, userId, phoneOverride) → valida que userId es OWNER/SUPERVISOR
 *      de esa empresa, genera código 6 dígitos, hashea, persiste token, manda WA.
 *   2. verifyCode(company, code) → compara hash, si OK persiste Company.coordinatorUserId
 *      + coordinatorWhatsapp + coordinatorName + coordinatorWhatsappVerified=true.
 *
 * Seguridad:
 *   - Multi-tenant R-04: el companyId siempre viene del path (resuelto en controller).
 *   - IDOR previene: validamos que userId pertenezca a OWNER/SUPERVISOR activo de la
 *     misma empresa (sin esto, owner de empresa A podría asignar a coordinador de B).
 *   - SHA-256 hex del código → al borrarlo de DB, no queda traza del OTP en plain.
 *   - TTL 10 min + max 5 attempts → brute force surface microscópica.
 *
 * Q-Coordinator-Verify 2026-05-29.
 */
public interface CoordinatorWhatsappVerifyService {

    /**
     * Genera un OTP de 6 dígitos y lo manda al WhatsApp del coordinador via Meta Cloud API.
     *
     * @param company       Empresa autenticada (path).
     * @param userId        Candidato seleccionado en el dropdown (OWNER o SUPERVISOR activo).
     * @param phoneOverride Número alternativo en formato E.164 (null/blank → usa User.phone).
     * @return CoordinatorSendCodeResponse con status, maskedPhone, cooldownSeconds, expiresAt.
     * @throws IllegalArgumentException si userId no pertenece a OWNER/SUPERVISOR activo de la empresa,
     *                                  o si el teléfono resuelto no es E.164.
     * @throws IllegalStateException    si está en cooldown (resend dentro de los 60s).
     */
    CoordinatorSendCodeResponse sendCode(Company company, Long userId, String phoneOverride);

    /**
     * Verifica el código ingresado por el owner. Si es correcto, persiste los datos del
     * coordinador en Company y marca coordinatorWhatsappVerified=true.
     *
     * @param company Empresa autenticada (path).
     * @param code    Código 6 dígitos ingresado por el owner.
     * @return CoordinatorVerifyCodeResponse con verified=true + datos del coordinador persistido.
     * @throws IllegalArgumentException si el código es inválido / no hay token activo / max attempts.
     * @throws IllegalStateException    si el token está expirado.
     */
    CoordinatorVerifyCodeResponse verifyCode(Company company, String code);
}

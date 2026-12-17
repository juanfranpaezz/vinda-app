package com.vinda.vinda.model.enums;

/**
 * Estado del ciclo de vida de una cuenta de usuario.
 *
 * Introducido en D 2026-04-19 para soportar cuentas ghost (creadas por staff presencial)
 * y el flujo de claim de cuenta por parte del cliente real.
 *
 * Transitions:
 *   (none) → GHOST          : staff crea cuenta walk-in sin email/password del cliente
 *   GHOST  → PENDING_CLAIM  : cliente solicita reclamar la cuenta (OTP enviado)
 *   PENDING_CLAIM → ACTIVE  : OTP verificado dentro de 10 minutos
 *   PENDING_CLAIM → GHOST   : OTP expirado o 3 intentos incorrectos (auto-revert)
 *   (none) → ACTIVE         : registro directo estándar (email + password o OAuth)
 */
public enum AccountStatus {

    /**
     * Cuenta creada por staff en nombre del cliente (walk-in presencial).
     *
     * Invariantes:
     * - El teléfono es el único identificador (sin email real ni contraseña del cliente).
     * - NO puede autenticarse (canLogin() retorna false).
     * - Existe únicamente para tracking de historial de reservas y linking futuro.
     * - Solo puede transicionar a PENDING_CLAIM cuando el cliente solicita el claim.
     *
     * Ley 25.326: los datos en cuentas GHOST se tratan bajo el mismo régimen de
     * protección que cuentas ACTIVE — la empresa que las creó es responsable del dato.
     */
    GHOST,

    /**
     * Cuenta ghost en proceso de claim por el cliente real.
     *
     * Invariantes:
     * - OTP enviado al teléfono, válido por 10 minutos (UserAccount.phoneVerificationExpiry).
     * - NO puede autenticarse hasta que se complete el claim.
     * - Si el OTP expira o se agota el máximo de 3 intentos → revierte a GHOST.
     * - Si el OTP es correcto → transiciona a ACTIVE (phoneVerified = true).
     */
    PENDING_CLAIM,

    /**
     * Cuenta de usuario completa y operativa.
     *
     * Invariantes:
     * - Puede autenticarse (canLogin() requiere además isActive=true y emailVerified=true).
     * - Estado de todas las cuentas creadas vía registro directo estándar.
     * - Estado default para accounts nuevas (compatibilidad con código pre-D).
     */
    ACTIVE
}

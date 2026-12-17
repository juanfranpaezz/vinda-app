package com.vinda.vinda.service;

public interface PasswordResetService {

    /**
     * Genera un token de reset y envía el mail (si SMTP está configurado).
     * Silencioso si el email no existe (no revelar si la cuenta existe).
     */
    void requestReset(String email);

    /**
     * Valida el token y cambia la contraseña.
     * @throws com.vinda.vinda.exception.InvalidEntityException si token inválido/expirado/usado.
     */
    void resetPassword(String token, String newPassword);
}

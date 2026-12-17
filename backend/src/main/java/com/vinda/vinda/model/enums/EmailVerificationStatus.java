package com.vinda.vinda.model.enums;

/**
 * Estado de verificación de email del usuario.
 * Para sistema simplificado de verificación (auto-verificación en desarrollo).
 * 
 * Nota: En producción, esto podría expandirse con más estados
 * (PENDING, VERIFIED, EXPIRED, etc.)
 */
public enum EmailVerificationStatus {
    /**
     * Email pendiente de verificación.
     */
    PENDING,
    
    /**
     * Email verificado.
     */
    VERIFIED
}


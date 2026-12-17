package com.vinda.vinda.model.enums;

/**
 * Estados del ciclo de vida de una invitación a empresa.
 * 
 * Flujo típico:
 * 1. PENDING -> ACCEPTED (usuario acepta)
 * 2. PENDING -> REJECTED (usuario rechaza)
 * 3. PENDING -> EXPIRED (venció el plazo, configurado en días)
 * 4. PENDING -> CANCELLED (owner cancela la invitación)
 * 
 * Estados finales: ACCEPTED, REJECTED, EXPIRED, CANCELLED
 */
public enum InvitationStatus {
    /**
     * Invitación enviada, esperando respuesta del usuario.
     */
    PENDING,
    
    /**
     * Usuario aceptó la invitación.
     * Se crean: ProfessionalProfile, UserRoleAssignment, ProfessionalCompanyAssignment.
     */
    ACCEPTED,
    
    /**
     * Usuario rechazó la invitación.
     */
    REJECTED,
    
    /**
     * Invitación venció por tiempo (ej: 7 días).
     * Se determina mediante job programado o validación al intentar aceptar.
     */
    EXPIRED,
    
    /**
     * Owner de la empresa canceló la invitación antes de que el usuario respondiera.
     */
    CANCELLED
}

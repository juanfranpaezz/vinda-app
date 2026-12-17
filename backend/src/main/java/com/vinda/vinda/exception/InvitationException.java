package com.vinda.vinda.exception;

/**
 * Excepción personalizada para errores relacionados con invitaciones.
 * 
 * Lanzada cuando:
 * - Email no existe en el sistema
 * - Usuario ya está en la empresa
 * - Usuario ya tiene invitación PENDING
 * - Invitación no puede ser aceptada (expirada, ya procesada)
 * - Usuario no tiene permisos para la acción
 * - Invitación no existe
 */
public class InvitationException extends RuntimeException {

    public InvitationException(String message) {
        super(message);
    }

    public InvitationException(String message, Throwable cause) {
        super(message, cause);
    }
}

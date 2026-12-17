package com.vinda.vinda.model.enums;

/**
 * Estados de una solicitud de cambio de horario.
 * 
 * Usado en: ScheduleChangeRequest
 */
public enum ScheduleChangeStatus {
    /**
     * Esperando respuesta del profesional.
     */
    PENDING,
    
    /**
     * Profesional aprobó el cambio.
     * El cambio se aplica automáticamente.
     */
    APPROVED,
    
    /**
     * Profesional rechazó el cambio.
     * El cambio no se aplica.
     */
    REJECTED,
    
    /**
     * Expiró el plazo para responder.
     * El cambio no se aplica (se rechaza automáticamente).
     */
    EXPIRED
}


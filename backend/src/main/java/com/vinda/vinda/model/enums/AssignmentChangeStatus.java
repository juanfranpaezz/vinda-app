package com.vinda.vinda.model.enums;

/**
 * Estados de una solicitud de cambio de asignación de sala.
 */
public enum AssignmentChangeStatus {
    /**
     * Esperando revisión del owner.
     */
    PENDING,
    
    /**
     * Owner aprobó el cambio.
     * Se aplica automáticamente.
     */
    APPROVED,
    
    /**
     * Owner rechazó el cambio.
     */
    REJECTED
}


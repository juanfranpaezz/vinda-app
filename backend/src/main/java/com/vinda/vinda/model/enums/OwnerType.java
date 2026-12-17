package com.vinda.vinda.model.enums;

/**
 * Tipo de dueño en el sistema.
 * Distingue entre dueño de empresa y actor independiente.
 */
public enum OwnerType {
    /**
     * Dueño de empresa con empleados y estructura organizacional.
     */
    COMPANY_OWNER,
    
    /**
     * Actor independiente que trabaja solo.
     */
    INDEPENDENT_ACTOR
}


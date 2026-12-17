package com.vinda.vinda.model.enums;

/**
 * Tipos de cambios de horario que puede solicitar un owner.
 * 
 * Usado en: ScheduleChangeRequest
 */
public enum ScheduleChangeType {
    /**
     * Agregar nuevo bloque de horario.
     */
    ADD,
    
    /**
     * Modificar horario existente.
     */
    MODIFY,
    
    /**
     * Eliminar horario existente.
     */
    DELETE
}


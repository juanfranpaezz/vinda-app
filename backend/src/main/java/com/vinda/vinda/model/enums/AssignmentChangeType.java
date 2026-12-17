package com.vinda.vinda.model.enums;

/**
 * Tipos de cambios que un profesional puede solicitar para una asignación de sala.
 */
public enum AssignmentChangeType {
    /**
     * Cancelar completamente la asignación (no asistir más).
     */
    CANCEL,
    
    /**
     * Modificar el horario (hora de inicio/fin).
     */
    MODIFY_TIME,
    
    /**
     * Remover un día específico de la semana.
     */
    REMOVE_DAY
}


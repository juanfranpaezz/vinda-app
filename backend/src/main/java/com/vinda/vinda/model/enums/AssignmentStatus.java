package com.vinda.vinda.model.enums;

/**
 * Estados de una asignación de profesional a sala.
 * 
 * Flujo típico:
 * 1. Owner crea asignación → PENDING
 * 2. Profesional acepta → ACCEPTED (se sincroniza a calendario)
 * 3. Profesional rechaza → REJECTED (no se sincroniza)
 * 4. Owner cancela → CANCELLED (se remueve del calendario si estaba aceptado)
 * 
 * Aplica State Pattern para transiciones válidas.
 */
public enum AssignmentStatus {
    /**
     * Asignación creada, esperando aceptación del profesional.
     * Transiciones válidas: → ACCEPTED, REJECTED, CANCELLED
     */
    PENDING,
    
    /**
     * Profesional aceptó la asignación.
     * Horarios sincronizados en su calendario.
     * Transiciones válidas: → CANCELLED
     */
    ACCEPTED,
    
    /**
     * Profesional rechazó la asignación.
     * No se sincroniza al calendario.
     * Estado final (no hay transiciones).
     */
    REJECTED,
    
    /**
     * Owner canceló la asignación.
     * Si estaba ACCEPTED, se remueve del calendario del profesional.
     * Estado final (no hay transiciones).
     */
    CANCELLED;
    
    /**
     * Valida si se puede transicionar desde este estado al target.
     * 
     * @param target Estado objetivo
     * @return true si la transición es válida
     */
    public boolean canTransitionTo(AssignmentStatus target) {
        return switch (this) {
            case PENDING -> target == ACCEPTED || target == REJECTED || target == CANCELLED;
            case ACCEPTED -> target == CANCELLED;
            case REJECTED, CANCELLED -> false; // Estados finales
        };
    }
    
    /**
     * Indica si el estado es final (no permite más transiciones).
     */
    public boolean isFinal() {
        return this == REJECTED || this == CANCELLED;
    }
    
    /**
     * Indica si en este estado se debe sincronizar al calendario.
     */
    public boolean shouldSyncToCalendar() {
        return this == ACCEPTED;
    }
}


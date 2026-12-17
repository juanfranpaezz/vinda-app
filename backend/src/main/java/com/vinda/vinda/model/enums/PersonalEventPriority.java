package com.vinda.vinda.model.enums;

/**
 * Prioridad de un evento personal en el calendario del cliente.
 */
public enum PersonalEventPriority {
    /** No se puede mover fácilmente (candado). */
    FIXED,
    /** Puede reprogramarse si surge algo (flexible). */
    FLEXIBLE,
    /** Solo un recordatorio; no bloquea la agenda. */
    REMINDER
}

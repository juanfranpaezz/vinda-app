package com.vinda.vinda.model.enums;

/**
 * Tipo de recurrencia para horarios de salas.
 * 
 * Define cómo se repiten los horarios en el tiempo.
 */
public enum RecurrenceType {
    /**
     * Repetir todos los días.
     */
    DAILY,
    
    /**
     * Repetir semanalmente (requiere días de la semana).
     */
    WEEKLY,
    
    /**
     * Patrón personalizado (cada N días/semanas).
     */
    CUSTOM,
    
    /**
     * Sin recurrencia (evento único).
     */
    NONE
}


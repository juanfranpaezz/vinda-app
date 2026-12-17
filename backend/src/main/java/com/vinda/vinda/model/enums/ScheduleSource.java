package com.vinda.vinda.model.enums;

/**
 * Origen/fuente de creación de un horario de profesional.
 * 
 * OPTIMIZACIÓN: En lugar de guardar strings "MANUAL", "ROOM_ASSIGNMENT", "SCHEDULE_SET"
 * repetidos en cada registro, usamos ENUM que MySQL almacena como TINYINT (1 byte).
 * 
 * Ahorro: ~15 bytes/registro vs VARCHAR(50).
 * 
 * @author Staff Engineer
 * @since 2026-01-07
 */
public enum ScheduleSource {
    /**
     * Horario creado manualmente por el profesional.
     */
    MANUAL("Manual", "Creado por el profesional directamente"),
    
    /**
     * Horario sincronizado desde una asignación de sala.
     * Se genera automáticamente cuando el profesional es asignado a una sala.
     */
    ROOM_ASSIGNMENT("Sala", "Sincronizado desde asignación de sala"),
    
    /**
     * Horario generado desde un conjunto de horarios (ScheduleSet).
     */
    SCHEDULE_SET("Conjunto", "Generado desde conjunto de horarios");
    
    private final String displayName;
    private final String description;
    
    ScheduleSource(String displayName, String description) {
        this.displayName = displayName;
        this.description = description;
    }
    
    public String getDisplayName() {
        return displayName;
    }
    
    public String getDescription() {
        return description;
    }
}


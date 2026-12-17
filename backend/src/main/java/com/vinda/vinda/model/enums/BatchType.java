package com.vinda.vinda.model.enums;

/**
 * Tipo de Lote (Batch Type).
 * 
 * Define qué tipo de entidades están agrupadas en un lote.
 * 
 * OPTIMIZACIÓN NIVEL 2: Enumeración para tipo de lote centralizado.
 * 
 * @author Staff Engineer
 * @since 2026-01-09
 */
public enum BatchType {
    
    /**
     * Lote de appointments (turnos disponibles o reservados).
     * Ejemplo: Generación masiva de 1000 turnos para próximos 3 meses.
     */
    APPOINTMENTS,
    
    /**
     * Lote de professional_schedules (horarios del profesional).
     * Ejemplo: Configuración de horarios semanales (Lun-Vie 9-18hs).
     */
    SCHEDULES,
    
    /**
     * Lote de room_schedule_templates (templates de sala).
     * Ejemplo: 120 slots de 30 min para sala consultorio.
     */
    TEMPLATES,
    
    /**
     * Lote de room_schedules (horarios de sala).
     * Ejemplo: Horarios semanales de sala.
     */
    ROOM_SCHEDULES;
    
    /**
     * Obtiene el BatchType desde un string (case insensitive).
     * 
     * @param value String value
     * @return BatchType correspondiente
     * @throws IllegalArgumentException si el valor no es válido
     */
    public static BatchType fromString(String value) {
        if (value == null) {
            throw new IllegalArgumentException("BatchType value cannot be null");
        }
        
        try {
            return valueOf(value.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new IllegalArgumentException(
                "Invalid BatchType: " + value + ". Valid values: APPOINTMENTS, SCHEDULES, TEMPLATES, ROOM_SCHEDULES"
            );
        }
    }
    
    /**
     * Verifica si este tipo es de horarios (schedules).
     */
    public boolean isScheduleType() {
        return this == SCHEDULES || this == ROOM_SCHEDULES;
    }
    
    /**
     * Verifica si este tipo es de templates.
     */
    public boolean isTemplateType() {
        return this == TEMPLATES;
    }
    
    /**
     * Verifica si este tipo es de appointments.
     */
    public boolean isAppointmentType() {
        return this == APPOINTMENTS;
    }
}


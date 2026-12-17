package com.vinda.vinda.model.enums;

/**
 * Tipo de ausencia profesional.
 *
 * FULL_DAY:    Todos los días en el rango [startDate, endDate] están cubiertos completamente.
 * TIME_RANGE:  Se usan AbsenceDayPattern para definir qué días y qué horas están cubiertos.
 *
 * @since Sprint 4 — Rediseño #23
 */
public enum AbsenceType {

    FULL_DAY,
    TIME_RANGE,

    /**
     * Quick block: bloqueo rápido de un slot horario creado directamente por el profesional.
     * Se aprueba inmediatamente (sin flujo de owner), no genera notificaciones masivas.
     * Se representa como TIME_RANGE de un solo día en la lógica de disponibilidad.
     */
    QUICK_BLOCK
}

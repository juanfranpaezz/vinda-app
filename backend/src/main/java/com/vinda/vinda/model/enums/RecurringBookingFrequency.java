package com.vinda.vinda.model.enums;

/**
 * Frecuencia de recurrencia para series de turnos 1:1 (RecurringBooking).
 *
 * <p>Separado de {@link RecurrenceType} que existe para horarios de salas — son dominios
 * distintos y mezclar sus valores complicaría queries y UI. Mantener enums separados es
 * más simple que parametrizar uno solo para dos casos de uso muy distintos.</p>
 *
 * <p>V1.0 — Laura (psicología internacional): pacientes reservan ciclos de 8 sesiones
 * semanales o quincenales. NO incluye DAILY ni MONTHLY en V1.0 (CEO directive 2026-05-16
 * scope mínimo Laura).</p>
 */
public enum RecurringBookingFrequency {

    /** Cada 7 días. Caso típico Laura: 8 sesiones semanales. */
    WEEKLY(7),

    /** Cada 14 días. Caso típico Laura: terapia mantenimiento quincenal. */
    BIWEEKLY(14);

    private final int daysBetweenOccurrences;

    RecurringBookingFrequency(int daysBetweenOccurrences) {
        this.daysBetweenOccurrences = daysBetweenOccurrences;
    }

    /**
     * Días entre ocurrencias consecutivas — usado por
     * RecurringBookingService.computeOccurrenceDates() para iterar.
     */
    public int getDaysBetweenOccurrences() {
        return daysBetweenOccurrences;
    }
}

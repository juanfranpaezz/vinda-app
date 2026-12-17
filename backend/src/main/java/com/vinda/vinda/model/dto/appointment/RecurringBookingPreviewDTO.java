package com.vinda.vinda.model.dto.appointment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.List;

/**
 * Preview de las N fechas que se generarían para una serie recurrente.
 *
 * <p>El frontend pide preview ANTES de confirmar para mostrar al cliente las fechas
 * exactas y advertir si alguna no está disponible (slot ocupado, feriado, fuera del
 * horario del profesional). Decisión consciente: el preview es <strong>informativo</strong>,
 * no garantiza que el booking real funcione — entre preview y create puede haber race
 * conditions, validadas otra vez transaccionalmente al crear.</p>
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RecurringBookingPreviewDTO {

    /**
     * Una entrada por ocurrencia futura, en orden cronológico.
     */
    private List<OccurrencePreview> occurrences;

    /**
     * TRUE si TODAS las ocurrencias están disponibles. El frontend usa esto para
     * habilitar el botón "Confirmar serie" o forzar al cliente a ajustar.
     */
    private boolean allAvailable;

    /**
     * Cantidad de ocurrencias disponibles del total (ej: "6 de 8 disponibles").
     */
    private int availableCount;

    private int totalCount;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class OccurrencePreview {
        private int occurrenceNumber; // 1..N para mostrar "Sesión 1 de 8"
        private LocalDate date;
        private LocalTime time;
        private boolean available;
        /**
         * Razón humana en castellano si available=false ("Slot ocupado",
         * "El profesional no trabaja ese día", "Feriado", etc).
         * NULL si available=true.
         */
        private String unavailableReason;
    }
}

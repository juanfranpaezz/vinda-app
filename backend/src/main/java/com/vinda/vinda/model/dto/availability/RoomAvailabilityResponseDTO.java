package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

/**
 * DTO de respuesta para disponibilidad de sala.
 * 
 * @author VINDA Team
 * @since 2026-02-09
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class RoomAvailabilityResponseDTO {
    
    /**
     * Fecha consultada.
     */
    private LocalDate date;
    
    /**
     * Duración de cada slot en minutos.
     */
    private Integer slotMinutes;
    
    /**
     * Lista de slots disponibles con profesionales.
     */
    private List<RoomSlotDTO> slots;

    /** Si la empresa permite turnos de última hora (dentro del plazo mínimo). */
    private Boolean allowEmergencyBooking;
    /** Sobrecosto por turno de última hora. */
    private BigDecimal emergencySurcharge;
    /** Si los turnos de última hora se aprueban automáticamente. */
    private Boolean emergencyAutoApprove;
    /** Plazo mínimo en horas (StrikePolicy); un turno es "última hora" si falta menos que esto. */
    private Integer minHoursBeforeCancel;

    /**
     * IANA timezone of the branch/room (e.g. "America/Argentina/Buenos_Aires").
     * The slots' startAt/endAt are LocalDateTime wall-clock in this timezone.
     * Frontend renders dual when the browser TZ differs.
     * Critical for V1.0 Laura's international clients.
     */
    private String branchTimezone;
}


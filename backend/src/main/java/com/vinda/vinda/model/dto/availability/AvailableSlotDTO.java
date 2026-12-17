package com.vinda.vinda.model.dto.availability;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO para slot de tiempo disponible en una sala.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AvailableSlotDTO {
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    private Integer durationMinutes;
    private Boolean isAvailable;
    
    // Profesionales disponibles para este slot
    private List<ProfessionalAvailableDTO> availableProfessionals;
    
    // Razón por la que no está disponible (si isAvailable = false)
    private String unavailableReason;

    /**
     * IANA timezone of the branch/room where this slot is located.
     * startAt/endAt are LocalDateTime wall-clock in this timezone.
     * NULL → frontend falls back to America/Argentina/Buenos_Aires (V1.0 Laura default).
     */
    private String branchTimezone;
}


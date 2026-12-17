package com.vinda.vinda.dto;

import com.vinda.vinda.model.enums.ScheduleChangeStatus;
import com.vinda.vinda.model.enums.ScheduleChangeType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO para transferir información de solicitudes de cambio de horarios.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ScheduleChangeRequestDTO {
    
    private Long id;
    
    private Long professionalId;
    private String professionalName;
    
    private Long companyId;
    private String companyName;
    
    private Long requesterId;
    private String requesterEmail;
    
    private String changeType;
    private String status;
    
    /**
     * Horarios propuestos parseados.
     */
    private List<ScheduleBlockDTO> proposedSchedule;
    
    private String requesterMessage;
    private String responseMessage;
    private LocalDateTime respondedAt;
    private LocalDateTime expiresAt;
    private LocalDateTime createdAt;
    
    /**
     * Flag calculado: true si ya expiró.
     */
    private Boolean isExpired;
    
    /**
     * Flag calculado: true si puede ser respondida (PENDING y no expirada).
     */
    private Boolean canBeResponded;
    
    /**
     * Datos de cambio en formato JSON (para batch generation contiene config completa).
     */
    private String changeData;
    
    /**
     * Fecha de inicio de validez (para batch generation).
     */
    private LocalDate validFrom;
    
    /**
     * Fecha de fin de validez (para batch generation).
     */
    private LocalDate validUntil;
}


package com.vinda.vinda.model.dto.strike;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO para respuesta de política de strikes.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class StrikePolicyResponseDTO {
    
    private Long id;
    private Long companyId;
    private int maxStrikes;
    private int minHoursBeforeCancel;
    private boolean autoPendingApproval;
    private Integer resetStrikesAfterDays;
    private boolean useBusinessDays;
    private String timezone;
    private Integer maxChangesBeforeStrike;
    /** Horas para que el cliente responda a notificación de ausencia del profesional. Default 24. */
    private Integer absenceResponseHours;
    /** Si true, cancelación tardía de turno con membresía genera strike. */
    private Boolean membershipCancellationCausesStrike;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}


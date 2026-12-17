package com.vinda.vinda.model.dto.strike;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para actualizar política de strikes.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateStrikePolicyRequestDTO {
    
    private int maxStrikes;
    private int minHoursBeforeCancel;
    private boolean autoPendingApproval;
    private Integer resetStrikesAfterDays;
    private boolean useBusinessDays;
    private String timezone;
    private Integer maxChangesBeforeStrike;
    /** Horas para que el cliente responda a notificación de ausencia del profesional (1-168). */
    private Integer absenceResponseHours;
    /** Si true, cancelar fuera de plazo un turno pagado con créditos de membresía genera strike. */
    private Boolean membershipCancellationCausesStrike;
}


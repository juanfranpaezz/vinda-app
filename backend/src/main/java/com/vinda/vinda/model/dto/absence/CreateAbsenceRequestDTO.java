package com.vinda.vinda.model.dto.absence;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.AbsenceType;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.util.List;

/**
 * DTO para solicitar/registrar una ausencia profesional.
 *
 * Para FULL_DAY: solo startDate y endDate (dayPatterns se ignora).
 * Para TIME_RANGE: incluir dayPatterns con al menos un patrón.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateAbsenceRequestDTO {

    @NotNull(message = "La fecha de inicio es obligatoria")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @NotNull(message = "La fecha de fin es obligatoria")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;

    @Builder.Default
    private AbsenceType absenceType = AbsenceType.FULL_DAY;

    /** Motivo interno (no se muestra al cliente). Opcional. */
    private String reason;

    /**
     * Patrones de días/horas para TIME_RANGE.
     * Se ignora si absenceType = FULL_DAY.
     */
    private List<DayPatternDTO> dayPatterns;

    /** ID de la empresa (obligatorio al crear desde owner). */
    private Long companyId;

    /** ID del profesional (obligatorio al crear desde owner). */
    private Long professionalId;
}

package com.vinda.vinda.model.dto.substitution;

import com.fasterxml.jackson.annotation.JsonFormat;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateSubstitutionRequestDTO {

    @NotNull(message = "El profesional titular es obligatorio")
    private Long originalProfessionalId;

    @NotNull(message = "El profesional suplente es obligatorio")
    private Long substituteProfessionalId;

    @NotNull(message = "La fecha de inicio es obligatoria")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @NotNull(message = "La fecha de fin es obligatoria")
    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;

    @Size(max = 500, message = "El motivo no puede superar 500 caracteres")
    private String reason;
}

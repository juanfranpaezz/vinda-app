package com.vinda.vinda.model.dto.membership;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientMembershipRequestDTO {

    @NotNull(message = "El ID del plan es obligatorio")
    private Long planId;

    @NotNull(message = "El ID del cliente es obligatorio")
    private Long clientId;

    /** Fecha de inicio (si null, se usa hoy). */
    private LocalDate startDate;

    private String notes;
}

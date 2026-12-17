package com.vinda.vinda.model.dto.walkin;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class WalkInBookingRequestDTO {

    private Long walkInClientId;

    private WalkInClientCreateDTO newWalkInClient;

    @NotNull(message = "El ID del turno es obligatorio")
    private Long appointmentId;

    private String notes;

    private Boolean sendEmailConfirmation;
}

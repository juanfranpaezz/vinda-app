package com.vinda.vinda.model.dto.appointment;

import com.vinda.vinda.model.enums.AppointmentModality;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AppointmentCreateDTO {
    
    @NotNull(message = "El ID del cliente es obligatorio")
    private Long patientId;
    
    @NotNull(message = "La fecha y hora de inicio son obligatorias")
    private LocalDateTime startAt;
    
    @NotNull(message = "La fecha y hora de fin son obligatorias")
    private LocalDateTime endAt;
    
    @NotNull(message = "La modalidad es obligatoria")
    private AppointmentModality modality;
    
    private String notes;
}


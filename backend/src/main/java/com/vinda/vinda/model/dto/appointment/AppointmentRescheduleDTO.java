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
public class AppointmentRescheduleDTO {
    
    @NotNull(message = "La nueva fecha y hora de inicio son obligatorias")
    private LocalDateTime startAt;
    
    @NotNull(message = "La nueva fecha y hora de fin son obligatorias")
    private LocalDateTime endAt;
    
    private AppointmentModality modality; // Opcional, para cambiar modalidad
}


package com.vinda.vinda.model.dto.assignment;

import com.vinda.vinda.model.enums.Weekday;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalTime;

/**
 * DTO para crear una nueva asignación de profesional a sala.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class RoomAssignmentCreateDTO {

    private Long professionalId;

    private Weekday weekday; // Nullable = todos los días

    private LocalTime startTime; // Nullable = todo el horario de sala

    private LocalTime endTime; // Nullable = todo el horario de sala
}


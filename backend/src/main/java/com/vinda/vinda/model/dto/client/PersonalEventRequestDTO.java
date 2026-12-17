package com.vinda.vinda.model.dto.client;

import com.vinda.vinda.model.enums.PersonalEventPriority;
import com.vinda.vinda.model.enums.PersonalEventRecurrence;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PersonalEventRequestDTO {

    /** Opcional; backend usa "Evento" si null o blank. */
    private String title;

    @NotNull
    private LocalDate date;

    @NotNull
    private LocalTime startTime;

    @NotNull
    private LocalTime endTime;

    @NotNull
    private PersonalEventPriority priority;

    @NotNull
    private PersonalEventRecurrence recurrence;

    /** Requerido si recurrence != NONE (puede ser null y el servicio asigna default). */
    private LocalDate recurrenceEndDate;

    private String location;

    /** Google Places place_id (opcional). */
    private String locationPlaceId;

    private Double locationLat;

    private Double locationLng;

    private Boolean reminderEnabled;

    /** Minutos antes del inicio (ej. 15, 60). Requerido si reminderEnabled=true. */
    private Integer reminderMinutesBefore;

    private String notes;

    /** Si no es null, marca el evento como creado por coordinación grupal (Fase C). */
    private Long groupEventId;
}

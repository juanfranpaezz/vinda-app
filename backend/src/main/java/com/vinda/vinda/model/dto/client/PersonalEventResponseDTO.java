package com.vinda.vinda.model.dto.client;

import com.vinda.vinda.model.enums.PersonalEventPriority;
import com.vinda.vinda.model.enums.PersonalEventRecurrence;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PersonalEventResponseDTO {

    private Long id;
    private String title;
    private LocalDate date;
    private LocalTime startTime;
    private LocalTime endTime;
    private PersonalEventPriority priority;
    private PersonalEventRecurrence recurrence;
    private LocalDate recurrenceEndDate;
    private String location;
    private String locationPlaceId;
    private Double locationLat;
    private Double locationLng;
    private Boolean reminderEnabled;
    private Integer reminderMinutesBefore;
    private String notes;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

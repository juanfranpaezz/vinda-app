package com.vinda.vinda.model.dto.admin;

import com.vinda.vinda.model.enums.AppointmentStatus;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminAppointmentListItemDTO {

    private Long id;
    private String companyName;
    private String professionalName;
    private String clientName;
    private String serviceName;
    private LocalDate date;
    private LocalTime startTime;
    private LocalTime endTime;
    private AppointmentStatus status;
    private Boolean isActive;
    private LocalDateTime createdAt;
}

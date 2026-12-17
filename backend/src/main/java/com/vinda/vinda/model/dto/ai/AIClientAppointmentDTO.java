package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

/**
 * DTO representing a client's booked appointment, used by the AI receptionist
 * to show the client their upcoming appointments (e.g. for cancellation flow).
 *
 * @since 2026-04-13 (WA cancellation feature)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AIClientAppointmentDTO {

    private Long appointmentId;
    private LocalDate date;
    private LocalTime startTime;
    private LocalTime endTime;
    private String serviceName;
    private String professionalName;
    private String branchName;
    private String clientName;
    private String status;
}

package com.vinda.vinda.model.dto.professional;

import com.vinda.vinda.model.enums.AppointmentStatus;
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
public class BriefingAppointmentDTO {
    private Long appointmentId;
    private LocalDate date;
    private LocalTime startTime;
    private LocalTime endTime;
    private AppointmentStatus status;

    private Long clientId;
    private String clientName;
    private String clientPhone;
    private String clientEmail;

    private Long serviceId;
    private String serviceName;

    private String roomName;
    private String branchName;

    /** Cantidad de visitas COMPLETED de este cliente con este profesional. */
    private int visitCount;
    /** Días desde la última visita COMPLETED (null si es primera vez). */
    private Integer daysSinceLastVisit;
    /** Primera línea de la nota más reciente del profesional sobre este cliente. */
    private String lastNote;
    /** ID de la nota más reciente (para edición rápida). */
    private Long lastNoteId;
}

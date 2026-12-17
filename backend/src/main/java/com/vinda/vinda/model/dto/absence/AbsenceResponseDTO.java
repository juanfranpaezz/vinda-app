package com.vinda.vinda.model.dto.absence;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.vinda.vinda.model.enums.AbsenceStatus;
import com.vinda.vinda.model.enums.AbsenceType;
import lombok.Builder;
import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO de respuesta para una ausencia profesional.
 */
@Data
@Builder
public class AbsenceResponseDTO {

    private Long id;
    private Long professionalId;
    private String professionalName;
    private Long companyId;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate startDate;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate endDate;

    private AbsenceType absenceType;
    private AbsenceStatus status;

    private String reason;
    private String rejectionReason;

    private Long createdById;
    private String createdByName;
    private Long resolvedById;
    private String resolvedByName;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime resolvedAt;

    private Integer affectedAppointmentsCount;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime notifiedAt;

    @JsonFormat(pattern = "yyyy-MM-dd'T'HH:mm:ss")
    private LocalDateTime createdAt;

    private List<DayPatternDTO> dayPatterns;

    /** Computado desde status == CANCELLED para compatibilidad con clientes. */
    private Boolean cancelled;
}

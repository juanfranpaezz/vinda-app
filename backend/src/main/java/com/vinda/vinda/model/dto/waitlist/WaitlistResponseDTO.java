package com.vinda.vinda.model.dto.waitlist;

import com.vinda.vinda.model.entity.Waitlist;
import com.vinda.vinda.model.entity.Waitlist.WaitlistType;

import java.time.LocalDateTime;

/**
 * DTO de respuesta para entradas de waitlist.
 * Evita bucles de serialización JSON con las entidades relacionadas.
 */
public record WaitlistResponseDTO(
        Long id,
        Long userId,
        String userFullName,
        Long companyId,
        String companyName,
        Long serviceId,
        String serviceName,
        Long professionalId,
        String professionalName,
        WaitlistType waitlistType,
        Long currentAppointmentId,
        LocalDateTime desiredDateBefore,
        Boolean isActive,
        Long offeredAppointmentId,
        LocalDateTime notifiedAt,
        LocalDateTime createdAt
) {
    public static WaitlistResponseDTO from(Waitlist w) {
        return new WaitlistResponseDTO(
                w.getId(),
                w.getUser().getId(),
                w.getUser().getFullName(),
                w.getCompany().getId(),
                w.getCompany().getName(),
                w.getService().getId(),
                w.getService().getName(),
                w.getProfessional() != null ? w.getProfessional().getId() : null,
                w.getProfessional() != null ? w.getProfessional().getUserAccount().getFullName() : null,
                w.getWaitlistType(),
                w.getCurrentAppointment() != null ? w.getCurrentAppointment().getId() : null,
                w.getDesiredDateBefore(),
                w.getIsActive(),
                w.getOfferedAppointmentId(),
                w.getNotifiedAt(),
                w.getCreatedAt()
        );
    }
}

package com.vinda.vinda.mapper;

import com.vinda.vinda.model.dto.fixedclass.*;
import com.vinda.vinda.model.entity.FixedClassEnrollment;
import com.vinda.vinda.model.entity.FixedClassWaitlist;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class FixedClassMapper {

    public FixedClassEnrollmentResponseDTO toDTO(FixedClassEnrollment e) {
        return FixedClassEnrollmentResponseDTO.builder()
                .id(e.getId())
                .clientId(e.getClient() != null ? e.getClient().getId() : null)
                .clientName(e.getClient() != null ? e.getClient().getFullName() : null)
                .companyId(e.getCompany() != null ? e.getCompany().getId() : null)
                .scheduleSetId(e.getScheduleSet() != null ? e.getScheduleSet().getId() : null)
                .scheduleSetName(e.getScheduleSet() != null ? e.getScheduleSet().getName() : null)
                .periodStart(e.getPeriodStart())
                .periodEnd(e.getPeriodEnd())
                .status(e.getStatus())
                .isPaid(e.getIsPaid())
                .autoRenew(e.getAutoRenew())
                .paidAmount(e.getPaidAmount())
                .currency(e.getCurrency())
                .createdAt(e.getCreatedAt())
                .build();
    }

    public FixedClassWaitlistResponseDTO toDTO(FixedClassWaitlist w) {
        return FixedClassWaitlistResponseDTO.builder()
                .id(w.getId())
                .userId(w.getUser() != null ? w.getUser().getId() : null)
                .clientName(w.getUser() != null ? w.getUser().getFullName() : null)
                .scheduleSetId(w.getScheduleSet() != null ? w.getScheduleSet().getId() : null)
                .scheduleSetName(w.getScheduleSet() != null ? w.getScheduleSet().getName() : null)
                .desiredPeriodStart(w.getDesiredPeriodStart())
                .isActive(w.getIsActive())
                .notifiedAt(w.getNotifiedAt())
                .createdAt(w.getCreatedAt())
                .build();
    }
}

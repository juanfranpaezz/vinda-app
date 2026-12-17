package com.vinda.vinda.model.dto.admin;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminCompanyListItemDTO {

    private Long id;
    private String name;
    private SubscriptionPlan subscriptionPlan;
    private Boolean isActive;
    private Boolean isTemporarilyClosed;
    private LocalDateTime createdAt;
    private LocalDateTime lastActivity;
    private long professionalsCount;
    private long appointmentsLast30Days;
}

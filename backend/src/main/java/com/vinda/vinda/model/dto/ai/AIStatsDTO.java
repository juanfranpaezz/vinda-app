package com.vinda.vinda.model.dto.ai;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Basic stats DTO returned to the AI receptionist for owner analytics queries.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AIStatsDTO {

    private Long companyId;
    private String period;
    private Long totalAppointments;
    private Long completedAppointments;
    private Long cancelledAppointments;
    private Long scheduledAppointments;
    private Long uniqueClients;
    private BigDecimal totalRevenue;
    private List<TopServiceDTO> topServices;

    @Data
    @NoArgsConstructor
    @AllArgsConstructor
    @Builder
    public static class TopServiceDTO {
        private String serviceName;
        private Long count;
    }
}

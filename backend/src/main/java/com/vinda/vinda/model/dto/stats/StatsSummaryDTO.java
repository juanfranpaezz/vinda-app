package com.vinda.vinda.model.dto.stats;

import lombok.Builder;
import lombok.Data;

import java.math.BigDecimal;

@Data
@Builder
public class StatsSummaryDTO {
    private long completedCount;
    private long cancelledCount;
    private long noShowCount;
    private long totalScheduled;
    private double completionRate;
    private long uniqueClients;
    private BigDecimal registeredIncome;
    private Double deltaCompletedPercent;
    private Double deltaCancelledPercent;
    private Double deltaClientsPercent;
    private Double deltaIncomePercent;
}

package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminStatsDTO {

    private long totalUsers;
    private long totalCompanies;
    private long activeCompanies;
    private long totalAppointmentsToday;
    private long totalAppointmentsThisWeek;
    private long totalAppointmentsThisMonth;
    private long newUsersThisWeek;
    private long newCompaniesThisWeek;
}

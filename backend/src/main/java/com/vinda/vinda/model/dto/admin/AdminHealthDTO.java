package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminHealthDTO {

    private List<InactiveCompanyDTO> inactiveCompanies;
    private List<IncompleteOnboardingDTO> incompleteOnboarding;
    private List<StuckAppointmentDTO> stuckAppointments;
    private List<HighCancellationRateDTO> highCancellationRates;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class InactiveCompanyDTO {
        private Long id;
        private String name;
        private long daysSinceLastAppointment;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class IncompleteOnboardingDTO {
        private Long id;
        private String name;
        private List<String> missingSteps;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class StuckAppointmentDTO {
        private Long id;
        private String status;
        private String date;
        private long daysPending;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class HighCancellationRateDTO {
        private Long companyId;
        private String companyName;
        private double cancelRate;
        private String period;
    }
}

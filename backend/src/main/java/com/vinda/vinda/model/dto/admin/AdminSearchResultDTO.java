package com.vinda.vinda.model.dto.admin;

import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminSearchResultDTO {

    private List<UserResult> users;
    private List<CompanyResult> companies;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class UserResult {
        private Long id;
        private String email;
        private String fullName;
        /** Refactor 2026-04-27: rol global (USER/ADMIN). */
        private AccountRole role;
    }

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class CompanyResult {
        private Long id;
        private String name;
        private SubscriptionPlan plan;
        private Boolean isActive;
    }
}

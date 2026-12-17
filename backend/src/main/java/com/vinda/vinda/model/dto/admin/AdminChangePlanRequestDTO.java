package com.vinda.vinda.model.dto.admin;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AdminChangePlanRequestDTO {

    @NotNull
    private SubscriptionPlan plan;
}

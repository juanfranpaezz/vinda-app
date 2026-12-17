package com.vinda.vinda.model.dto.admin;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class AdminSuspendCompanyRequestDTO {

    private String reason;
    private boolean cancelFutureAppointments;
}

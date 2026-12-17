package com.vinda.vinda.model.dto.company.settings;

import java.math.BigDecimal;

public record BookingConfigResponse(
        int minHoursBeforeBooking,
        Integer maxDaysBeforeBooking,
        boolean allowEmergencyBooking,
        BigDecimal emergencySurcharge,
        boolean emergencyAutoApprove,
        boolean allowDuplicateBooking
) {}

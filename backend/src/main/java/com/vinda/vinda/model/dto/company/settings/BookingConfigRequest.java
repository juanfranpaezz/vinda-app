package com.vinda.vinda.model.dto.company.settings;

import java.math.BigDecimal;

public record BookingConfigRequest(
        Integer minHoursBeforeBooking,
        Integer maxDaysBeforeBooking,
        Boolean allowEmergencyBooking,
        BigDecimal emergencySurcharge,
        Boolean emergencyAutoApprove,
        Boolean allowDuplicateBooking
) {}

package com.vinda.vinda.model.dto.company.settings;

import java.time.LocalDate;

public record ClosureStatusResponse(
        boolean isTemporarilyClosed,
        String closureMessage,
        LocalDate reopensAt
) {}

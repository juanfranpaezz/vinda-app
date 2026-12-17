package com.vinda.vinda.model.dto.company.settings;

import jakarta.validation.constraints.Size;
import java.time.LocalDate;

public record ClosureUpdateRequest(
        Boolean isTemporarilyClosed,
        @Size(max = 500) String closureMessage,
        LocalDate reopensAt
) {}

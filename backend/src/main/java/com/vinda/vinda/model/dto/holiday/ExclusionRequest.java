package com.vinda.vinda.model.dto.holiday;

import java.time.LocalDate;

public record ExclusionRequest(LocalDate date, String name) {}

package com.vinda.vinda.model.dto.holiday;

import java.time.LocalDate;

public record CustomBlockedDateRequest(LocalDate date, String reason, Boolean repeatYearly) {}

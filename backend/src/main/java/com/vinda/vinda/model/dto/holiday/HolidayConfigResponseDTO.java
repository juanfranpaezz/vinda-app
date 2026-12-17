package com.vinda.vinda.model.dto.holiday;

import java.util.List;
import java.util.Set;

public record HolidayConfigResponseDTO(
        Long configId,
        Boolean considerHolidays,
        String countryCode,
        List<HolidayDTO> holidays,
        Set<String> excludedDates,
        List<CustomBlockedDateDTO> customBlockedDates
) {}

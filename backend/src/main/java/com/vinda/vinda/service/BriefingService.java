package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.professional.TodayBriefingDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;

import java.time.LocalDate;

public interface BriefingService {
    TodayBriefingDTO getTodayBriefing(ProfessionalProfile professional, Long companyId);
    TodayBriefingDTO getBriefingForDate(ProfessionalProfile professional, Long companyId, LocalDate date);
}

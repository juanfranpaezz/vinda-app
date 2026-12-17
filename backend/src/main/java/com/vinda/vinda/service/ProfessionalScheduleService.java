package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.schedule.ScheduleBlockDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleResponseDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;

import java.util.List;

public interface ProfessionalScheduleService {
    
    List<ScheduleResponseDTO> getScheduleByProfessional(ProfessionalProfile professional);
    
    void updateSchedule(ProfessionalProfile professional, List<ScheduleBlockDTO> blocks);
    
}


package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.schedule.ScheduleExceptionCreateDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleExceptionResponseDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleException;

import java.time.LocalDate;
import java.util.List;

public interface ScheduleExceptionService {
    
    ScheduleExceptionResponseDTO createException(ProfessionalProfile professional, 
                                                 ScheduleExceptionCreateDTO createDTO);
    
    void deleteException(Long exceptionId, ProfessionalProfile professional);
    
    List<ScheduleExceptionResponseDTO> getExceptionsByDate(ProfessionalProfile professional, 
                                                           LocalDate date);
    
    List<ScheduleExceptionResponseDTO> getExceptionsByDateRange(ProfessionalProfile professional,
                                                                LocalDate fromDate,
                                                                LocalDate toDate);
    
    ScheduleException findById(Long id);
    
    boolean hasActiveAppointmentsInRange(ProfessionalProfile professional,
                                         LocalDate date,
                                         java.time.LocalTime startTime,
                                         java.time.LocalTime endTime);
}


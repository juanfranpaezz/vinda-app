package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.InvalidScheduleException;
import com.vinda.vinda.model.dto.schedule.ScheduleBlockDTO;
import com.vinda.vinda.model.dto.schedule.ScheduleResponseDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalSchedule;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.service.ProfessionalScheduleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class ProfessionalScheduleServiceImpl implements ProfessionalScheduleService {

    private final ProfessionalScheduleRepository scheduleRepository;

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleResponseDTO> getScheduleByProfessional(ProfessionalProfile professional) {
        List<ProfessionalSchedule> schedules = scheduleRepository.findByProfessional(professional);
        return schedules.stream()
                .map(this::mapToDTO)
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void updateSchedule(ProfessionalProfile professional, List<ScheduleBlockDTO> blocks) {
        log.debug("Updating schedule for professional id: {}", professional.getId());
        
        // Eliminar horarios existentes
        List<ProfessionalSchedule> existingSchedules = scheduleRepository.findByProfessional(professional);
        scheduleRepository.deleteAll(existingSchedules);
        
        // Validar y crear nuevos bloques
        for (ScheduleBlockDTO block : blocks) {
            if (block.getEndTime().isBefore(block.getStartTime()) || 
                block.getEndTime().equals(block.getStartTime())) {
                throw new InvalidScheduleException(
                    String.format("End time must be greater than start time for weekday %s", block.getWeekday().getDisplayName())
                );
            }
            
            ProfessionalSchedule schedule = ProfessionalSchedule.builder()
                    .professional(professional)
                    .weekday(block.getWeekday())
                    .startTime(block.getStartTime())
                    .endTime(block.getEndTime())
                    .isActive(true)
                    .build();
            
            scheduleRepository.save(schedule);
        }
        
        log.info("Schedule updated for professional id: {}", professional.getId());
    }

    private ScheduleResponseDTO mapToDTO(ProfessionalSchedule schedule) {
        return ScheduleResponseDTO.builder()
                .id(schedule.getId())
                .weekday(schedule.getWeekday())
                .startTime(schedule.getStartTime())
                .endTime(schedule.getEndTime())
                .isActive(schedule.getIsActive())
                .build();
    }
}


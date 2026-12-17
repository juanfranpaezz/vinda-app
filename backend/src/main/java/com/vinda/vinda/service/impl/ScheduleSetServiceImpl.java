package com.vinda.vinda.service.impl;

import com.vinda.vinda.dto.DayScheduleConfigDTO;
import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.NotFoundException;
import com.vinda.vinda.model.dto.schedule.ScheduleBlockDTO;
import com.vinda.vinda.model.dto.scheduleset.*;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.ScheduleSource;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.ScheduleSetService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de Conjuntos de Horarios.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ScheduleSetServiceImpl implements ScheduleSetService {

    private final ScheduleSetRepository scheduleSetRepository;
    private final ProfessionalScheduleRepository professionalScheduleRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final CompanyRepository companyRepository;

    // ===== CREATE =====

    @Override
    @Transactional
    public ScheduleSetDTO createScheduleSet(Long professionalId, Long companyId, ScheduleSetCreateRequestDTO dto) {
        log.info("Creating schedule set '{}' for professional {} in company {}", 
                 dto.getName(), professionalId, companyId);

        // Cargar entidades
        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new NotFoundException("Professional not found with id: " + professionalId));
        
        Company company = companyId != null 
                ? companyRepository.findById(companyId)
                        .orElseThrow(() -> new NotFoundException("Company not found with id: " + companyId))
                : null;

        // Validar que no exista un conjunto activo con el mismo nombre
        if (scheduleSetRepository.existsByNameAndActive(professional, company, dto.getName(), null)) {
            throw new BadRequestException("Ya existe un conjunto activo con el nombre '" + dto.getName() + "'");
        }

        // Crear entidad ScheduleSet
        ScheduleSet scheduleSet = ScheduleSet.builder()
                .professional(professional)
                .company(company)
                .name(dto.getName())
                .description(dto.getDescription())
                .level(dto.getLevel())
                .slotDurationMinutes(dto.getSlotDurationMinutes())
                .validFrom(dto.getValidFrom())
                .validUntil(dto.getValidUntil())
                .recurrenceType(dto.getRecurrenceType())
                // NO llenar campo deprecated daysOfWeek
                .isActive(true)
                .build();
        
        // Establecer weekdays usando el método optimizado M:N
        if (dto.getDaysOfWeek() != null) {
            List<com.vinda.vinda.model.enums.Weekday> weekdays = dto.getDaysOfWeek().stream()
                    .map(com.vinda.vinda.model.enums.Weekday::fromValue)
                    .collect(Collectors.toList());
            scheduleSet.setWeekdays(weekdays);
        }

        scheduleSet = scheduleSetRepository.save(scheduleSet);

        // Generar bloques de horario
        List<ProfessionalSchedule> blocks = generateScheduleBlocks(scheduleSet, dto.getDayConfigs());
        
        for (ProfessionalSchedule block : blocks) {
            block.setProfessional(professional);
            block.setCompany(company);
            block.setScheduleSet(scheduleSet);
            // batch no se setea aquí, ya no es un campo directo
            block.setIsActive(true);
            block.setIsEditable(true);
            block.setSource(ScheduleSource.SCHEDULE_SET);  // ENUM optimizado
        }

        professionalScheduleRepository.saveAll(blocks);
        
        log.info("Created schedule set {} with {} blocks", scheduleSet.getId(), blocks.size());
        
        return mapToDTO(scheduleSet, blocks);
    }

    // ===== READ =====

    @Override
    @Transactional(readOnly = true)
    public ScheduleSetDTO getScheduleSetById(Long id) {
        ScheduleSet scheduleSet = scheduleSetRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + id));
        
        List<ProfessionalSchedule> blocks = professionalScheduleRepository
                .findByScheduleSet(scheduleSet);
        
        return mapToDTO(scheduleSet, blocks);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ScheduleSetSummaryDTO> getScheduleSetsByProfessional(Long professionalId, Long companyId) {
        ProfessionalProfile professional = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new NotFoundException("Professional not found with id: " + professionalId));
        
        Company company = companyId != null 
                ? companyRepository.findById(companyId).orElse(null)
                : null;

        List<ScheduleSet> scheduleSets = company != null
                ? scheduleSetRepository.findByProfessionalAndCompany(professional, company)
                : scheduleSetRepository.findByProfessional(professional);

        return scheduleSets.stream()
                .map(this::mapToSummaryDTO)
                .collect(Collectors.toList());
    }

    // ===== UPDATE =====

    @Override
    @Transactional
    public ScheduleSetDTO updateScheduleSet(Long id, ScheduleSetCreateRequestDTO dto) {
        log.info("Updating schedule set {}", id);

        ScheduleSet scheduleSet = scheduleSetRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + id));

        // Validar nombre único (excluyendo el actual)
        if (!scheduleSet.getName().equals(dto.getName()) &&
            scheduleSetRepository.existsByNameAndActive(
                    scheduleSet.getProfessional(),
                    scheduleSet.getCompany(),
                    dto.getName(),
                    id)) {
            throw new BadRequestException("Ya existe un conjunto activo con el nombre '" + dto.getName() + "'");
        }

        // Actualizar metadatos
        scheduleSet.setName(dto.getName());
        scheduleSet.setDescription(dto.getDescription());
        scheduleSet.setLevel(dto.getLevel());
        scheduleSet.setSlotDurationMinutes(dto.getSlotDurationMinutes());
        scheduleSet.setValidFrom(dto.getValidFrom());
        scheduleSet.setValidUntil(dto.getValidUntil());
        scheduleSet.setRecurrenceType(dto.getRecurrenceType());
        
        // Actualizar weekdays usando método optimizado M:N
        if (dto.getDaysOfWeek() != null) {
            List<com.vinda.vinda.model.enums.Weekday> weekdays = dto.getDaysOfWeek().stream()
                    .map(com.vinda.vinda.model.enums.Weekday::fromValue)
                    .collect(Collectors.toList());
            scheduleSet.setWeekdays(weekdays);
        }

        scheduleSet = scheduleSetRepository.save(scheduleSet);

        // Eliminar bloques existentes
        List<ProfessionalSchedule> oldBlocks = professionalScheduleRepository
                .findByScheduleSet(scheduleSet);
        professionalScheduleRepository.deleteAll(oldBlocks);

        // Generar nuevos bloques
        List<ProfessionalSchedule> newBlocks = generateScheduleBlocks(scheduleSet, dto.getDayConfigs());
        
        for (ProfessionalSchedule block : newBlocks) {
            block.setProfessional(scheduleSet.getProfessional());
            block.setCompany(scheduleSet.getCompany());
            block.setScheduleSet(scheduleSet);
            // batch no se setea aquí, ya no es un campo directo
            block.setIsActive(true);
            block.setIsEditable(true);
            block.setSource(ScheduleSource.SCHEDULE_SET);  // ENUM optimizado
        }

        professionalScheduleRepository.saveAll(newBlocks);

        log.info("Updated schedule set {} with {} blocks", id, newBlocks.size());
        
        return mapToDTO(scheduleSet, newBlocks);
    }

    // ===== DELETE =====

    @Override
    @Transactional
    public void deleteScheduleSet(Long id) {
        log.info("Soft deleting schedule set {}", id);

        ScheduleSet scheduleSet = scheduleSetRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + id));

        scheduleSet.setIsActive(false);
        scheduleSetRepository.save(scheduleSet);

        // Desactivar bloques asociados
        List<ProfessionalSchedule> blocks = professionalScheduleRepository
                .findByScheduleSet(scheduleSet);
        
        blocks.forEach(block -> block.setIsActive(false));
        professionalScheduleRepository.saveAll(blocks);

        log.info("Soft deleted schedule set {} and {} blocks", id, blocks.size());
    }

    @Override
    @Transactional
    public void hardDeleteScheduleSet(Long id) {
        log.info("Hard deleting schedule set {}", id);

        ScheduleSet scheduleSet = scheduleSetRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + id));

        // Los bloques se eliminarán en cascada gracias a orphanRemoval=true
        scheduleSetRepository.delete(scheduleSet);

        log.info("Hard deleted schedule set {}", id);
    }

    // ===== OPERACIONES AVANZADAS =====

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalSchedule> getScheduleBlocksBySet(Long scheduleSetId) {
        ScheduleSet scheduleSet = scheduleSetRepository.findById(scheduleSetId)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + scheduleSetId));
        
        return professionalScheduleRepository.findByScheduleSet(scheduleSet);
    }

    @Override
    @Transactional(readOnly = true)
    public ScheduleSetPreviewDTO previewScheduleSet(ScheduleSetCreateRequestDTO dto) {
        log.debug("Generating preview for schedule set '{}'", dto.getName());

        // Generar bloques temporales (sin persistir)
        List<ScheduleBlockDTO> blocks = new ArrayList<>();
        Map<com.vinda.vinda.model.enums.Weekday, Integer> blocksByDay = new HashMap<>();

        for (DayScheduleConfigDTO dayConfig : dto.getDayConfigs()) {
            List<ScheduleBlockDTO> dayBlocks = generateDayBlocks(
                    dayConfig,
                    dto.getSlotDurationMinutes()
            );
            
            blocks.addAll(dayBlocks);
            blocksByDay.put(dayConfig.getWeekday(), dayBlocks.size());
        }

        String summary = generateSummary(dto.getDaysOfWeek(), dto.getSlotDurationMinutes());

        return ScheduleSetPreviewDTO.builder()
                .totalBlocks(blocks.size())
                .blocksByDay(blocksByDay)
                .summary(summary)
                .sampleBlocks(blocks.stream().limit(5).collect(Collectors.toList()))
                .build();
    }

    // ===== ACTIVACIÓN/DESACTIVACIÓN =====

    @Override
    @Transactional
    public void activateScheduleSet(Long id) {
        // HOTFIX-NEW-01 (2026-04-25): Use findByIdIncludingInactive — regular findById
        // is filtered by @SQLRestriction("is_active = true") added in B6 F-10, so it
        // returns Optional.empty() for soft-deleted ScheduleSet rows and the orElseThrow
        // fires before isActive can flip. Same applies to the cascade load of blocks below.
        ScheduleSet scheduleSet = scheduleSetRepository.findByIdIncludingInactive(id)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + id));

        scheduleSet.setIsActive(true);
        scheduleSetRepository.save(scheduleSet);

        // Activar bloques — usar variante "IncludingInactive" para que el cascade alcance
        // los bloques previamente deshabilitados (sin esto quedan huérfanos isActive=false).
        List<ProfessionalSchedule> blocks = professionalScheduleRepository
                .findByScheduleSetIdIncludingInactive(id);
        blocks.forEach(block -> block.setIsActive(true));
        professionalScheduleRepository.saveAll(blocks);

        log.info("Activated schedule set {} and {} blocks", id, blocks.size());
    }

    @Override
    @Transactional
    public void deactivateScheduleSet(Long id) {
        ScheduleSet scheduleSet = scheduleSetRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + id));
        
        scheduleSet.setIsActive(false);
        scheduleSetRepository.save(scheduleSet);

        // Desactivar bloques
        List<ProfessionalSchedule> blocks = professionalScheduleRepository
                .findByScheduleSet(scheduleSet);
        blocks.forEach(block -> block.setIsActive(false));
        professionalScheduleRepository.saveAll(blocks);

        log.info("Deactivated schedule set {} and {} blocks", id, blocks.size());
    }

    // ===== DUPLICACIÓN =====

    @Override
    @Transactional
    public ScheduleSetDTO duplicateScheduleSet(Long id, String newName) {
        log.info("Duplicating schedule set {} with new name '{}'", id, newName);

        ScheduleSet original = scheduleSetRepository.findById(id)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + id));

        // Validar nombre único
        if (scheduleSetRepository.existsByNameAndActive(
                original.getProfessional(),
                original.getCompany(),
                newName,
                null)) {
            throw new BadRequestException("Ya existe un conjunto activo con el nombre '" + newName + "'");
        }

        // Crear copia
        ScheduleSet duplicate = ScheduleSet.builder()
                .professional(original.getProfessional())
                .company(original.getCompany())
                .name(newName)
                .description(original.getDescription())
                .slotDurationMinutes(original.getSlotDurationMinutes())
                .validFrom(original.getValidFrom())
                .validUntil(original.getValidUntil())
                .recurrenceType(original.getRecurrenceType())
                // NO copiar campo deprecated
                .isActive(true)
                .build();
        
        // Copiar weekdays usando método optimizado
        duplicate.setWeekdays(original.getWeekdays());

        duplicate = scheduleSetRepository.save(duplicate);

        // Copiar bloques
        List<ProfessionalSchedule> originalBlocks = professionalScheduleRepository
                .findByScheduleSet(original);

        List<ProfessionalSchedule> duplicateBlocks = new ArrayList<>();
        for (ProfessionalSchedule originalBlock : originalBlocks) {
            ProfessionalSchedule duplicateBlock = ProfessionalSchedule.builder()
                    .professional(duplicate.getProfessional())
                    .company(duplicate.getCompany())
                    .scheduleSet(duplicate)
                    // batch no se setea aquí
                    .weekday(originalBlock.getWeekday())
                    .startTime(originalBlock.getStartTime())
                    .endTime(originalBlock.getEndTime())
                    .isActive(true)
                    .isEditable(true)
                    .source(ScheduleSource.SCHEDULE_SET)  // ENUM optimizado
                    .build();
            
            duplicateBlocks.add(duplicateBlock);
        }

        professionalScheduleRepository.saveAll(duplicateBlocks);

        log.info("Duplicated schedule set {} to {} with {} blocks", id, duplicate.getId(), duplicateBlocks.size());

        return mapToDTO(duplicate, duplicateBlocks);
    }

    // ===== ELIMINACIÓN MASIVA =====

    @Override
    @Transactional
    public int deleteScheduleBlocksBySet(Long scheduleSetId) {
        ScheduleSet scheduleSet = scheduleSetRepository.findById(scheduleSetId)
                .orElseThrow(() -> new NotFoundException("Schedule set not found with id: " + scheduleSetId));
        
        List<ProfessionalSchedule> blocks = professionalScheduleRepository
                .findByScheduleSet(scheduleSet);
        
        professionalScheduleRepository.deleteAll(blocks);
        
        log.info("Deleted {} blocks from schedule set {}", blocks.size(), scheduleSetId);
        
        return blocks.size();
    }

    @Override
    @Transactional
    public int deleteScheduleBlocksByCriteria(DeleteScheduleCriteriaDTO criteria) {
        log.info("Deleting schedule blocks by criteria");
        
        // Si se especifica scheduleSetId, eliminar todo el conjunto
        if (criteria.getScheduleSetId() != null) {
            return deleteScheduleBlocksBySet(criteria.getScheduleSetId());
        }
        
        // Si se especifica batchId, eliminar por batch
        if (criteria.getBatchId() != null) {
            List<ProfessionalSchedule> blocks = professionalScheduleRepository
                    .findByBatchId(criteria.getBatchId());
            professionalScheduleRepository.deleteAll(blocks);
            log.info("Deleted {} blocks with batchId {}", blocks.size(), criteria.getBatchId());
            return blocks.size();
        }
        
        // TODO: Implementar eliminación por otros criterios (weekdays, dateRange, etc)
        // Por ahora solo soportamos scheduleSetId y batchId
        
        log.warn("No supported criteria provided for bulk delete");
        return 0;
    }

    // ===== MÉTODOS HELPER PRIVADOS =====

    /**
     * Genera bloques de horario a partir de un Schedule Set y configuración de días.
     */
    private List<ProfessionalSchedule> generateScheduleBlocks(
            ScheduleSet scheduleSet,
            List<DayScheduleConfigDTO> dayConfigs) {
        
        List<ProfessionalSchedule> blocks = new ArrayList<>();

        for (DayScheduleConfigDTO dayConfig : dayConfigs) {
            LocalTime currentTime = dayConfig.getStartTime();
            LocalTime endTime = dayConfig.getEndTime();
            int slotMinutes = scheduleSet.getSlotDurationMinutes();

            while (currentTime.plusMinutes(slotMinutes).isBefore(endTime) ||
                   currentTime.plusMinutes(slotMinutes).equals(endTime)) {
                
                ProfessionalSchedule block = ProfessionalSchedule.builder()
                        .weekday(dayConfig.getWeekday())
                        .startTime(currentTime)
                        .endTime(currentTime.plusMinutes(slotMinutes))
                        .build();
                
                blocks.add(block);
                currentTime = currentTime.plusMinutes(slotMinutes);
            }
        }

        return blocks;
    }

    /**
     * Genera bloques DTO para vista previa (sin persistir).
     */
    private List<ScheduleBlockDTO> generateDayBlocks(
            DayScheduleConfigDTO dayConfig,
            int slotMinutes) {
        
        List<ScheduleBlockDTO> blocks = new ArrayList<>();
        LocalTime currentTime = dayConfig.getStartTime();
        LocalTime endTime = dayConfig.getEndTime();

        while (currentTime.plusMinutes(slotMinutes).isBefore(endTime) ||
               currentTime.plusMinutes(slotMinutes).equals(endTime)) {
            
            ScheduleBlockDTO block = new ScheduleBlockDTO();
            block.setWeekday(dayConfig.getWeekday());
            block.setStartTime(currentTime);
            block.setEndTime(currentTime.plusMinutes(slotMinutes));
            
            blocks.add(block);
            currentTime = currentTime.plusMinutes(slotMinutes);
        }

        return blocks;
    }

    /**
     * Genera resumen legible del conjunto.
     * Ejemplo: "Lun-Vie, 9:00-18:00 • 60 min"
     */
    private String generateSummary(List<Integer> daysOfWeek, int slotMinutes) {
        String daysStr = daysOfWeek.stream()
                .sorted()
                .map(this::getDayName)
                .collect(Collectors.joining("-"));
        
        return String.format("%s • %d min", daysStr, slotMinutes);
    }

    /**
     * Convierte número de día a nombre abreviado.
     */
    private String getDayName(int weekday) {
        switch (weekday) {
            case 1: return "Lun";
            case 2: return "Mar";
            case 3: return "Mié";
            case 4: return "Jue";
            case 5: return "Vie";
            case 6: return "Sáb";
            case 7: return "Dom";
            default: return "?";
        }
    }

    /**
     * Mapea entidad ScheduleSet + bloques a DTO completo.
     */
    private ScheduleSetDTO mapToDTO(ScheduleSet scheduleSet, List<ProfessionalSchedule> blocks) {
        // Usar método optimizado M:N para obtener weekdays
        List<Integer> daysOfWeek = scheduleSet.getWeekdays().stream()
                .map(com.vinda.vinda.model.enums.Weekday::getValue)
                .collect(Collectors.toList());

        List<ScheduleBlockDTO> blockDTOs = blocks.stream()
                .map(block -> {
                    ScheduleBlockDTO dto = new ScheduleBlockDTO();
                    dto.setWeekday(block.getWeekday());
                    dto.setStartTime(block.getStartTime());
                    dto.setEndTime(block.getEndTime());
                    return dto;
                })
                .collect(Collectors.toList());

        String summary = generateSummary(daysOfWeek, scheduleSet.getSlotDurationMinutes());

        return ScheduleSetDTO.builder()
                .id(scheduleSet.getId())
                .professionalId(scheduleSet.getProfessional().getId())
                .companyId(scheduleSet.getCompany() != null ? scheduleSet.getCompany().getId() : null)
                .name(scheduleSet.getName())
                .description(scheduleSet.getDescription())
                .level(scheduleSet.getLevel())
                .slotDurationMinutes(scheduleSet.getSlotDurationMinutes())
                .validFrom(scheduleSet.getValidFrom())
                .validUntil(scheduleSet.getValidUntil())
                .recurrenceType(scheduleSet.getRecurrenceType())
                .daysOfWeek(daysOfWeek)
                .isActive(scheduleSet.getIsActive())
                .batchId(scheduleSet.getBatchId())
                .createdAt(scheduleSet.getCreatedAt())
                .updatedAt(scheduleSet.getUpdatedAt())
                .scheduleBlocks(blockDTOs)
                .totalBlocks(blocks.size())
                .summary(summary)
                .build();
    }

    /**
     * Mapea entidad ScheduleSet a DTO resumido.
     */
    private ScheduleSetSummaryDTO mapToSummaryDTO(ScheduleSet scheduleSet) {
        int totalBlocks = professionalScheduleRepository
                .findByScheduleSet(scheduleSet)
                .size();

        // Usar método optimizado M:N
        List<Integer> daysOfWeek = scheduleSet.getWeekdays().stream()
                .map(com.vinda.vinda.model.enums.Weekday::getValue)
                .collect(Collectors.toList());

        String summary = generateSummary(daysOfWeek, scheduleSet.getSlotDurationMinutes());

        return ScheduleSetSummaryDTO.builder()
                .id(scheduleSet.getId())
                .name(scheduleSet.getName())
                .description(scheduleSet.getDescription())
                .level(scheduleSet.getLevel())
                .summary(summary)
                .totalBlocks(totalBlocks)
                .validFrom(scheduleSet.getValidFrom())
                .validUntil(scheduleSet.getValidUntil())
                .isActive(scheduleSet.getIsActive())
                .createdAt(scheduleSet.getCreatedAt())
                .build();
    }
}


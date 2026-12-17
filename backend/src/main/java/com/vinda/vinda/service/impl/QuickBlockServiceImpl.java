package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.absence.QuickBlockRequestDTO;
import com.vinda.vinda.model.dto.absence.QuickBlockResponseDTO;
import com.vinda.vinda.model.entity.AbsenceDayPattern;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalAbsence;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.AbsenceStatus;
import com.vinda.vinda.model.enums.AbsenceType;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalAbsenceRepository;
import com.vinda.vinda.service.QuickBlockService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor
public class QuickBlockServiceImpl implements QuickBlockService {

    private final ProfessionalAbsenceRepository absenceRepository;
    private final AppointmentRepository appointmentRepository;

    @Override
    @Transactional
    public QuickBlockResponseDTO createBlock(ProfessionalProfile professional, Company company, QuickBlockRequestDTO dto) {
        LocalDate date = dto.getDate();
        LocalTime startTime = dto.getStartTime();
        LocalTime endTime = dto.getEndTime();

        // Validate time range
        if (!endTime.isAfter(startTime)) {
            throw new IllegalArgumentException("La hora de fin debe ser posterior a la hora de inicio");
        }

        // Reject blocks in the past (allow today)
        if (date.isBefore(LocalDate.now())) {
            throw new IllegalArgumentException("No se puede bloquear una fecha pasada");
        }

        // Reject if past time for today
        if (date.isEqual(LocalDate.now()) && startTime.isBefore(LocalTime.now())) {
            throw new IllegalArgumentException("No se puede bloquear un horario que ya pasó");
        }

        // Check for conflicting CONFIRMED appointments
        List<Appointment> appointmentsOnDate = appointmentRepository.findByProfessionalAndDate(professional, date);
        boolean hasConflict = appointmentsOnDate.stream()
                .filter(a -> a.getStatus() == AppointmentStatus.CONFIRMED)
                .anyMatch(a -> {
                    LocalTime aptStart = a.getStartTime();
                    LocalTime aptEnd = a.getEndTime();
                    // Overlap: block starts before apt ends AND block ends after apt starts
                    return startTime.isBefore(aptEnd) && endTime.isAfter(aptStart);
                });

        if (hasConflict) {
            throw new IllegalArgumentException(
                    "Existe un turno confirmado en ese horario. No se puede bloquear.");
        }

        // Build the absence entity as a QUICK_BLOCK (auto-approved)
        Weekday weekday = Weekday.fromValue(date.getDayOfWeek().getValue());

        AbsenceDayPattern pattern = AbsenceDayPattern.builder()
                .dayOfWeek(weekday)
                .allDay(false)
                .startTime(startTime)
                .endTime(endTime)
                .build();

        ProfessionalAbsence block = ProfessionalAbsence.builder()
                .professional(professional)
                .company(company)
                .startDate(date)
                .endDate(date)
                .absenceType(AbsenceType.QUICK_BLOCK)
                .status(AbsenceStatus.APPROVED) // Auto-approved, no owner flow
                .reason(dto.getReason())
                .build();

        // Associate pattern with the block
        pattern.setAbsence(block);
        block.getDayPatterns().add(pattern);

        ProfessionalAbsence saved = absenceRepository.save(block);
        log.info("QuickBlock created: professional={} company={} date={} {}–{}",
                professional.getId(), company.getId(), date, startTime, endTime);

        return toResponseDTO(saved, startTime, endTime);
    }

    @Override
    @Transactional(readOnly = true)
    public List<QuickBlockResponseDTO> listBlocks(ProfessionalProfile professional, Company company) {
        return absenceRepository.findByProfessionalAndCompanyAndAbsenceTypeOrderByStartDateDesc(
                        professional, company, AbsenceType.QUICK_BLOCK)
                .stream()
                .map(abs -> {
                    LocalTime start = null;
                    LocalTime end = null;
                    if (!abs.getDayPatterns().isEmpty()) {
                        AbsenceDayPattern p = abs.getDayPatterns().get(0);
                        start = p.getStartTime();
                        end = p.getEndTime();
                    }
                    return toResponseDTO(abs, start, end);
                })
                .collect(Collectors.toList());
    }

    @Override
    @Transactional
    public void cancelBlock(Long blockId, ProfessionalProfile professional, Company company) {
        ProfessionalAbsence block = absenceRepository.findById(blockId)
                .orElseThrow(() -> new EntityNotFoundException("Bloqueo no encontrado"));

        if (!block.getProfessional().getId().equals(professional.getId())) {
            throw new IllegalArgumentException("No tenés permiso para cancelar este bloqueo");
        }
        if (!block.getCompany().getId().equals(company.getId())) {
            throw new IllegalArgumentException("El bloqueo no pertenece a esta empresa");
        }
        if (block.getAbsenceType() != AbsenceType.QUICK_BLOCK) {
            throw new IllegalArgumentException("Este registro no es un bloqueo rápido");
        }

        block.setStatus(AbsenceStatus.CANCELLED);
        absenceRepository.save(block);
        log.info("QuickBlock cancelled: id={} professional={}", blockId, professional.getId());
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    private QuickBlockResponseDTO toResponseDTO(ProfessionalAbsence abs, LocalTime startTime, LocalTime endTime) {
        String professionalName = null;
        if (abs.getProfessional() != null && abs.getProfessional().getUserAccount() != null) {
            var ua = abs.getProfessional().getUserAccount();
            professionalName = ua.getFullName();
        }

        return QuickBlockResponseDTO.builder()
                .id(abs.getId())
                .date(abs.getStartDate())
                .startTime(startTime)
                .endTime(endTime)
                .reason(abs.getReason())
                .professionalId(abs.getProfessional() != null ? abs.getProfessional().getId() : null)
                .professionalName(professionalName)
                .companyId(abs.getCompany() != null ? abs.getCompany().getId() : null)
                .createdAt(abs.getCreatedAt())
                .build();
    }
}

package com.vinda.vinda.service;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.repository.*;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.AccessDeniedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.*;
import java.util.stream.Collectors;

/**
 * Gestión de empleados "solo horarios" (scheduleOnly).
 * Permite al owner marcar profesionales como "solo horarios" y consultar
 * sus grillas de trabajo sin interacción con el flujo de reservas.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class EmployeeScheduleService {

    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final ScheduleSetRepository scheduleSetRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final CompanyRepository companyRepository;

    /**
     * Toggle: marcar/desmarcar un profesional como "solo horarios" en una empresa.
     */
    @Transactional
    public void setScheduleOnly(Long professionalId, Long companyId, boolean scheduleOnly) {
        ProfessionalProfile prof = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalProfile", professionalId));
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        ProfessionalCompanyAssignment assignment = assignmentRepository
                .findByProfessionalAndCompanyAndIsActiveTrue(prof, company)
                .orElseThrow(() -> new IllegalStateException(
                        "El profesional no tiene asignación activa en esta empresa"));

        // Si se intenta activar reservas (scheduleOnly=false) en una empresa no visible al público, bloquear
        if (!scheduleOnly && !Boolean.TRUE.equals(company.getVisibleInPublicSearch())) {
            throw new IllegalStateException(
                    "Para que este profesional reciba reservas, la empresa debe estar abierta al público. " +
                    "Activá la opción \"Mostrar empresa en búsqueda\" en configuración; la empresa volverá a aparecer en la búsqueda.");
        }

        assignment.setScheduleOnly(scheduleOnly);
        assignmentRepository.save(assignment);

        log.info("[EmployeeSchedule] Professional {} in company {} → scheduleOnly={}",
                professionalId, companyId, scheduleOnly);
    }

    /**
     * Lista todos los empleados "solo horarios" de una empresa con sus schedule sets.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getScheduleOnlyEmployees(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        List<ProfessionalCompanyAssignment> assignments =
                assignmentRepository.findByCompanyAndIsActiveTrueAndScheduleOnlyTrue(company);

        return assignments.stream().map(a -> {
            ProfessionalProfile prof = a.getProfessional();
            List<ScheduleSet> sets = scheduleSetRepository
                    .findByProfessionalAndCompanyAndIsActiveTrue(prof, company);

            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("professionalId", prof.getId());
            entry.put("professionalName", prof.getFullName());
            entry.put("scheduleOnly", true);
            entry.put("scheduleSets", sets.stream().map(s -> {
                Map<String, Object> setMap = new LinkedHashMap<>();
                setMap.put("id", s.getId());
                setMap.put("name", s.getName());
                setMap.put("validFrom", s.getValidFrom());
                setMap.put("validUntil", s.getValidUntil());
                setMap.put("weekdays", s.getWeekdays().stream()
                        .map(Enum::name).collect(Collectors.toList()));
                setMap.put("slotDurationMinutes", s.getSlotDurationMinutes());
                return setMap;
            }).collect(Collectors.toList()));
            return entry;
        }).collect(Collectors.toList());
    }

    /**
     * Horarios propios del empleado (vista "Mi semana").
     * Solo devuelve schedule sets activos y vigentes.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getMySchedule(Long professionalId, Long companyId) {
        ProfessionalProfile prof = professionalProfileRepository.findById(professionalId)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalProfile", professionalId));
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        assignmentRepository.findByProfessionalAndCompanyAndIsActiveTrue(prof, company)
                .orElseThrow(() -> new AccessDeniedException("No tenés asignación activa en esta empresa"));

        List<ScheduleSet> sets = scheduleSetRepository
                .findByProfessionalAndCompanyAndIsActiveTrue(prof, company);

        return sets.stream().map(s -> {
            Map<String, Object> setMap = new LinkedHashMap<>();
            setMap.put("id", s.getId());
            setMap.put("name", s.getName());
            setMap.put("validFrom", s.getValidFrom());
            setMap.put("validUntil", s.getValidUntil());
            setMap.put("weekdays", s.getWeekdays().stream()
                    .map(Enum::name).collect(Collectors.toList()));
            setMap.put("slotDurationMinutes", s.getSlotDurationMinutes());

            List<Map<String, Object>> blocks = s.getScheduleBlocks().stream().map(b -> {
                Map<String, Object> block = new LinkedHashMap<>();
                block.put("weekday", b.getWeekday() != null ? b.getWeekday().name() : null);
                block.put("startTime", b.getStartTime());
                block.put("endTime", b.getEndTime());
                return block;
            }).collect(Collectors.toList());
            setMap.put("blocks", blocks);

            return setMap;
        }).collect(Collectors.toList());
    }

    /**
     * Devuelve todas las asignaciones activas de una empresa con su flag scheduleOnly.
     * Para que el owner vea quién es "solo horarios" y quién no.
     */
    @Transactional(readOnly = true)
    public List<Map<String, Object>> getAssignmentsWithScheduleFlag(Long companyId) {
        Company company = companyRepository.findById(companyId)
                .orElseThrow(() -> new EntityNotFoundException("Company", companyId));

        return assignmentRepository.findByCompanyAndIsActiveTrue(company).stream().map(a -> {
            Map<String, Object> entry = new LinkedHashMap<>();
            entry.put("assignmentId", a.getId());
            entry.put("professionalId", a.getProfessional().getId());
            entry.put("professionalName", a.getProfessional().getFullName());
            entry.put("role", a.getRole().name());
            entry.put("scheduleOnly", Boolean.TRUE.equals(a.getScheduleOnly()));
            return entry;
        }).collect(Collectors.toList());
    }
}

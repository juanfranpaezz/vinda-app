package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.mapper.FixedClassMapper;
import com.vinda.vinda.model.dto.fixedclass.FixedClassEnrollmentResponseDTO;
import com.vinda.vinda.model.dto.fixedclass.FixedClassWaitlistResponseDTO;
import com.vinda.vinda.model.dto.fixedclass.ScheduleSetOptionDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.FixedClassEnrollment;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.ScheduleSet;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ScheduleSetRepository;
import com.vinda.vinda.service.FixedClassEnrollmentService;
import com.vinda.vinda.utils.SecurityUtils;
import com.vinda.vinda.service.FixedClassWaitlistService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/owner/fixed-classes")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerFixedClassController {

    private final FixedClassEnrollmentService enrollmentService;
    private final FixedClassWaitlistService waitlistService;
    private final FixedClassMapper fixedClassMapper;
    private final SecurityUtils securityUtils;
    private final ScheduleSetRepository scheduleSetRepository;
    private final AppointmentRepository appointmentRepository;

    /**
     * Lista de conjuntos de horarios con clase fija habilitada para la empresa.
     * Usado por el panel owner para elegir clase y ver inscriptos/waitlist.
     */
    @GetMapping("/schedule-sets")
    public ResponseEntity<List<ScheduleSetOptionDTO>> getScheduleSetsWithFixedClass(Authentication auth) {
        Company company = resolveCompany(auth);
        List<ScheduleSet> sets = scheduleSetRepository.findByCompanyIdAndAllowFixedClassTrueAndIsActiveTrue(company.getId());
        List<ScheduleSetOptionDTO> list = sets.stream()
                .map(ss -> {
                    Integer cap = ss.getFixedClassMaxCapacity() != null ? ss.getFixedClassMaxCapacity() : 1;
                    return new ScheduleSetOptionDTO(
                            ss.getId(),
                            ss.getName(),
                            ss.getProfessional() != null ? ss.getProfessional().getFullName() : null,
                            ss.getFixedClassMonthlyPrice(),
                            ss.getFixedClassCurrency() != null ? ss.getFixedClassCurrency() : "ARS",
                            cap,
                            cap > 1);
                })
                .toList();
        return ResponseEntity.ok(list);
    }

    @GetMapping("/enrollments/{scheduleSetId}")
    public ResponseEntity<List<FixedClassEnrollmentResponseDTO>> getEnrollments(
            @PathVariable Long scheduleSetId, Authentication auth) {
        Company company = resolveCompany(auth);

        // R-MT-03: cross-check scheduleSet→company before listing enrollments.
        // Reuses validateEnrollmentBelongsToCompany pattern (further below).
        // Prevents data harvesting of enrolled clients from competitor companies (IDOR CWE-639).
        ScheduleSet scheduleSet = scheduleSetRepository.findById(scheduleSetId)
                .orElseThrow(() -> new EntityNotFoundException("ScheduleSet", scheduleSetId));
        if (scheduleSet.getCompany() == null || !scheduleSet.getCompany().getId().equals(company.getId())) {
            throw new org.springframework.security.access.AccessDeniedException(
                    "No tenés permiso para ver las inscripciones de esta clase");
        }

        List<FixedClassEnrollment> enrollments = enrollmentService.getScheduleSetEnrollments(scheduleSetId);
        java.time.LocalDate today = java.time.LocalDate.now();
        return ResponseEntity.ok(enrollments.stream().map(e -> {
            FixedClassEnrollmentResponseDTO dto = fixedClassMapper.toDTO(e);
            try {
                long total = appointmentRepository.countActiveByFixedClassEnrollmentId(e.getId());
                long remaining = appointmentRepository.countFutureByFixedClassEnrollmentId(e.getId(), today);
                dto.setSessionsInPeriod((int) total);
                dto.setSessionsRemaining((int) remaining);
            } catch (Exception ignored) {
                // Non-critical enrichment
            }
            return dto;
        }).toList());
    }

    @PatchMapping("/enrollments/{enrollmentId}/mark-paid")
    public ResponseEntity<FixedClassEnrollmentResponseDTO> markAsPaid(
            @PathVariable Long enrollmentId, Authentication auth) {
        Company company = resolveCompany(auth);
        FixedClassEnrollment paid = enrollmentService.markAsPaid(enrollmentId);
        validateEnrollmentBelongsToCompany(paid, company);
        return ResponseEntity.ok(fixedClassMapper.toDTO(paid));
    }

    @DeleteMapping("/enrollments/{enrollmentId}")
    public ResponseEntity<FixedClassEnrollmentResponseDTO> cancelEnrollment(
            @PathVariable Long enrollmentId, Authentication auth) {
        UserAccount user = securityUtils.getCurrentUserAccount();
        Company company = resolveCompany(auth);
        FixedClassEnrollment cancelled = enrollmentService.cancelEnrollment(enrollmentId, user);
        validateEnrollmentBelongsToCompany(cancelled, company);
        return ResponseEntity.ok(fixedClassMapper.toDTO(cancelled));
    }

    private void validateEnrollmentBelongsToCompany(FixedClassEnrollment enrollment, Company company) {
        if (enrollment.getCompany() == null || !enrollment.getCompany().getId().equals(company.getId())) {
            throw new IllegalStateException("La inscripción no pertenece a esta empresa");
        }
    }

    @GetMapping("/waitlist/{scheduleSetId}")
    public ResponseEntity<List<FixedClassWaitlistResponseDTO>> getWaitlist(
            @PathVariable Long scheduleSetId, Authentication auth) {
        resolveCompany(auth);
        return ResponseEntity.ok(waitlistService.getScheduleSetWaitlist(scheduleSetId)
                .stream().map(fixedClassMapper::toDTO).toList());
    }

    private Company resolveCompany(Authentication auth) {
        return securityUtils.getCurrentOwnerCompany();
    }
}

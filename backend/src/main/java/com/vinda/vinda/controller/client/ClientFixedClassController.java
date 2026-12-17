package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.mapper.FixedClassMapper;
import com.vinda.vinda.model.dto.fixedclass.*;
import com.vinda.vinda.model.entity.FixedClassEnrollment;
import com.vinda.vinda.model.entity.FixedClassWaitlist;
import com.vinda.vinda.model.entity.ScheduleSet;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ScheduleSetRepository;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.FixedClassEnrollmentService;
import com.vinda.vinda.service.FixedClassWaitlistService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

@Slf4j
@RestController
@RequestMapping("/api/client/fixed-classes")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_CLIENT)
public class ClientFixedClassController {

    private final FixedClassEnrollmentService enrollmentService;
    private final FixedClassWaitlistService waitlistService;
    private final FixedClassMapper fixedClassMapper;
    private final ScheduleSetRepository scheduleSetRepository;
    private final CompanyService companyService;
    private final SecurityUtils securityUtils;
    private final UserAccountService userAccountService;

    /**
     * Clases fijas disponibles para inscribirse en una empresa.
     */
    @GetMapping("/available/{companyId}")
    public ResponseEntity<List<ClientFixedClassOfferDTO>> getAvailableForEnrollment(@PathVariable Long companyId) {
        companyService.findById(companyId); // valida que exista
        List<ScheduleSet> sets = scheduleSetRepository.findByCompanyIdAndAllowFixedClassTrueAndIsActiveTrue(companyId);
        List<ClientFixedClassOfferDTO> list = sets.stream()
                .map(ss -> ClientFixedClassOfferDTO.builder()
                        .scheduleSetId(ss.getId())
                        .scheduleSetName(ss.getName())
                        .description(ss.getDescription())
                        .companyId(ss.getCompany() != null ? ss.getCompany().getId() : null)
                        .professionalName(ss.getProfessional() != null ? ss.getProfessional().getFullName() : null)
                        .fixedClassMonthlyPrice(ss.getFixedClassMonthlyPrice())
                        .fixedClassCurrency(ss.getFixedClassCurrency())
                        .fixedClassTrialEnabled(Boolean.TRUE.equals(ss.getFixedClassTrialEnabled()))
                        .build())
                .toList();
        return ResponseEntity.ok(list);
    }

    @PostMapping("/enroll")
    public ResponseEntity<FixedClassEnrollmentResponseDTO> enroll(
            @Valid @RequestBody CreateFixedClassEnrollmentRequestDTO request) {
        UserAccount user = currentUser();
        FixedClassEnrollment enrollment = enrollmentService.enroll(
                user,
                request.getScheduleSetId(),
                Boolean.TRUE.equals(request.getAutoRenew()),
                Boolean.TRUE.equals(request.getIsTrial()));
        return ResponseEntity.status(HttpStatus.CREATED).body(fixedClassMapper.toDTO(enrollment));
    }

    @GetMapping("/my")
    public ResponseEntity<List<FixedClassEnrollmentResponseDTO>> getMyEnrollments() {
        UserAccount user = currentUser();
        List<FixedClassEnrollment> enrollments = enrollmentService.getAllClientEnrollments(user.getId());
        return ResponseEntity.ok(enrollments.stream().map(fixedClassMapper::toDTO).toList());
    }

    @GetMapping("/my/{companyId}")
    public ResponseEntity<List<FixedClassEnrollmentResponseDTO>> getMyEnrollmentsByCompany(
            @PathVariable Long companyId) {
        UserAccount user = currentUser();
        List<FixedClassEnrollment> enrollments = enrollmentService.getClientEnrollments(user.getId(), companyId);
        return ResponseEntity.ok(enrollments.stream().map(fixedClassMapper::toDTO).toList());
    }

    @DeleteMapping("/my/{enrollmentId}")
    public ResponseEntity<FixedClassEnrollmentResponseDTO> cancelEnrollment(@PathVariable Long enrollmentId) {
        UserAccount user = currentUser();
        FixedClassEnrollment cancelled = enrollmentService.cancelEnrollment(enrollmentId, user);
        return ResponseEntity.ok(fixedClassMapper.toDTO(cancelled));
    }

    @PostMapping("/waitlist")
    public ResponseEntity<FixedClassWaitlistResponseDTO> joinWaitlist(
            @Valid @RequestBody FixedClassWaitlistRequestDTO request) {
        UserAccount user = currentUser();
        FixedClassWaitlist entry = waitlistService.joinWaitlist(
                user, request.getScheduleSetId(), request.getDesiredPeriodStart());
        return ResponseEntity.status(HttpStatus.CREATED).body(fixedClassMapper.toDTO(entry));
    }

    @GetMapping("/waitlist")
    public ResponseEntity<List<FixedClassWaitlistResponseDTO>> getMyWaitlists() {
        UserAccount user = currentUser();
        return ResponseEntity.ok(waitlistService.getUserWaitlists(user.getId())
                .stream().map(fixedClassMapper::toDTO).toList());
    }

    @DeleteMapping("/waitlist/{waitlistId}")
    public ResponseEntity<Void> leaveWaitlist(@PathVariable Long waitlistId) {
        UserAccount user = currentUser();
        waitlistService.leaveWaitlist(waitlistId, user);
        return ResponseEntity.noContent().build();
    }

    private UserAccount currentUser() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        return userAccountService.findById(userId);
    }
}

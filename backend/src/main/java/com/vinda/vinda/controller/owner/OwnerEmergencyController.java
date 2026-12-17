package com.vinda.vinda.controller.owner;

import com.vinda.vinda.model.dto.appointment.AppointmentRescheduleDTO;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.company.CompanyEmergencyConfigDTO;
import com.vinda.vinda.model.dto.waitlist.WaitlistResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.mapper.AppointmentMapper;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.stream.Collectors;

/**
 * Controlador REST para gestión de turnos de emergencia por parte del Owner.
 *
 * Endpoints:
 * - GET  /api/owner/companies/{companyId}/emergency-appointments/pending     → Listar pendientes
 * - POST /api/owner/companies/{companyId}/emergency-appointments/{id}/approve → Aprobar
 * - POST /api/owner/companies/{companyId}/emergency-appointments/{id}/reject  → Rechazar
 * - GET  /api/owner/companies/{companyId}/emergency-config                   → Ver configuración
 * - PUT  /api/owner/companies/{companyId}/emergency-config                   → Actualizar configuración
 * - GET  /api/owner/companies/{companyId}/waitlist                            → Lista de espera (Fase 6E)
 *
 * @author VINDA Team
 * @since V1.1 (2026-02)
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/companies")
@RequiredArgsConstructor
// D2-cont-2 Bloque 1 (2026-04-28): SpEL scoped por #companyId del path (Decisión CEO H#7).
// Todos los endpoints en este controller reciben @PathVariable Long companyId.
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class OwnerEmergencyController {

    private final CompanyService companyService;
    private final UserAccountService userAccountService;
    private final AccessControlService accessControlService;
    private final AppointmentRepository appointmentRepository;
    private final AppointmentMapper appointmentMapper;
    private final CompanyRepository companyRepository;
    private final StrikePolicyRepository strikePolicyRepository;
    private final AppointmentService appointmentService;
    private final com.vinda.vinda.service.WaitlistService waitlistService;

    // ==================== LISTA DE ESPERA (Fase 6E) ====================

    /**
     * Lista las entradas activas de lista de espera de la empresa.
     */
    @GetMapping("/{companyId}/waitlist")
    public ResponseEntity<List<WaitlistResponseDTO>> getCompanyWaitlist(
            @PathVariable Long companyId,
            Authentication authentication) {
        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);
        List<WaitlistResponseDTO> list = waitlistService.getByCompanyId(companyId);
        log.info("Owner {} listing {} waitlist entries for company {}", owner.getId(), list.size(), companyId);
        return ResponseEntity.ok(list);
    }

    // ==================== TURNOS PENDIENTES DE APROBACIÓN ====================

    /**
     * Lista los turnos de emergencia pendientes de aprobación de la empresa.
     */
    @GetMapping("/{companyId}/emergency-appointments/pending")
    public ResponseEntity<List<AppointmentResponseDTO>> getPendingEmergencyAppointments(
            @PathVariable Long companyId,
            Authentication authentication) {

        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);

        List<AppointmentResponseDTO> pending = appointmentRepository
                .findPendingEmergencyByCompany(company)
                .stream()
                .map(appointmentMapper::toDTO)
                .collect(Collectors.toList());

        log.info("Owner {} listing {} pending emergency appointments for company {}",
                owner.getId(), pending.size(), companyId);

        return ResponseEntity.ok(pending);
    }

    // ==================== APROBAR / RECHAZAR ====================

    /**
     * Aprueba un turno de emergencia: cambia a CONFIRMED.
     */
    @PostMapping("/{companyId}/emergency-appointments/{appointmentId}/approve")
    public ResponseEntity<AppointmentResponseDTO> approveEmergencyAppointment(
            @PathVariable Long companyId,
            @PathVariable Long appointmentId,
            Authentication authentication) {

        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);

        Appointment appointment = appointmentRepository.findByIdAndCompany(appointmentId, company)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "Appointment", appointmentId));

        if (appointment.getStatus() != AppointmentStatus.EMERGENCY_PENDING) {
            return ResponseEntity.badRequest().build();
        }

        appointment.setStatus(AppointmentStatus.CONFIRMED);
        Appointment saved = appointmentRepository.save(appointment);

        log.info("Owner {} approved emergency appointment {} for company {}",
                owner.getId(), appointmentId, companyId);

        // TODO: notificación al cliente (post-notificaciones)

        return ResponseEntity.ok(appointmentMapper.toDTO(saved));
    }

    /**
     * Rechaza un turno de emergencia: cambia a CANCELLED y libera el slot.
     */
    @PostMapping("/{companyId}/emergency-appointments/{appointmentId}/reject")
    public ResponseEntity<AppointmentResponseDTO> rejectEmergencyAppointment(
            @PathVariable Long companyId,
            @PathVariable Long appointmentId,
            @RequestParam(required = false, defaultValue = "Turno de última hora rechazado por el dueño") String reason,
            Authentication authentication) {

        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);

        Appointment appointment = appointmentRepository.findByIdAndCompany(appointmentId, company)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "Appointment", appointmentId));

        if (appointment.getStatus() != AppointmentStatus.EMERGENCY_PENDING) {
            return ResponseEntity.badRequest().build();
        }

        appointment.cancel(reason, false);  // false = fuera de política (no suma strike al owner)
        // Limpiar datos de emergencia y resetear para dejar el slot libre
        appointment.setStatus(AppointmentStatus.AVAILABLE);
        appointment.setIsEmergency(false);
        appointment.setEmergencySurchargeApplied(null);
        appointment.setCurrentParticipants(0);
        appointment.setClient(null);
        appointment.setClientName(null);
        appointment.setCancelledAt(null);   // Resetear para que quede disponible
        appointment.setCancellationReason(null);
        appointment.setCancelledWithinPolicy(null);
        Appointment saved = appointmentRepository.save(appointment);

        log.info("Owner {} rejected emergency appointment {} for company {}. Slot released.",
                owner.getId(), appointmentId, companyId);

        // TODO: notificación al cliente (post-notificaciones)

        return ResponseEntity.ok(appointmentMapper.toDTO(saved));
    }

    /**
     * Reprograma un turno desde el panel del dueño. No incrementa changesCount del cliente (Fase 4D).
     * PATCH /api/owner/companies/{companyId}/appointments/{appointmentId}/reschedule
     */
    @PatchMapping("/{companyId}/appointments/{appointmentId}/reschedule")
    public ResponseEntity<AppointmentResponseDTO> rescheduleAppointment(
            @PathVariable Long companyId,
            @PathVariable Long appointmentId,
            @Valid @RequestBody AppointmentRescheduleDTO dto,
            Authentication authentication) {

        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);

        appointmentRepository.findByIdAndCompany(appointmentId, company)
                .orElseThrow(() -> new com.vinda.vinda.exception.EntityNotFoundException(
                        "Appointment", appointmentId));

        AppointmentResponseDTO response = appointmentService.rescheduleAppointment(
                appointmentId, dto.getStartAt(), dto.getEndAt(), dto.getModality(),
                com.vinda.vinda.model.enums.AppointmentActor.OWNER);

        log.info("Owner {} rescheduled appointment {} for company {} (no strike to client)",
                owner.getId(), appointmentId, companyId);

        return ResponseEntity.ok(response);
    }

    // ==================== CONFIGURACIÓN DE EMERGENCIA ====================

    /**
     * Obtiene la configuración actual de emergencias de la empresa.
     */
    @GetMapping("/{companyId}/emergency-config")
    public ResponseEntity<CompanyEmergencyConfigDTO> getEmergencyConfig(
            @PathVariable Long companyId,
            Authentication authentication) {

        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);

        // Obtener el plazo mínimo de la StrikePolicy (fuente de verdad del umbral de emergencia)
        Integer minHours = strikePolicyRepository.findByCompany(company)
                .map(p -> p.getMinHoursBeforeCancel())
                .orElse(null);

        CompanyEmergencyConfigDTO config = CompanyEmergencyConfigDTO.builder()
                .allowEmergencyBooking(Boolean.TRUE.equals(company.getAllowEmergencyBooking()))
                .emergencySurcharge(company.getEmergencySurcharge() != null
                        ? company.getEmergencySurcharge()
                        : java.math.BigDecimal.ZERO)
                .emergencyAutoApprove(Boolean.TRUE.equals(company.getEmergencyAutoApprove()))
                .minHoursBeforeCancel(minHours)
                .build();

        return ResponseEntity.ok(config);
    }

    /**
     * Actualiza la configuración de emergencias de la empresa.
     */
    @PutMapping("/{companyId}/emergency-config")
    public ResponseEntity<CompanyEmergencyConfigDTO> updateEmergencyConfig(
            @PathVariable Long companyId,
            @Valid @RequestBody CompanyEmergencyConfigDTO dto,
            Authentication authentication) {

        UserAccount owner = userAccountService.findByEmail(authentication.getName());
        Company company = companyService.findById(companyId);
        accessControlService.validateOwnership(owner, company);

        company.setAllowEmergencyBooking(dto.getAllowEmergencyBooking());
        company.setEmergencySurcharge(dto.getEmergencySurcharge());
        company.setEmergencyAutoApprove(dto.getEmergencyAutoApprove());
        companyRepository.save(company);

        log.info("Owner {} updated emergency config for company {}: allowEmergency={}, surcharge={}, autoApprove={}",
                owner.getId(), companyId,
                dto.getAllowEmergencyBooking(), dto.getEmergencySurcharge(), dto.getEmergencyAutoApprove());

        return ResponseEntity.ok(dto);
    }
}


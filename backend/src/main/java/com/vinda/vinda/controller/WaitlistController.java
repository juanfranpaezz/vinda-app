package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.waitlist.JoinWaitlistRequestDTO;
import com.vinda.vinda.model.dto.waitlist.WaitlistResponseDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.entity.Waitlist.WaitlistType;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.*;
import com.vinda.vinda.service.WaitlistService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.List;

/**
 * Controller para gestión de listas de espera (waitlist).
 *
 *   POST   /api/waitlist                          → unirse a lista de espera
 *   GET    /api/waitlist/my                       → ver mis waitlists activas
 *   POST   /api/waitlist/{id}/accept              → aceptar turno ofrecido
 *   POST   /api/waitlist/{id}/reject              → rechazar turno ofrecido
 *   DELETE /api/waitlist/{id}                     → cancelar inscripción
 */
@Slf4j
@RestController
@RequestMapping("/api/waitlist")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_CLIENT)
public class WaitlistController {

    private final WaitlistService            waitlistService;
    private final ServiceService            serviceService;
    private final ProfessionalProfileService professionalService;
    private final AppointmentRepository     appointmentRepository;
    private final UserAccountService        userAccountService;
    private final SecurityUtils             securityUtils;

    @PostMapping
    public ResponseEntity<WaitlistResponseDTO> joinWaitlist(@Valid @RequestBody JoinWaitlistRequestDTO request) {
        UserAccount user = currentUser();

        Service service = serviceService.getServiceById(request.serviceId());
        if (service == null) {
            return ResponseEntity.badRequest().build();
        }
        Company company = service.getCompany();

        ProfessionalProfile professional = null;
        if (request.professionalId() != null) {
            professional = professionalService.findById(request.professionalId());
        }

        Appointment currentAppointment = null;
        if (request.currentAppointmentId() != null) {
            currentAppointment = appointmentRepository.findById(request.currentAppointmentId()).orElse(null);
            // PENTEST-OFF-06: validar que el turno pertenece al usuario autenticado — previene IDOR
            // donde cliente A asocia su waitlist al turno del cliente B. Se usa bookedByUser porque
            // es el campo canónico post-V1 (client/ClientProfile está @Deprecated desde V1.0).
            if (currentAppointment != null &&
                    (currentAppointment.getBookedByUser() == null ||
                     !currentAppointment.getBookedByUser().getId().equals(user.getId()))) {
                return ResponseEntity.status(HttpStatus.FORBIDDEN)
                        .body(null); // Mensaje genérico — no confirmar existencia del turno ajeno
            }
        }

        Waitlist waitlist = Waitlist.builder()
                .user(user)
                .company(company)
                .service(service)
                .professional(professional)
                .waitlistType(request.waitlistType() != null ? request.waitlistType() : WaitlistType.NEW_SLOT)
                .currentAppointment(currentAppointment)
                .desiredDateBefore(request.desiredDateBefore())
                .isActive(true)
                .build();

        WaitlistResponseDTO saved = waitlistService.joinWaitlist(waitlist);
        return ResponseEntity.status(HttpStatus.CREATED).body(saved);
    }

    @GetMapping("/my")
    public ResponseEntity<List<WaitlistResponseDTO>> getMyWaitlists() {
        UserAccount user = currentUser();
        return ResponseEntity.ok(waitlistService.getUserWaitlists(user.getId()));
    }

    @PostMapping("/{waitlistId}/accept")
    public ResponseEntity<Void> acceptOffer(@PathVariable Long waitlistId) {
        UserAccount user = currentUser();
        waitlistService.acceptOffer(waitlistId, user.getId());
        return ResponseEntity.ok().build();
    }

    @PostMapping("/{waitlistId}/reject")
    public ResponseEntity<Void> rejectOffer(@PathVariable Long waitlistId) {
        UserAccount user = currentUser();
        waitlistService.rejectOffer(waitlistId, user.getId());
        return ResponseEntity.ok().build();
    }

    @DeleteMapping("/{waitlistId}")
    public ResponseEntity<Void> cancelWaitlist(@PathVariable Long waitlistId) {
        UserAccount user = currentUser();
        waitlistService.cancelWaitlist(waitlistId, user.getId());
        return ResponseEntity.noContent().build();
    }

    // ── Helper ──────────────────────────────────────────────────────────────

    private UserAccount currentUser() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) throw new IllegalStateException("Usuario no autenticado");
        return userAccountService.findById(userId);
    }
}

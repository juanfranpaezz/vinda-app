package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import org.springframework.security.access.AccessDeniedException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.appointment.MarkAppointmentPaymentRequestDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.LoyaltyService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.validation.Valid;
import java.time.LocalDateTime;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/owner/appointments")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerAppointmentController {

    private final AppointmentService appointmentService;
    private final StrikeService strikeService;
    private final ClientProfileService clientProfileService;
    private final UserAccountService userAccountService;
    private final UserCompanyContextService userCompanyContextService;
    private final LoyaltyService loyaltyService;

    @PatchMapping("/{id}/no-show")
    public ResponseEntity<AppointmentResponseDTO> markNoShow(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication authentication) {

        validateOwnerAccess(authentication, id);

        Appointment appointment = appointmentService.findById(id);
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED &&
            appointment.getStatus() != AppointmentStatus.COMPLETED) {
            throw new IllegalStateException("Solo se pueden marcar como NO_SHOW los turnos CONFIRMED o COMPLETED");
        }

        boolean justified = body != null && Boolean.TRUE.equals(body.get("justified"));
        String note = body != null ? (String) body.get("note") : null;

        appointment.setStatus(AppointmentStatus.NO_SHOW);
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        appointment.setCancelledAt(TimezoneUtils.nowDateTimeFallback());
        appointment.setCancellationReason("No se presentó al turno");
        appointment.setNoShowJustified(justified);
        appointment.setNoShowNote(note);

        AppointmentResponseDTO response = appointmentService.saveAndMap(appointment);

        if (!justified && appointment.getCompany() != null) {
            ClientProfile strikeTarget = resolveStrikeTarget(appointment);
            if (strikeTarget != null) {
                strikeService.addNoShowStrike(
                        strikeTarget,
                        appointment.getCompany(),
                        "No se presentó al turno del " + appointment.getDate() + " a las " + appointment.getStartTime(),
                        appointment.getBookedForFamilyMember()
                );
            }
        }

        log.info("Appointment {} marked as NO_SHOW by owner (justified={})", id, justified);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/mark-attended")
    public ResponseEntity<AppointmentResponseDTO> markAttended(
            @PathVariable Long id,
            Authentication authentication) {

        validateOwnerAccess(authentication, id);

        Appointment appointment = appointmentService.findById(id);
        if (appointment.getStatus() != AppointmentStatus.CONFIRMED &&
            appointment.getStatus() != AppointmentStatus.NO_SHOW) {
            throw new IllegalStateException("Solo se pueden marcar como asistidos los turnos CONFIRMED o NO_SHOW");
        }

        boolean wasNoShowWithStrike = appointment.getStatus() == AppointmentStatus.NO_SHOW
                && (appointment.getNoShowJustified() == null || !appointment.getNoShowJustified());

        appointment.setStatus(AppointmentStatus.COMPLETED);
        appointment.setNoShowJustified(null);
        appointment.setNoShowNote(null);

        AppointmentResponseDTO response = appointmentService.saveAndMap(appointment);

        if (wasNoShowWithStrike && appointment.getClient() != null && appointment.getCompany() != null) {
            strikeService.removeLastNoShowStrike(
                    appointment.getClient(),
                    appointment.getCompany()
            );
        }

        // Grant loyalty stamp for completed appointment
        try {
            loyaltyService.grantStampForCompletedAppointment(appointment);
        } catch (Exception e) {
            log.warn("Failed to grant loyalty stamp for appointment {}: {}", id, e.getMessage());
        }

        log.info("Appointment {} marked as COMPLETED (attended) by owner", id);
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/payment")
    public ResponseEntity<AppointmentResponseDTO> updatePayment(
            @PathVariable Long id,
            @Valid @RequestBody MarkAppointmentPaymentRequestDTO dto,
            Authentication authentication) {
        validateOwnerAccess(authentication, id);
        Appointment appointment = appointmentService.findById(id);
        AppointmentResponseDTO response = appointmentService.updatePayment(id, dto, appointment.getCompany());
        log.info("Appointment {} payment updated by owner: paid={}", id, dto.getPaid());
        return ResponseEntity.ok(response);
    }

    @PatchMapping("/{id}/cancel")
    public ResponseEntity<AppointmentResponseDTO> cancelAppointment(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication authentication) {

        validateOwnerAccess(authentication, id);

        String reason = body != null && body.get("reason") instanceof String
                ? (String) body.get("reason")
                : "Turno cancelado por el dueño";

        AppointmentResponseDTO response = appointmentService.cancelAppointment(id, reason, com.vinda.vinda.model.enums.AppointmentActor.OWNER);
        log.info("Appointment {} cancelled by owner. Reason: {}", id, reason);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/approve-pending")
    public ResponseEntity<AppointmentResponseDTO> approvePendingAppointment(
            @PathVariable Long id,
            Authentication authentication) {

        validateOwnerAccess(authentication, id);

        Appointment appointment = appointmentService.findById(id);
        if (appointment.getStatus() != AppointmentStatus.PENDING_APPROVAL) {
            return ResponseEntity.badRequest().build();
        }

        appointment.setStatus(AppointmentStatus.CONFIRMED);
        AppointmentResponseDTO response = appointmentService.saveAndMap(appointment);
        log.info("Appointment {} (PENDING_APPROVAL) approved by owner", id);
        return ResponseEntity.ok(response);
    }

    @PostMapping("/{id}/reject-pending")
    public ResponseEntity<AppointmentResponseDTO> rejectPendingAppointment(
            @PathVariable Long id,
            @RequestBody(required = false) Map<String, Object> body,
            Authentication authentication) {

        validateOwnerAccess(authentication, id);

        Appointment appointment = appointmentService.findById(id);
        if (appointment.getStatus() != AppointmentStatus.PENDING_APPROVAL) {
            return ResponseEntity.badRequest().build();
        }

        String reason = body != null && body.get("reason") instanceof String
                ? (String) body.get("reason")
                : "Reserva rechazada por el dueño";

        appointment.cancel(reason, false);
        appointment.setStatus(AppointmentStatus.AVAILABLE);
        appointment.setCurrentParticipants(0);
        appointment.setClient(null);
        appointment.setClientName(null);
        appointment.setCancelledAt(null);
        appointment.setCancellationReason(null);
        appointment.setCancelledWithinPolicy(null);
        AppointmentResponseDTO response = appointmentService.saveAndMap(appointment);
        log.info("Appointment {} (PENDING_APPROVAL) rejected by owner. Slot released.", id);
        return ResponseEntity.ok(response);
    }

    /**
     * Flujo Laura (V1.0 2026-05-21): owner confirma manualmente un turno que quedó en PENDING.
     * El coordinator llamó al cliente, coordinaron pago off-VINDA, y ahora mueve el turno a CONFIRMED.
     */
    @PostMapping("/{id}/confirm-manual")
    public ResponseEntity<AppointmentResponseDTO> confirmManualAppointment(
            @PathVariable Long id,
            Authentication authentication) {

        validateOwnerAccess(authentication, id);

        // Resolve companyId after access check (appointment belongs to this owner)
        Appointment appointment = appointmentService.findById(id);
        Long companyId = appointment.getCompany().getId();

        AppointmentResponseDTO response = appointmentService.confirmManualAppointment(id, companyId);
        log.info("Appointment {} confirmed manually by owner (Flujo Laura)", id);
        return ResponseEntity.ok(response);
    }

    /**
     * FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): undo del confirm-manual dentro de ventana corta (5min).
     * Si Andy clickea "Confirmar reserva" por error, puede deshacerlo dentro de 5min — el turno
     * vuelve a PENDING+manualPendingConfirm=true. Pasada la ventana: 422 UnprocessableEntity.
     *
     * NO se notifica al cliente del undo (trade-off V1.0): Andy debe avisar manualmente si el
     * cliente ya recibió el email de confirmación. Solución completa (delay 5s del email) en V1.1.
     */
    @PostMapping("/{id}/unconfirm-manual")
    public ResponseEntity<AppointmentResponseDTO> unconfirmManualAppointment(
            @PathVariable Long id,
            Authentication authentication) {

        validateOwnerAccess(authentication, id);

        Appointment appointment = appointmentService.findById(id);
        Long companyId = appointment.getCompany().getId();

        AppointmentResponseDTO response = appointmentService.unconfirmManualAppointment(id, companyId);
        log.info("Appointment {} UNCONFIRMED manually by owner (FIX-UX2 undo flow)", id);
        return ResponseEntity.ok(response);
    }

    /**
     * Flujo Laura: lista todos los turnos en PENDING manual para el panel del owner.
     * Permite que el coordinator vea la cola de reservas que necesitan confirmación.
     */
    @GetMapping("/pending-manual")
    public ResponseEntity<java.util.List<AppointmentResponseDTO>> getManualPendingAppointments(
            Authentication authentication) {

        UserAccount user = userAccountService.findByEmail(authentication.getName());
        Long companyId = userCompanyContextService.getOwnerCompany(user)
                .map(c -> c.getId())
                .orElseThrow(() -> new AccessDeniedException("No tenés empresa asociada"));

        java.util.List<AppointmentResponseDTO> pending = appointmentService.getManualPendingAppointments(companyId);
        return ResponseEntity.ok(pending);
    }

    private void validateOwnerAccess(Authentication authentication, Long appointmentId) {
        UserAccount user = userAccountService.findByEmail(authentication.getName());
        Appointment appointment = appointmentService.findById(appointmentId);
        // PENTEST-OFF-03: fail-closed — turno huérfano (sin empresa) no debe ser accesible
        // por ningún owner. Antes era fail-open (return silencioso), permitiendo acceso no autorizado.
        if (appointment.getCompany() == null) {
            throw new AccessDeniedException("Cita sin empresa asociada — acceso denegado");
        }

        boolean hasAccess = userCompanyContextService.getOwnerCompany(user)
                .map(c -> c.getId().equals(appointment.getCompany().getId()))
                .orElse(false);

        if (!hasAccess) {
            hasAccess = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR)
                    .stream().anyMatch(c -> c.getId().equals(appointment.getCompany().getId()));
        }

        if (!hasAccess) {
            throw new com.vinda.vinda.exception.EntityNotFoundException("Appointment", appointmentId);
        }
    }

    private ClientProfile resolveStrikeTarget(Appointment appointment) {
        ClientProfile ownerClient = appointment.getClient();
        FamilyMember bookedFor = appointment.getBookedForFamilyMember();
        if (bookedFor == null) return ownerClient;
        if (bookedFor.hasLinkedAccount()) {
            return clientProfileService.findByUserAccountOptional(bookedFor.getLinkedUser())
                    .orElse(ownerClient);
        }
        return ownerClient;
    }
}

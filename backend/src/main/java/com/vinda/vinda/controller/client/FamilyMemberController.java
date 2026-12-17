package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.family.AcceptTutorRequestDTO;
import com.vinda.vinda.model.dto.family.CreateFamilyMemberRequestDTO;
import com.vinda.vinda.model.dto.family.FamilyMemberResponseDTO;
import com.vinda.vinda.model.dto.family.IncomingFamilyRequestDTO;
import com.vinda.vinda.model.dto.family.ModifyTutorAccessDTO;
import com.vinda.vinda.model.dto.family.UpdateFamilyMemberRequestDTO;
import com.vinda.vinda.model.entity.FamilyMember;
import com.vinda.vinda.model.entity.FamilyMemberTutor;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.FamilyRelationshipStatus;
import com.vinda.vinda.repository.FamilyMemberTutorRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.UserAccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;

/**
 * Endpoints REST para gestión de familiares dependientes.
 * Cualquier usuario autenticado puede gestionar sus familiares.
 *
 * Base URL: /api/family-members
 *
 * @author VINDA Team
 * @since 2026-02-19 (V1.0 - #8 Hijos/Familiares)
 */
@Slf4j
@RestController
@RequestMapping("/api/family-members")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class FamilyMemberController {

    private final FamilyMemberService familyMemberService;
    private final UserAccountService userAccountService;
    private final AppointmentService appointmentService;
    private final FamilyMemberTutorRepository familyMemberTutorRepository;

    // ──────────────────────────────────────────────────────────────────────────
    // LIST
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Lista todos los familiares del usuario autenticado.
     * GET /api/family-members
     */
    @GetMapping
    public ResponseEntity<List<FamilyMemberResponseDTO>> getMyFamilyMembers(Authentication auth) {
        UserAccount user = getCurrentUser(auth);
        List<FamilyMemberResponseDTO> members = familyMemberService.getFamilyMembers(user);
        return ResponseEntity.ok(members);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // CREATE
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Crea un nuevo familiar y asocia al usuario autenticado como tutor primario.
     * POST /api/family-members
     */
    @PostMapping
    public ResponseEntity<FamilyMemberResponseDTO> createFamilyMember(
            @Valid @RequestBody CreateFamilyMemberRequestDTO request,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        FamilyMemberResponseDTO created = familyMemberService.createFamilyMember(request, user);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // UPDATE
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Actualiza datos de un familiar (solo si el usuario es tutor).
     * PUT /api/family-members/{id}
     */
    @PutMapping("/{familyMemberId}")
    public ResponseEntity<FamilyMemberResponseDTO> updateFamilyMember(
            @PathVariable Long familyMemberId,
            @Valid @RequestBody UpdateFamilyMemberRequestDTO request,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        FamilyMemberResponseDTO updated = familyMemberService.updateFamilyMember(familyMemberId, request, user);
        return ResponseEntity.ok(updated);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // DELETE
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Elimina un familiar (solo si el usuario es tutor).
     * DELETE /api/family-members/{id}
     */
    @DeleteMapping("/{familyMemberId}")
    public ResponseEntity<Void> deleteFamilyMember(
            @PathVariable Long familyMemberId,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        familyMemberService.deleteFamilyMember(familyMemberId, user);
        return ResponseEntity.noContent().build();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // APPOINTMENTS OF A FAMILY MEMBER
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Lista los turnos de un familiar en un rango de fechas.
     * Solo accesible para tutores activos del familiar.
     *
     * GET /api/family-members/{id}/appointments?startDate=YYYY-MM-DD&endDate=YYYY-MM-DD
     */
    @GetMapping("/{familyMemberId}/appointments")
    public ResponseEntity<List<AppointmentResponseDTO>> getFamilyMemberAppointments(
            @PathVariable Long familyMemberId,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate startDate,
            @RequestParam @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate endDate,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        FamilyMember member = familyMemberService.findById(familyMemberId);

        // Verificar que el usuario sea tutor activo del familiar
        FamilyMemberTutor relation = familyMemberTutorRepository
                .findActiveByFamilyMemberAndTutor(member, user,
                        List.of(FamilyRelationshipStatus.DIRECT, FamilyRelationshipStatus.ACCEPTED))
                .orElse(null);

        if (relation == null) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }

        List<AppointmentResponseDTO> appointments =
                appointmentService.getAppointmentsForFamilyMember(familyMemberId, startDate, endDate);

        // Modo privado: anonimizar completamente los detalles de cada turno.
        // Solo se exponen: id, date, startTime, endTime, status.
        if (Boolean.TRUE.equals(relation.getIsPrivate())) {
            appointments = appointments.stream()
                    .map(appt -> AppointmentResponseDTO.builder()
                            .id(appt.getId())
                            .date(appt.getDate())
                            .startTime(appt.getStartTime())
                            .endTime(appt.getEndTime())
                            .startAt(appt.getStartAt())
                            .endAt(appt.getEndAt())
                            .status(appt.getStatus())
                            .build())
                    .collect(java.util.stream.Collectors.toList());
        } else {
            // FIX PENTEST-OFF-04 (Agent C2 2026-05-22): el tutor accede via su rol de CLIENT (no
            // owner/supervisor). prefilledWhatsAppUrl es owner-only — null-out antes de retornar.
            appointments = appointments.stream()
                    .map(AppointmentResponseDTO::stripPrivilegedFieldsForClient)
                    .collect(java.util.stream.Collectors.toList());
        }

        return ResponseEntity.ok(appointments);
    }

    // ──────────────────────────────────────────────────────────────────────────
    // ADD TUTOR
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Agrega un tutor secundario a un familiar.
     * Solo lo puede hacer un tutor existente del familiar.
     * POST /api/family-members/{id}/tutors
     *
     * Body: {"tutorUserId": 123}
     */
    @PostMapping("/{familyMemberId}/tutors")
    public ResponseEntity<Void> addTutor(
            @PathVariable Long familyMemberId,
            @Valid @RequestBody AddTutorRequest request,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        familyMemberService.addTutor(familyMemberId, request.getTutorUserId(), user);
        return ResponseEntity.noContent().build();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // FASE 3: INCOMING REQUESTS (vista del FAMILIAR / linked user)
    // ──────────────────────────────────────────────────────────────────────────

    /**
     * Lista todas las solicitudes de tutela del usuario autenticado como familiar.
     * Incluye PENDING, ACCEPTED, REJECTED y REVOKED (excluye DIRECT).
     *
     * GET /api/family-members/incoming-requests
     */
    @GetMapping("/incoming-requests")
    public ResponseEntity<List<IncomingFamilyRequestDTO>> getIncomingRequests(Authentication auth) {
        UserAccount user = getCurrentUser(auth);
        return ResponseEntity.ok(familyMemberService.getIncomingRequests(user));
    }

    /**
     * Cantidad de solicitudes PENDING sin responder.
     * Usado para mostrar el badge en la UI.
     *
     * GET /api/family-members/incoming-requests/count
     */
    @GetMapping("/incoming-requests/count")
    public ResponseEntity<Long> getPendingRequestsCount(Authentication auth) {
        UserAccount user = getCurrentUser(auth);
        return ResponseEntity.ok(familyMemberService.getPendingRequestsCount(user));
    }

    /**
     * El familiar acepta la solicitud de tutela con las opciones de acceso elegidas.
     * Cambia status PENDING → ACCEPTED y notifica al tutor.
     *
     * Body opcional: { "allowManagement": true/false, "privateMode": true/false }
     * Si no se envía body, se acepta con gestión completa (comportamiento por defecto).
     *
     * POST /api/family-members/incoming-requests/{id}/accept
     */
    @PostMapping("/incoming-requests/{tutorRelationId}/accept")
    public ResponseEntity<Void> acceptTutorRequest(
            @PathVariable Long tutorRelationId,
            @Valid @RequestBody(required = false) AcceptTutorRequestDTO options,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        familyMemberService.acceptTutorRequest(
            tutorRelationId, user,
            options != null ? options : new AcceptTutorRequestDTO(true, false)
        );
        return ResponseEntity.noContent().build();
    }

    /**
     * El familiar modifica el nivel de acceso de un tutor en un vínculo ya ACCEPTED.
     * Permite cambiar allowManagement y/o privateMode sin revocar el vínculo.
     *
     * PATCH /api/family-members/incoming-requests/{id}/access
     */
    @PatchMapping("/incoming-requests/{tutorRelationId}/access")
    public ResponseEntity<Void> modifyTutorAccess(
            @PathVariable Long tutorRelationId,
            @Valid @RequestBody ModifyTutorAccessDTO dto,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        familyMemberService.modifyTutorAccess(tutorRelationId, user, dto);
        return ResponseEntity.noContent().build();
    }

    /**
     * El familiar rechaza la solicitud de tutela.
     * Cambia status PENDING → REJECTED y notifica al tutor.
     *
     * POST /api/family-members/incoming-requests/{id}/reject
     */
    @PostMapping("/incoming-requests/{tutorRelationId}/reject")
    public ResponseEntity<Void> rejectTutorRequest(
            @PathVariable Long tutorRelationId,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        familyMemberService.rejectTutorRequest(tutorRelationId, user);
        return ResponseEntity.noContent().build();
    }

    /**
     * El familiar revoca el acceso de un tutor previamente aceptado.
     * Cambia status ACCEPTED → REVOKED y notifica al tutor.
     *
     * POST /api/family-members/incoming-requests/{id}/revoke
     */
    @PostMapping("/incoming-requests/{tutorRelationId}/revoke")
    public ResponseEntity<Void> revokeAccess(
            @PathVariable Long tutorRelationId,
            Authentication auth) {

        UserAccount user = getCurrentUser(auth);
        familyMemberService.revokeAccess(tutorRelationId, user);
        return ResponseEntity.noContent().build();
    }

    // ──────────────────────────────────────────────────────────────────────────
    // HELPERS
    // ──────────────────────────────────────────────────────────────────────────

    private UserAccount getCurrentUser(Authentication auth) {
        return userAccountService.findByEmail(auth.getName());
    }

    /** DTO interno para el body de addTutor. */
    @lombok.Data
    @lombok.NoArgsConstructor
    @lombok.AllArgsConstructor
    public static class AddTutorRequest {
        private Long tutorUserId;
    }
}


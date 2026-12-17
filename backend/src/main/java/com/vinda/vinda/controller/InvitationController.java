package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.dto.AcceptInvitationRequestDTO;
import com.vinda.vinda.model.dto.notification.ProfessionalInvitationDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ProfessionalInvitationService;
import com.vinda.vinda.service.UserAccountService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controlador REST para invitaciones (vista del usuario invitado).
 *
 * Endpoints:
 * - GET /api/invitations/pending - Listar invitaciones pendientes del usuario
 * - POST /api/invitations/{id}/accept - Aceptar invitación
 * - POST /api/invitations/{id}/reject - Rechazar invitación
 *
 * Todos los endpoints requieren autenticación JWT.
 */
@Slf4j
@RestController
@RequestMapping("/api/invitations")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class InvitationController {

    private final ProfessionalInvitationService invitationService;
    private final UserAccountService userAccountService;

    /**
     * Lista invitaciones pendientes del usuario autenticado.
     * 
     * @param authentication Usuario autenticado
     * @return Lista de invitaciones pendientes
     */
    @GetMapping("/pending")
    public ResponseEntity<List<ProfessionalInvitationDTO>> getPendingInvitations(Authentication authentication) {
        String email = authentication.getName();
        List<ProfessionalInvitationDTO> invitations = invitationService.getPendingInvitationsByEmail(email);
        return ResponseEntity.ok(invitations);
    }

    /**
     * Acepta una invitación.
     * 
     * Acciones:
     * - Crea ProfessionalProfile si no existe
     * - Asigna rol PROFESSIONAL
     * - Crea ProfessionalCompanyAssignment
     * - Crea ProfessionalSchedulePermission basado en preferencia del profesional
     * - Marca invitación como ACCEPTED
     * 
     * @param id ID de la invitación
     * @param request Cuerpo de la solicitud con preferencia de gestión de horarios
     * @param authentication Usuario autenticado
     * @return Invitación actualizada
     */
    @PostMapping("/{id}/accept")
    public ResponseEntity<ProfessionalInvitationDTO> acceptInvitation(
            @PathVariable Long id,
            @RequestBody @Valid AcceptInvitationRequestDTO request,
            Authentication authentication
    ) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        ProfessionalInvitationDTO invitation = invitationService.acceptInvitation(
                id, 
                userAccount, 
                request.getAllowsScheduleManagement()
        );
        return ResponseEntity.ok(invitation);
    }

    /**
     * Rechaza una invitación.
     * 
     * @param id ID de la invitación
     * @param authentication Usuario autenticado
     * @return Invitación actualizada
     */
    @PostMapping("/{id}/reject")
    public ResponseEntity<ProfessionalInvitationDTO> rejectInvitation(
            @PathVariable Long id,
            Authentication authentication
    ) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        ProfessionalInvitationDTO invitation = invitationService.rejectInvitation(id, userAccount);
        return ResponseEntity.ok(invitation);
    }
}

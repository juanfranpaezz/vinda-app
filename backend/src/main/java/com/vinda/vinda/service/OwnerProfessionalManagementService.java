package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.team.TeamMemberDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;

/**
 * Servicio para operaciones de gestión de profesionales por parte del owner que
 * no forman parte del flujo de invitación estándar.
 *
 * Actualmente cubre:
 * - Auto-inscripción del dueño como profesional de su propia empresa (Q4=B, un clic).
 *
 * Separado de ProfessionalInvitationService intencionalmente: el self-enroll
 * es un flujo DISTINTO que no pasa por invitación/aceptación. Mezclarlos
 * en el mismo servicio violaría SRP y haría el método de aceptación más complejo
 * de mantener sin necesidad.
 */
public interface OwnerProfessionalManagementService {

    /**
     * Permite al dueño auto-inscribirse como profesional de su propia empresa
     * sin pasar por el flujo de invitación.
     *
     * Precondiciones (verificadas en la implementación):
     * - userAccount es el OWNER de company (garantizado por @PreAuthorize en el controller).
     * - El owner NO tiene ya un UserRoleAssignment activo con role=PROFESSIONAL en esa empresa.
     *
     * Acciones realizadas en una sola transacción:
     * 1. Crea o reactiva ProfessionalProfile.
     * 2. Crea UserRoleAssignment(role=PROFESSIONAL) para esa empresa.
     * 3. Crea o reactiva ProfessionalCompanyAssignment(role=PROFESSIONAL).
     *
     * @param owner   UserAccount del dueño autenticado.
     * @param company Empresa en la que el dueño quiere ser profesional.
     * @return TeamMemberDTO con los datos del nuevo profesional.
     * @throws com.vinda.vinda.exception.BadRequestException si el dueño ya tiene rol PROFESSIONAL activo en la empresa.
     */
    TeamMemberDTO selfEnrollAsProfessional(UserAccount owner, Company company);
}

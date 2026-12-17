package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.team.TeamMemberDTO;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio para la pantalla "Mi equipo" del panel owner/supervisor.
 *
 * Expone el equipo completo de una empresa: owner + supervisores + profesionales,
 * deduplicados por userAccountId (una persona con múltiples roles aparece una sola vez).
 *
 * Separación de responsabilidades:
 * - Validación de acceso: AccessControlService + UserAccountService
 * - Queries de datos: UserRoleAssignmentRepository + ProfessionalCompanyAssignmentRepository
 * - Counts de turnos: AppointmentRepository
 */
public interface TeamService {

    /**
     * Retorna la lista completa del equipo de una empresa.
     *
     * Incluye: owner, supervisores, profesionales activos.
     * Excluye: usuarios con roles desactivados (isActive = false en UserRoleAssignment).
     *
     * Orden: OWNER primero, SUPERVISOR después, PROFESSIONAL al final.
     * Dentro de cada grupo: orden alfabético por fullName.
     *
     * Multi-tenant (R-04): la empresa debe pertenecer al usuario autenticado
     * (como OWNER o SUPERVISOR). Validado internamente antes de ejecutar queries.
     *
     * @param companyId ID de la empresa
     * @param currentUser UserAccount del usuario autenticado (extraído del JWT)
     * @return lista de miembros del equipo, nunca null (puede ser vacía si solo hay owner)
     * @throws com.vinda.vinda.exception.UnauthorizedException si currentUser no tiene acceso a la empresa
     * @throws com.vinda.vinda.exception.EntityNotFoundException si la empresa no existe
     */
    List<TeamMemberDTO> getTeam(Long companyId, UserAccount currentUser);

    /**
     * Quita un rol específico (PROFESSIONAL o SUPERVISOR) de un miembro del equipo.
     *
     * Reglas de negocio:
     * - El rol OWNER nunca puede quitarse por esta vía (requiere transferencia de ownership).
     * - Si role == PROFESSIONAL: también desactiva la ProfessionalCompanyAssignment activa,
     *   SOLO si el PCA no corresponde a un rol SUPERVISOR que el usuario conserva.
     * - Si role == SUPERVISOR: solo desactiva el URA. Si existe PCA con role=SUPERVISOR
     *   y el miembro conserva rol PROFESSIONAL activo, actualiza PCA.role = PROFESSIONAL.
     * - Multi-tenant (R-04): valida que el caller sea OWNER de la empresa.
     * - El owner no puede quitarse su propio rol OWNER por esta vía.
     *
     * @param companyId      ID de la empresa (multi-tenant boundary)
     * @param userAccountId  ID del UserAccount cuyo rol se quita
     * @param roleToRemove   Rol a quitar ("PROFESSIONAL" o "SUPERVISOR")
     * @param currentOwner   UserAccount del OWNER autenticado (extraído del JWT)
     * @return TeamMemberDTO actualizado del miembro (con roles[] reflejando el estado post-cambio)
     * @throws com.vinda.vinda.exception.BadRequestException si roleToRemove es OWNER o valor inválido
     * @throws com.vinda.vinda.exception.EntityNotFoundException si el miembro no tiene ese rol activo
     * @throws com.vinda.vinda.exception.UnauthorizedException si currentOwner no es OWNER de la empresa
     */
    TeamMemberDTO removeRoleFromMember(Long companyId, Long userAccountId, String roleToRemove, UserAccount currentOwner);
}

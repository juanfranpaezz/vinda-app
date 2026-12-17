package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.team.TeamMemberDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.TeamService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Controlador para la pantalla "Mi equipo" del panel owner/supervisor.
 *
 * Expone un único endpoint GET /api/owner/team que retorna la lista consolidada
 * de miembros del equipo: owner + supervisores + profesionales activos.
 *
 * Auth: IS_OWNER_OR_SUPERVISOR_FOR_COMPANY — el supervisor también puede ver
 * el equipo (CEO directive: supervisor puede invitar profesionales, Q-SUP-B=A).
 *
 * Multi-tenant: companyId se valida internamente en TeamServiceImpl contra el
 * UserAccount del JWT (AccessControlService.validateAnyRoleInCompany).
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/team")
@RequiredArgsConstructor
@Tag(name = "Owner - Mi Equipo", description = "Endpoint unificado para la pantalla 'Mi equipo' del panel owner/supervisor")
@SecurityRequirement(name = "Bearer Authentication")
// Seguridad a nivel clase: IS_OWNER_OR_SUPERVISOR_FOR_COMPANY para GET.
// El endpoint DELETE sobreescribe con IS_OWNER_FOR_COMPANY a nivel de método
// (solo OWNER puede modificar roles — Q2=B canWrite directive).
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR_FOR_COMPANY)
public class TeamController {

    private final TeamService teamService;
    private final UserAccountService userAccountService;
    private final SecurityUtils securityUtils;

    /**
     * Retorna el equipo completo de una empresa.
     *
     * Incluye: owner, supervisores, profesionales activos, con roles diferenciados.
     * Una persona con múltiples roles aparece UNA sola vez con todos sus roles en roles[].
     *
     * Ordenamiento: OWNER → SUPERVISOR → PROFESSIONAL. Alfabético dentro de cada grupo.
     *
     * @param companyId ID de la empresa (requerido, multi-tenant boundary)
     * @return lista de miembros del equipo — vacía si la empresa no tiene equipo configurado
     */
    @GetMapping
    @Operation(
            summary = "Obtener equipo de la empresa",
            description = """
                    Retorna la lista consolidada del equipo: owner, supervisores y profesionales activos.
                    Una persona con múltiples roles aparece una sola vez con todos sus roles.
                    Requiere rol OWNER o SUPERVISOR en la empresa.
                    """)
    public ResponseEntity<List<TeamMemberDTO>> getTeam(@RequestParam Long companyId) {
        Long currentUserId = securityUtils.getCurrentUserId();
        log.debug("TeamController.getTeam: companyId={}, userId={}", companyId, currentUserId);

        // Obtener UserAccount del JWT para pasarlo al service (isCurrentUser logic).
        UserAccount currentUser = userAccountService.findById(currentUserId);

        List<TeamMemberDTO> team = teamService.getTeam(companyId, currentUser);

        return ResponseEntity.ok(team);
    }

    /**
     * Quita un rol específico (PROFESSIONAL o SUPERVISOR) de un miembro del equipo.
     *
     * Solo el OWNER de la empresa puede ejecutar esta acción (canWrite directive Q2=B).
     * El rol OWNER nunca puede quitarse por esta vía.
     *
     * Flujo de turnos colgados: el frontend muestra el modal de confirmación antes de
     * llamar a este endpoint. Cuando llega la request, se asume que el usuario confirmó
     * la acción (reasignar o cancelar turnos). Este endpoint solo desactiva el rol y PCA.
     *
     * @param userAccountId ID del UserAccount cuyo rol se quita (path param)
     * @param role          Rol a quitar: "PROFESSIONAL" o "SUPERVISOR" (path param, case-insensitive)
     * @param companyId     ID de la empresa (query param, multi-tenant boundary)
     * @return TeamMemberDTO actualizado del miembro post-cambio
     */
    @DeleteMapping("/{userAccountId}/roles/{role}")
    // IS_OWNER_FOR_COMPANY sobreescribe el @PreAuthorize de clase para este método.
    // Solo OWNER (no SUPERVISOR) puede quitar roles — consistente con canWrite en frontend.
    @PreAuthorize(SecurityRoles.IS_OWNER_FOR_COMPANY)
    @Operation(
            summary = "Quitar rol específico de un miembro",
            description = """
                    Quita el rol PROFESSIONAL o SUPERVISOR de un miembro sin eliminarlo del equipo.
                    Si la persona tiene 2 roles, conserva el otro. Solo el OWNER puede ejecutar esta acción.
                    El rol OWNER no puede quitarse por este endpoint.
                    Requiere JWT con rol OWNER en la empresa.
                    """)
    public ResponseEntity<TeamMemberDTO> removeRoleFromMember(
            @PathVariable Long userAccountId,
            @PathVariable String role,
            @RequestParam Long companyId) {

        Long currentOwnerId = securityUtils.getCurrentUserId();
        log.info("TeamController.removeRoleFromMember: companyId={}, targetUser={}, role={}, caller={}",
                companyId, userAccountId, role, currentOwnerId);

        // Obtener UserAccount del caller para validación de acceso en el service.
        UserAccount currentOwner = userAccountService.findById(currentOwnerId);

        TeamMemberDTO updatedMember = teamService.removeRoleFromMember(companyId, userAccountId, role, currentOwner);

        return ResponseEntity.ok(updatedMember);
    }
}

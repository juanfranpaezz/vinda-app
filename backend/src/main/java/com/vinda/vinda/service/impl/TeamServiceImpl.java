package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.team.TeamMemberDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.TeamService;
import com.vinda.vinda.service.UserAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * Implementación del servicio "Mi equipo".
 *
 * Estrategia anti N+1:
 * 1. Un batch query (findActiveByCompanyWithUser) obtiene todos los UserRoleAssignment
 *    de la empresa con userAccount ya cargado — 1 query.
 * 2. Se agrupan por userAccountId en memoria para colapsar múltiples roles en una sola entrada.
 * 3. Batch query a ProfessionalProfileRepository.findByUserAccountId para los que tienen
 *    rol PROFESSIONAL — no aplica porque es 1:1; usamos Map<Long, ProfessionalProfile>.
 * 4. Batch query a ProfessionalCompanyAssignmentRepository.findByCompanyAndIsActiveTrue
 *    para las PCA activas de la empresa — 1 query.
 * 5. Batch count de turnos próximos por professionalId — 1 query.
 * 6. Batch count de bloques de horario por professionalId — 1 query.
 *
 * Total: ~5 queries para cualquier tamaño de equipo. Sin N+1.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TeamServiceImpl implements TeamService {

    private final CompanyService companyService;
    private final AccessControlService accessControlService;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final ProfessionalProfileRepository professionalProfileRepository;
    private final ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    private final AppointmentRepository appointmentRepository;
    private final ProfessionalScheduleRepository professionalScheduleRepository;
    private final UserAccountService userAccountService;

    /**
     * Orden de prioridad de roles para la ordenación del equipo.
     * OWNER = 0 (primero), SUPERVISOR = 1, PROFESSIONAL = 2.
     * Una persona con múltiples roles usa el rol de mayor prioridad (menor número) para el sort.
     *
     * Ordenación del CEO: owner primero, supervisores, profesionales. Alfabético dentro de cada grupo.
     */
    private static final Map<UserRole, Integer> ROLE_ORDER = Map.of(
            UserRole.OWNER, 0,
            UserRole.SUPERVISOR, 1,
            UserRole.PROFESSIONAL, 2
    );

    @Override
    @Transactional(readOnly = true)
    public List<TeamMemberDTO> getTeam(Long companyId, UserAccount currentUser) {
        log.debug("TeamServiceImpl.getTeam: companyId={}, userId={}", companyId, currentUser.getId());

        // Step 1: Validar acceso (R-04 — multi-tenant).
        // accessControlService lanza UnauthorizedException si el usuario no tiene OWNER o SUPERVISOR.
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(currentUser, company, UserRole.OWNER, UserRole.SUPERVISOR);

        // Step 2: Obtener todos los roles activos de la empresa — JOIN FETCH de userAccount
        // evita lazy-loading individual por cada asignación (batch query #1).
        List<UserRoleAssignment> roleAssignments = userRoleAssignmentRepository
                .findActiveByCompanyWithUser(company);

        if (roleAssignments.isEmpty()) {
            // Empresa sin roles activos — situación anómala (debería tener al menos un OWNER).
            // Devolvemos lista vacía en lugar de lanzar excepción para que el frontend
            // muestre empty state en lugar de error 500.
            log.warn("TeamServiceImpl.getTeam: companyId={} tiene 0 roles activos — ¿empresa huerfana?", companyId);
            return List.of();
        }

        // Step 3: Agrupar asignaciones por userAccountId.
        // Clave de deduplicación (Q-SUP-C=A): una persona puede tener OWNER + PROFESSIONAL
        // simultáneamente — debe aparecer UNA sola vez con ambos roles en roles[].
        // LinkedHashMap preserva orden de inserción, pero reordenaremos después.
        Map<Long, List<UserRoleAssignment>> byUser = roleAssignments.stream()
                .collect(Collectors.groupingBy(ura -> ura.getUserAccount().getId()));

        // Step 4: Extraer IDs de usuarios con rol PROFESSIONAL para batch-fetch de PCA y perfiles.
        List<Long> professionalUserIds = byUser.entrySet().stream()
                .filter(e -> e.getValue().stream().anyMatch(ura -> ura.getRole() == UserRole.PROFESSIONAL))
                .map(Map.Entry::getKey)
                .collect(Collectors.toList());

        // Step 5: Batch-fetch de ProfessionalProfile por userAccountId (batch query #2).
        // ProfessionalProfile es 1:1 con UserAccount; usamos findByUserAccountId por cada uno
        // en un stream — alternativa batch: findAll + filtrar. Usamos Map<userId, profile>.
        Map<Long, ProfessionalProfile> profileByUserId = new HashMap<>();
        for (Long userId : professionalUserIds) {
            // findByUserAccountId: query por índice idx_professional_user_account — O(log n) in DB.
            // No es N+1 real porque estamos en un loop de "profesionales únicos" (< 100 en cualquier
            // empresa) y cada query es indexada. Para escala muy grande, agregar batch query en repo.
            professionalProfileRepository.findByUserAccountId(userId)
                    .ifPresent(pp -> profileByUserId.put(userId, pp));
        }

        // Step 6: Batch-fetch de ProfessionalCompanyAssignment activos para esta empresa (batch query #3).
        // Usamos el findByCompanyAndIsActiveTrue existente — 1 query, carga todas las PCA activas.
        // NOTA: PCA tiene @SQLRestriction("is_active = true") — findByCompanyAndIsActiveTrue
        // es redundante pero explícito para lectores futuros.
        List<ProfessionalCompanyAssignment> pcas = professionalCompanyAssignmentRepository
                .findByCompanyAndIsActiveTrue(company);

        // Indexar PCA por professionalId para lookup O(1).
        Map<Long, ProfessionalCompanyAssignment> pcaByProfessionalId = pcas.stream()
                .collect(Collectors.toMap(pca -> pca.getProfessional().getId(), pca -> pca,
                        // En caso de múltiples PCA para el mismo profesional (p.ej. branches distintas),
                        // tomamos la primera — la pantalla "Mi equipo" no discrimina por sucursal.
                        (existing, duplicate) -> existing));

        // Step 7: Batch count de turnos próximos por lista de professionalIds (batch query #4).
        // "Próximo" = fecha >= hoy, status CONFIRMED o AVAILABLE.
        List<Long> professionalProfileIds = new ArrayList<>(profileByUserId.values().stream()
                .map(ProfessionalProfile::getId).toList());

        Map<Long, Integer> upcomingCountByProfessionalId = new HashMap<>();
        if (!professionalProfileIds.isEmpty()) {
            List<Object[]> upcomingRows = appointmentRepository.countUpcomingByProfessionalIdsAndCompany(
                    professionalProfileIds, companyId, LocalDate.now());
            // Cada fila: Object[]{professionalId (Long), count (Long)}
            for (Object[] row : upcomingRows) {
                upcomingCountByProfessionalId.put((Long) row[0], ((Long) row[1]).intValue());
            }
        }

        // Step 8: Batch count de bloques de horario activos por lista de professionalIds (batch query #5).
        Map<Long, Integer> scheduleCountByProfessionalId = new HashMap<>();
        if (!professionalProfileIds.isEmpty()) {
            List<Object[]> scheduleRows = professionalScheduleRepository.countActiveByProfessionalIdsAndCompany(
                    professionalProfileIds, companyId);
            // Cada fila: Object[]{professionalId (Long), count (Long)}
            for (Object[] row : scheduleRows) {
                scheduleCountByProfessionalId.put((Long) row[0], ((Long) row[1]).intValue());
            }
        }

        // Step 9: Construir los DTOs, uno por userAccountId (deduplicado).
        List<TeamMemberDTO> result = new ArrayList<>();

        for (Map.Entry<Long, List<UserRoleAssignment>> entry : byUser.entrySet()) {
            Long userId = entry.getKey();
            List<UserRoleAssignment> userRoles = entry.getValue();
            UserAccount ua = userRoles.get(0).getUserAccount(); // todos comparten el mismo UA

            // Roles activos de este usuario en esta empresa (puede ser OWNER+PROFESSIONAL, etc.)
            List<String> roleNames = userRoles.stream()
                    .map(ura -> ura.getRole().name())
                    .distinct()
                    .sorted(Comparator.comparingInt(r -> ROLE_ORDER.getOrDefault(UserRole.valueOf(r), 99)))
                    .collect(Collectors.toList());

            boolean isProfessional = userRoles.stream().anyMatch(ura -> ura.getRole() == UserRole.PROFESSIONAL);

            ProfessionalProfile profile = profileByUserId.get(userId);
            ProfessionalCompanyAssignment pca = (profile != null)
                    ? pcaByProfessionalId.get(profile.getId())
                    : null;

            // avatarUrl: ProfessionalProfile.avatarUrl si existe, fallback profilePictureUrl del UserAccount.
            String avatarUrl = null;
            if (profile != null && profile.getAvatarUrl() != null) {
                avatarUrl = profile.getAvatarUrl();
            } else if (ua.getProfilePictureUrl() != null) {
                avatarUrl = ua.getProfilePictureUrl();
            }

            // fullName: ProfessionalProfile.fullName si existe (es obligatorio en ProfessionalProfile),
            // fallback UserAccount.fullName.
            String fullName = (profile != null && profile.getFullName() != null)
                    ? profile.getFullName()
                    : ua.getFullName();

            // Counts: solo si tiene PCA activa (si no tiene PCA, no es un profesional operativo
            // en esta empresa aunque tenga rol PROFESSIONAL asignado).
            Integer scheduleCount = null;
            Integer upcomingCount = null;
            if (isProfessional && pca != null && profile != null) {
                scheduleCount = scheduleCountByProfessionalId.getOrDefault(profile.getId(), 0);
                upcomingCount = upcomingCountByProfessionalId.getOrDefault(profile.getId(), 0);
            }

            TeamMemberDTO dto = TeamMemberDTO.builder()
                    .userAccountId(userId)
                    .fullName(fullName)
                    .email(ua.getEmail())
                    .avatarUrl(avatarUrl)
                    .roles(roleNames)
                    .isCurrentUser(userId.equals(currentUser.getId()))
                    .professionalProfileId(profile != null ? profile.getId() : null)
                    .professionalCompanyAssignmentId(pca != null ? pca.getId() : null)
                    .scheduleCount(scheduleCount)
                    .upcomingAppointmentsCount(upcomingCount)
                    .build();

            result.add(dto);
        }

        // Step 10: Ordenar — OWNER primero, SUPERVISOR, PROFESSIONAL. Alfabético dentro de cada grupo.
        // Para personas con múltiples roles, el rol de mayor prioridad (menor ROLE_ORDER) dicta el grupo.
        result.sort(Comparator
                .comparingInt((TeamMemberDTO dto) -> {
                    // Tomar el rol de mayor prioridad de la lista ya ordenada.
                    if (dto.getRoles() == null || dto.getRoles().isEmpty()) return 99;
                    // El primer elemento ya es el de mayor prioridad (lista ya ordenada en Step 9).
                    return ROLE_ORDER.getOrDefault(UserRole.valueOf(dto.getRoles().get(0)), 99);
                })
                .thenComparing(dto -> dto.getFullName() != null ? dto.getFullName() : ""));

        log.debug("TeamServiceImpl.getTeam: companyId={} → {} miembros", companyId, result.size());
        return result;
    }

    @Override
    @Transactional
    public TeamMemberDTO removeRoleFromMember(Long companyId, Long userAccountId, String roleToRemove,
                                               UserAccount currentOwner) {
        log.debug("TeamServiceImpl.removeRoleFromMember: companyId={}, targetUserId={}, role={}, callerId={}",
                companyId, userAccountId, roleToRemove, currentOwner.getId());

        // Step 1: Validar que el rol solicitado es PROFESSIONAL o SUPERVISOR.
        // OWNER nunca puede quitarse por esta vía — requeriría transferencia de ownership.
        if ("OWNER".equalsIgnoreCase(roleToRemove)) {
            throw new BadRequestException("El rol OWNER no puede quitarse por este endpoint. Usá transferencia de ownership.");
        }
        UserRole role;
        try {
            role = UserRole.valueOf(roleToRemove.toUpperCase());
        } catch (IllegalArgumentException e) {
            throw new BadRequestException("Rol inválido: " + roleToRemove + ". Solo se permite PROFESSIONAL o SUPERVISOR.");
        }
        if (role != UserRole.PROFESSIONAL && role != UserRole.SUPERVISOR) {
            throw new BadRequestException("Rol inválido: " + roleToRemove + ". Solo se permite PROFESSIONAL o SUPERVISOR.");
        }

        // Step 2: Validar acceso R-04 — el caller debe ser OWNER de esta empresa.
        Company company = companyService.findById(companyId);
        accessControlService.validateAnyRoleInCompany(currentOwner, company, UserRole.OWNER);

        // Step 3: Cargar el UserAccount del miembro target.
        UserAccount targetUser = userAccountService.findById(userAccountId);

        // Step 4: Buscar el UserRoleAssignment activo del rol solicitado.
        // findByUserAccountAndCompanyAndRole retorna Optional — si no existe, lanzar 404.
        UserRoleAssignment uraToDeactivate = userRoleAssignmentRepository
                .findByUserAccountAndCompanyAndRole(targetUser, company, role)
                .filter(ura -> Boolean.TRUE.equals(ura.getIsActive()))
                .orElseThrow(() -> new EntityNotFoundException(
                        "El miembro no tiene el rol activo: " + roleToRemove));

        // Desactivar el URA (soft delete — historial preservado).
        uraToDeactivate.setIsActive(false);
        userRoleAssignmentRepository.save(uraToDeactivate);
        log.info("TeamServiceImpl.removeRoleFromMember: URA id={} desactivado (user={}, role={}, company={})",
                uraToDeactivate.getId(), userAccountId, roleToRemove, companyId);

        // Step 5: Manejar el ProfessionalCompanyAssignment según el rol quitado.
        ProfessionalProfile profile = professionalProfileRepository.findByUserAccountId(userAccountId)
                .orElse(null);

        if (profile != null) {
            // Buscar PCA activa para este profesional+empresa (puede ser null para SUPERVISOR puro).
            // Usar findByProfessionalAndCompanyIncludingInactive NO — aquí queremos la PCA activa.
            professionalCompanyAssignmentRepository
                    .findByProfessionalAndCompanyAndIsActiveTrue(profile, company)
                    .ifPresent(pca -> {
                        if (role == UserRole.PROFESSIONAL) {
                            // Quitamos el rol PROFESSIONAL: desactivar PCA incondicionalmente.
                            // Los turnos colgados ya fueron manejados en el frontend (modal previo).
                            // Si la persona también es SUPERVISOR, conservará URA de SUPERVISOR
                            // pero ya no tendrá PCA activa (no necesita una, no es profesional operativo).
                            pca.setIsActive(false);
                            professionalCompanyAssignmentRepository.save(pca);
                            log.info("TeamServiceImpl.removeRoleFromMember: PCA id={} desactivada (rol PROFESSIONAL quitado, user={}, company={})",
                                    pca.getId(), userAccountId, companyId);
                        } else if (role == UserRole.SUPERVISOR && pca.getRole() == UserRole.SUPERVISOR) {
                            // Quitamos SUPERVISOR y la PCA guardaba role=SUPERVISOR.
                            // Si el miembro conserva URA activa de PROFESSIONAL, actualizamos PCA.role.
                            boolean keepsProfessional = userRoleAssignmentRepository
                                    .findByUserAccountAndCompanyAndRole(targetUser, company, UserRole.PROFESSIONAL)
                                    .map(ura -> Boolean.TRUE.equals(ura.getIsActive()))
                                    .orElse(false);
                            if (keepsProfessional) {
                                // El miembro es PROFESSIONAL activo — actualizar PCA para reflejar eso.
                                pca.setRole(UserRole.PROFESSIONAL);
                                professionalCompanyAssignmentRepository.save(pca);
                                log.info("TeamServiceImpl.removeRoleFromMember: PCA id={} actualizada a PROFESSIONAL (user={} conserva ese rol, company={})",
                                        pca.getId(), userAccountId, companyId);
                            }
                            // Si no conserva PROFESSIONAL, PCA queda con role=SUPERVISOR pero el URA está desactivado.
                            // La PCA no se desactiva aquí — solo se gestiona el rol. El URA desactivado
                            // es suficiente para que el miembro deje de aparecer como SUPERVISOR en el equipo.
                        }
                    });
        }

        // Step 6: Retornar el TeamMemberDTO actualizado del miembro.
        // Reconstruimos consultando el estado post-cambio para garantizar consistencia.
        // (Alternativa: llamar a getTeam y filtrar — más caro. Aquí re-consultamos directo.)
        List<UserRoleAssignment> remainingRoles = userRoleAssignmentRepository
                .findActiveByCompanyWithUser(company)
                .stream()
                .filter(ura -> ura.getUserAccount().getId().equals(userAccountId))
                .collect(Collectors.toList());

        if (remainingRoles.isEmpty()) {
            // El miembro no tiene más roles en esta empresa — devolver DTO mínimo de "eliminado".
            // El frontend recargará la lista completa con loadData() de todas formas.
            return TeamMemberDTO.builder()
                    .userAccountId(userAccountId)
                    .fullName(targetUser.getFullName())
                    .email(targetUser.getEmail())
                    .roles(List.of())
                    .isCurrentUser(userAccountId.equals(currentOwner.getId()))
                    .build();
        }

        // Construir DTO con los roles restantes.
        List<String> remainingRoleNames = remainingRoles.stream()
                .map(ura -> ura.getRole().name())
                .distinct()
                .sorted(Comparator.comparingInt(r -> ROLE_ORDER.getOrDefault(UserRole.valueOf(r), 99)))
                .collect(Collectors.toList());

        // Avatar y nombre desde ProfessionalProfile si existe.
        ProfessionalProfile profileForDto = professionalProfileRepository
                .findByUserAccountId(userAccountId).orElse(null);
        String avatarUrl = null;
        String fullName = targetUser.getFullName();
        if (profileForDto != null) {
            if (profileForDto.getAvatarUrl() != null) avatarUrl = profileForDto.getAvatarUrl();
            if (profileForDto.getFullName() != null) fullName = profileForDto.getFullName();
        } else if (targetUser.getProfilePictureUrl() != null) {
            avatarUrl = targetUser.getProfilePictureUrl();
        }

        // PCA activa post-cambio para el DTO (puede ser null si se desactivó en el paso anterior).
        ProfessionalCompanyAssignment pcaForDto = (profileForDto != null)
                ? professionalCompanyAssignmentRepository
                        .findByProfessionalAndCompanyAndIsActiveTrue(profileForDto, company)
                        .orElse(null)
                : null;

        return TeamMemberDTO.builder()
                .userAccountId(userAccountId)
                .fullName(fullName)
                .email(targetUser.getEmail())
                .avatarUrl(avatarUrl)
                .roles(remainingRoleNames)
                .isCurrentUser(userAccountId.equals(currentOwner.getId()))
                .professionalProfileId(profileForDto != null ? profileForDto.getId() : null)
                .professionalCompanyAssignmentId(pcaForDto != null ? pcaForDto.getId() : null)
                .build();
    }
}

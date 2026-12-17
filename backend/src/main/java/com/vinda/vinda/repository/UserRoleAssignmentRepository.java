package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.model.enums.UserRole;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para UserRoleAssignment.
 * Permite consultar asignaciones de roles de usuarios en empresas.
 * 
 * Aplica Repository Pattern para encapsular acceso a datos.
 */
@Repository
public interface UserRoleAssignmentRepository extends JpaRepository<UserRoleAssignment, Long> {

    /**
     * Obtiene todas las asignaciones de roles de un usuario.
     * Carga relaciones para evitar N+1 queries.
     * 
     * @param userAccount Usuario
     * @return Lista de asignaciones de roles
     */
    @EntityGraph(attributePaths = {"userAccount", "company"})
    List<UserRoleAssignment> findByUserAccount(UserAccount userAccount);

    /**
     * Obtiene todas las asignaciones de roles de un usuario en una empresa específica.
     * Carga relaciones para evitar N+1 queries.
     * 
     * @param userAccount Usuario
     * @param company Empresa
     * @return Lista de asignaciones de roles
     */
    @EntityGraph(attributePaths = {"userAccount", "company"})
    List<UserRoleAssignment> findByUserAccountAndCompany(UserAccount userAccount, com.vinda.vinda.model.entity.Company company);

    /**
     * Obtiene todas las asignaciones de un rol específico para un usuario.
     * Carga relaciones para evitar N+1 queries.
     * 
     * @param userAccount Usuario
     * @param role Rol
     * @return Lista de asignaciones de roles
     */
    @EntityGraph(attributePaths = {"userAccount", "company"})
    List<UserRoleAssignment> findByUserAccountAndRole(UserAccount userAccount, UserRole role);

    /**
     * Obtiene una asignación específica de rol para un usuario en una empresa.
     * Carga relaciones para evitar N+1 queries.
     * 
     * @param userAccount Usuario
     * @param company Empresa
     * @param role Rol
     * @return Asignación de rol si existe
     */
    @EntityGraph(attributePaths = {"userAccount", "company"})
    Optional<UserRoleAssignment> findByUserAccountAndCompanyAndRole(
            UserAccount userAccount, 
            com.vinda.vinda.model.entity.Company company, 
            UserRole role);

    /**
     * Obtiene todas las asignaciones activas de un usuario.
     * Carga relaciones para evitar N+1 queries.
     * 
     * @param userAccount Usuario
     * @return Lista de asignaciones activas
     */
    @EntityGraph(attributePaths = {"userAccount", "company"})
    List<UserRoleAssignment> findByUserAccountAndIsActiveTrue(UserAccount userAccount);

    /**
     * Obtiene todas las asignaciones de roles de una empresa.
     * Carga relaciones para evitar N+1 queries.
     *
     * @param company Empresa
     * @return Lista de asignaciones de roles
     */
    @EntityGraph(attributePaths = {"userAccount", "company"})
    List<UserRoleAssignment> findByCompany(com.vinda.vinda.model.entity.Company company);

    /**
     * Counts active OWNER assignments for a company, excluding a specific user.
     *
     * FIX-MEDIUM-2 (R-phase 2026-04-24): used in AccountDataRightsServiceImpl.requestAccountDeletion()
     * to detect sole-owner situation before accepting a delete request. If count == 0 for every
     * company where the requesting user is OWNER, deletion is blocked with a 409 Conflict until
     * the user transfers ownership — prevents company orphan after hard-delete.
     *
     * R-04: scoped to a single companyId — correct for this use case since we check per-company.
     *
     * @param company   the company to check
     * @param excludeUser the user requesting deletion (their own assignment is excluded)
     * @param role      UserRole.OWNER
     * @return count of other active OWNER assignments for this company
     */
    @Query("SELECT COUNT(ura) FROM UserRoleAssignment ura " +
           "WHERE ura.company = :company AND ura.userAccount <> :excludeUser " +
           "AND ura.role = :role AND ura.isActive = true")
    long countActiveOtherOwners(@Param("company") com.vinda.vinda.model.entity.Company company,
                                @Param("excludeUser") UserAccount excludeUser,
                                @Param("role") UserRole role);

    /**
     * Lightweight query for SuspensionGateFilter: resolves the subscriptionStatus
     * of every active company the given user belongs to (via any role assignment).
     *
     * Used to enforce server-side suspension without loading the full UserAccount
     * or Company entities — a single JPQL projection avoids N+1 on every request.
     *
     * Note: returns a List because a user may have assignments in multiple companies
     * (e.g., professional working at two businesses). The filter takes the first result
     * for OWNER/PROFESSIONAL routes since the request context implies a single company.
     *
     * R-04: this is an internal system query scoped to a single userId — no companyId
     * filter applied here (the userId itself is the tenant discriminator for this lookup).
     *
     * @param userId the user's ID extracted from the validated JWT (JwtUserDetails.userId)
     * @return list of SubscriptionStatus values for all active assignments of that user
     */
    @Query("SELECT ura.company.subscriptionStatus FROM UserRoleAssignment ura " +
           "WHERE ura.userAccount.id = :userId AND ura.isActive = true " +
           "ORDER BY ura.id ASC")
    List<SubscriptionStatus> findSubscriptionStatusesByUserId(@Param("userId") Long userId);

    /**
     * Batch-fetch: obtiene todos los UserRoleAssignment activos de una empresa, cargando
     * la relación userAccount en el mismo JOIN para evitar N+1 queries en TeamServiceImpl.
     *
     * R-04 compliant: filtra estrictamente por company (companyId = :companyId).
     * Solo incluye asignaciones con isActive = true (excluye roles revocados).
     *
     * Usado por: TeamServiceImpl.getTeam() para construir la vista "Mi equipo".
     *
     * @param company Empresa cuyo equipo se quiere obtener
     * @return todos los roles activos de la empresa, con userAccount cargado
     */
    @Query("SELECT ura FROM UserRoleAssignment ura " +
           "JOIN FETCH ura.userAccount " +
           "WHERE ura.company = :company AND ura.isActive = true")
    List<UserRoleAssignment> findActiveByCompanyWithUser(
            @Param("company") com.vinda.vinda.model.entity.Company company);

    /**
     * Candidatos a coordinador de la empresa: OWNER + SUPERVISOR activos.
     *
     * Q-Coordinator-Verify 2026-05-29: el dropdown del selector de coordinador en
     * CompanySettings → ManualConfirmTab muestra esta lista. PROFESSIONAL se excluye
     * deliberadamente — un coordinador maneja confirmaciones de turnos de otros
     * profesionales y no debería ser el mismo profesional que atiende.
     *
     * R-04 multi-tenant: filtro estricto por company.
     * EntityGraph carga userAccount para evitar N+1 al armar el DTO con nombre + email + phone.
     *
     * @param company Empresa cuyo equipo se quiere filtrar
     * @return UserRoleAssignment activos de la empresa con role OWNER o SUPERVISOR
     */
    @Query("SELECT ura FROM UserRoleAssignment ura " +
           "JOIN FETCH ura.userAccount " +
           "WHERE ura.company = :company " +
           "AND ura.isActive = true " +
           "AND ura.role IN (com.vinda.vinda.model.enums.UserRole.OWNER, " +
           "                 com.vinda.vinda.model.enums.UserRole.SUPERVISOR) " +
           "ORDER BY ura.role ASC, ura.userAccount.fullName ASC")
    List<UserRoleAssignment> findCoordinatorCandidatesByCompany(
            @Param("company") com.vinda.vinda.model.entity.Company company);
}


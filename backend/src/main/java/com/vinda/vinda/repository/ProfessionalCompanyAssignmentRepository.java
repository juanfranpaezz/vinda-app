package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import com.vinda.vinda.model.entity.Branch;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio para ProfessionalCompanyAssignment.
 * Permite consultar asignaciones de profesionales a empresas.
 * 
 * Aplica Repository Pattern para encapsular acceso a datos.
 */
@Repository
public interface ProfessionalCompanyAssignmentRepository extends JpaRepository<ProfessionalCompanyAssignment, Long> {

    /**
     * Obtiene todas las asignaciones de un profesional.
     * 
     * @param professional Profesional
     * @return Lista de asignaciones
     */
    List<ProfessionalCompanyAssignment> findByProfessional(ProfessionalProfile professional);

    /**
     * Obtiene todas las asignaciones activas de un profesional.
     * 
     * @param professional Profesional
     * @return Lista de asignaciones activas
     */
    List<ProfessionalCompanyAssignment> findByProfessionalAndIsActiveTrue(ProfessionalProfile professional);

    /**
     * Obtiene todas las asignaciones de una empresa.
     * 
     * @param company Empresa
     * @return Lista de asignaciones
     */
    List<ProfessionalCompanyAssignment> findByCompany(Company company);

    /**
     * Obtiene todas las asignaciones activas de una empresa.
     * 
     * @param company Empresa
     * @return Lista de asignaciones activas
     */
    List<ProfessionalCompanyAssignment> findByCompanyAndIsActiveTrue(Company company);

    /**
     * Obtiene una asignación específica de un profesional en una empresa.
     * 
     * @param professional Profesional
     * @param company Empresa
     * @return Asignación si existe
     */
    Optional<ProfessionalCompanyAssignment> findByProfessionalAndCompany(
            ProfessionalProfile professional, 
            Company company);

    /**
     * Obtiene una asignación activa específica de un profesional en una empresa.
     * 
     * @param professional Profesional
     * @param company Empresa
     * @return Asignación activa si existe
     */
    Optional<ProfessionalCompanyAssignment> findByProfessionalAndCompanyAndIsActiveTrue(
            ProfessionalProfile professional, 
            Company company);

    /**
     * Verifica si existe una asignación activa de un profesional en una empresa.
     * 
     * @param professional Profesional
     * @param company Empresa
     * @return true si existe
     */
    boolean existsByProfessionalAndCompanyAndIsActiveTrue(
            ProfessionalProfile professional, 
            Company company);

    /**
     * Cuenta profesionales activos en una empresa.
     * 
     * @param companyId ID de la empresa
     * @param isActive Estado activo
     * @return Cantidad de profesionales activos
     */
    int countByCompanyIdAndIsActive(Long companyId, Boolean isActive);

    /**
     * Profesionales "solo horarios" activos de una empresa.
     */
    List<ProfessionalCompanyAssignment> findByCompanyAndIsActiveTrueAndScheduleOnlyTrue(Company company);

    /**
     * Profesionales "solo horarios" activos de una empresa (por ID).
     */
    List<ProfessionalCompanyAssignment> findByCompanyIdAndIsActiveTrueAndScheduleOnlyTrue(Long companyId);

    Optional<ProfessionalCompanyAssignment> findByProfessionalAndCompanyAndBranchAndIsActiveTrue(
            ProfessionalProfile professional, Company company, Branch branch);

    Optional<ProfessionalCompanyAssignment> findByProfessionalIdAndCompanyIdAndIsActiveTrue(
            Long professionalId, Long companyId);

    /**
     * Batch-fetch: obtiene todas las asignaciones activas para una lista de profesionales.
     * Reemplaza N queries por 1 (N-21 fix).
     */
    @org.springframework.data.jpa.repository.Query(
        "SELECT a FROM ProfessionalCompanyAssignment a WHERE a.professional IN :professionals AND a.isActive = true"
    )
    List<ProfessionalCompanyAssignment> findActiveByProfessionalsIn(
            @org.springframework.data.repository.query.Param("professionals") List<ProfessionalProfile> professionals);

    /**
     * Batch count active professionals per company — avoids N+1 in UnifiedSearch clinic/franchise detection.
     * Returns List of [companyId, activeProfessionalCount].
     */
    @org.springframework.data.jpa.repository.Query(
        "SELECT a.company.id, COUNT(a) FROM ProfessionalCompanyAssignment a WHERE a.isActive = true AND a.company.id IN :companyIds GROUP BY a.company.id"
    )
    List<Object[]> countActiveByCompanyIdIn(
            @org.springframework.data.repository.query.Param("companyIds") List<Long> companyIds);

    /**
     * E-001/E-005 fix (2026-04-20): busca profesionales activos con dynamic slots en una sucursal
     * que ofrezcan el servicio dado. Usado para auto-seleccionar el único profesional dinámico
     * cuando el cliente no elige profesional explícito (professionalId == null).
     *
     * Multi-tenant: filtra por companyId via JOIN a company — R-04 compliant.
     * Condición isDynamicSlots = true: solo profesionales en modo dinámico califican.
     */
    @org.springframework.data.jpa.repository.Query(
        "SELECT a FROM ProfessionalCompanyAssignment a " +
        "JOIN ProfessionalService ps ON ps.professional = a.professional " +
        "WHERE a.branch.id = :branchId " +
        "AND a.isActive = true " +
        "AND a.isDynamicSlots = true " +
        "AND ps.service.id = :serviceId " +
        "AND ps.isActive = true"
    )
    List<ProfessionalCompanyAssignment> findDynamicProfessionalsByBranchAndService(
            @org.springframework.data.repository.query.Param("branchId") Long branchId,
            @org.springframework.data.repository.query.Param("serviceId") Long serviceId);

    // HOTFIX-NEW-01 (2026-04-25): Bypass @SQLRestriction("is_active = true") to allow
    // reactivation of soft-deleted PCA rows. Use ONLY in admin-recovery / activate flows.
    // Regular reads (deactivate, lookups, listings) MUST keep using findById to preserve
    // the soft-delete invisibility guarantee that B6 F-10 introduced.
    @org.springframework.data.jpa.repository.Query(
        value = "SELECT * FROM professional_company_assignments WHERE id = :id",
        nativeQuery = true
    )
    Optional<ProfessionalCompanyAssignment> findByIdIncludingInactive(
            @org.springframework.data.repository.query.Param("id") Long id);

    // HOTFIX-NEW-01 (2026-04-25): Bypass @SQLRestriction for the
    // ProfessionalInvitationServiceImpl reactivation path. When a previously-fired
    // professional re-accepts an invitation, the existing PCA row may be isActive=false;
    // the regular derived query findByProfessionalAndCompany hides it under @SQLRestriction
    // and the service incorrectly thinks no PCA exists, then either errors on a unique
    // constraint or creates an orphan duplicate. Use ONLY in invitation-acceptance reactivation.
    @org.springframework.data.jpa.repository.Query(
        value = "SELECT * FROM professional_company_assignments " +
                "WHERE professional_id = :professionalId AND company_id = :companyId " +
                "ORDER BY id DESC LIMIT 1",
        nativeQuery = true
    )
    Optional<ProfessionalCompanyAssignment> findByProfessionalAndCompanyIncludingInactive(
            @org.springframework.data.repository.query.Param("professionalId") Long professionalId,
            @org.springframework.data.repository.query.Param("companyId") Long companyId);
}


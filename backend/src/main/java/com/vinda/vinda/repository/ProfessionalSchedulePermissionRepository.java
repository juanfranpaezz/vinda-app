package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalSchedulePermission;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.Optional;

/**
 * Repositorio para gestionar permisos de horarios de profesionales.
 */
@Repository
public interface ProfessionalSchedulePermissionRepository extends JpaRepository<ProfessionalSchedulePermission, Long> {

    /**
     * Busca permisos por assignment.
     */
    Optional<ProfessionalSchedulePermission> findByAssignment(ProfessionalCompanyAssignment assignment);

    /**
     * Busca permisos por assignment ID.
     */
    @Query("SELECT psp FROM ProfessionalSchedulePermission psp WHERE psp.assignment.id = :assignmentId")
    Optional<ProfessionalSchedulePermission> findByAssignmentId(@Param("assignmentId") Long assignmentId);

    /**
     * Verifica si un assignment tiene permisos completos de gestión.
     */
    @Query("SELECT psp.allowsFullManagement FROM ProfessionalSchedulePermission psp WHERE psp.assignment.id = :assignmentId")
    Optional<Boolean> getAllowsFullManagementByAssignmentId(@Param("assignmentId") Long assignmentId);

    /**
     * Busca permisos por profesional y empresa.
     */
    @Query("SELECT psp FROM ProfessionalSchedulePermission psp " +
           "WHERE psp.assignment.professional.id = :professionalId " +
           "AND psp.assignment.company.id = :companyId")
    Optional<ProfessionalSchedulePermission> findByProfessionalAndCompany(
        @Param("professionalId") Long professionalId,
        @Param("companyId") Long companyId
    );
}


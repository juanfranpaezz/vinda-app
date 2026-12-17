package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleSet;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

/**
 * Repository para la entidad ScheduleSet.
 * Gestiona conjuntos de horarios de profesionales.
 * 
 * @author Staff Engineer
 * @since 2026-01-05
 */
@Repository
public interface ScheduleSetRepository extends JpaRepository<ScheduleSet, Long> {

    // ===== BÚSQUEDAS BÁSICAS =====

    /**
     * Encuentra todos los conjuntos de un profesional.
     */
    List<ScheduleSet> findByProfessional(ProfessionalProfile professional);

    /**
     * Encuentra todos los conjuntos de un profesional en una empresa específica.
     */
    List<ScheduleSet> findByProfessionalAndCompany(
            ProfessionalProfile professional,
            Company company
    );

    /**
     * Encuentra conjuntos activos de un profesional en una empresa.
     * OPTIMIZACIÓN: Incluir weekdayEntities para evitar N+1 queries.
     */
    @EntityGraph(attributePaths = {"weekdayEntities"})
    List<ScheduleSet> findByProfessionalAndCompanyAndIsActiveTrue(
            ProfessionalProfile professional,
            Company company
    );

    /**
     * Encuentra un conjunto por su batch ID único.
     * NIVEL 2: ScheduleSet NO tiene batch FK.
     * Este método debe buscar por otro criterio o ser removido.
     * Por ahora lo marco como deprecated hasta confirmar si se necesita.
     */
    @Deprecated(since = "2026-01-09", forRemoval = true)
    @EntityGraph(attributePaths = {"weekdayEntities"})
    default Optional<ScheduleSet> findByBatchId(String batchId) {
        // ScheduleSet no tiene relación con Batch
        // Los ProfessionalSchedule que pertenecen al set tienen la relación
        return Optional.empty();
    }

    // ===== BÚSQUEDAS POR FECHA =====

    /**
     * Encuentra todos los conjuntos activos que sean válidos en una fecha específica.
     * Un conjunto es válido si:
     * - está activo (isActive = true)
     * - validFrom es null o <= date
     * - validUntil es null o >= date
     */
    @Query("SELECT s FROM ScheduleSet s " +
           "WHERE s.professional = :professional " +
           "AND s.company = :company " +
           "AND s.isActive = true " +
           "AND (s.validFrom IS NULL OR s.validFrom <= :date) " +
           "AND (s.validUntil IS NULL OR s.validUntil >= :date)")
    List<ScheduleSet> findActiveScheduleSetsForDate(
            @Param("professional") ProfessionalProfile professional,
            @Param("company") Company company,
            @Param("date") LocalDate date
    );

    // ===== VALIDACIONES =====

    /**
     * Verifica si existe un conjunto activo con el mismo nombre.
     * Útil para evitar duplicados.
     * @param excludeId ID a excluir (para updates)
     */
    @Query("SELECT COUNT(s) > 0 FROM ScheduleSet s " +
           "WHERE s.professional = :professional " +
           "AND s.company = :company " +
           "AND s.name = :name " +
           "AND s.isActive = true " +
           "AND (:excludeId IS NULL OR s.id != :excludeId)")
    boolean existsByNameAndActive(
            @Param("professional") ProfessionalProfile professional,
            @Param("company") Company company,
            @Param("name") String name,
            @Param("excludeId") Long excludeId
    );

    /**
     * Encuentra conjuntos activos de un profesional (sin filtrar por empresa).
     * Usado por BookingModeValidationService para validar modos de reserva.
     */
    List<ScheduleSet> findByProfessionalIdAndIsActive(Long professionalId, Boolean isActive);

    // ===== ESTADÍSTICAS =====

    /**
     * Cuenta cuántos conjuntos activos tiene un profesional en una empresa.
     */
    @Query("SELECT COUNT(s) FROM ScheduleSet s " +
           "WHERE s.professional = :professional " +
           "AND s.company = :company " +
           "AND s.isActive = true")
    long countActiveScheduleSets(
            @Param("professional") ProfessionalProfile professional,
            @Param("company") Company company
    );

    /**
     * Conjuntos activos con clase fija habilitada para una empresa.
     * Usado por el cliente para listar clases disponibles para inscribirse.
     */
    @EntityGraph(attributePaths = {"professional"})
    List<ScheduleSet> findByCompanyIdAndAllowFixedClassTrueAndIsActiveTrue(Long companyId);

    // HOTFIX-NEW-01 (2026-04-25): Bypass @SQLRestriction("is_active = true") to allow
    // reactivation of soft-deleted ScheduleSet rows. Spring Data findById() inherits the
    // entity-level SQL restriction and returns Optional.empty() for inactive rows, which
    // breaks activateScheduleSet() (NotFoundException before isActive can flip to true).
    // Native query + nativeQuery=true is the documented escape hatch (see ScheduleSet.java).
    // Use ONLY in admin-recovery / activate flows — regular reads must keep using findById.
    @Query(value = "SELECT * FROM schedule_sets WHERE id = :id", nativeQuery = true)
    Optional<ScheduleSet> findByIdIncludingInactive(@Param("id") Long id);
}


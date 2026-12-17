package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalAbsence;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.AbsenceStatus;
import com.vinda.vinda.model.enums.AbsenceType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface ProfessionalAbsenceRepository extends JpaRepository<ProfessionalAbsence, Long> {

    /**
     * Carga una ausencia con todas las relaciones necesarias para serializar el DTO,
     * evitando LazyInitializationException tras transacciones anidadas (ej. notificaciones con REQUIRES_NEW).
     */
    @Query("""
            SELECT a FROM ProfessionalAbsence a
            LEFT JOIN FETCH a.professional
            LEFT JOIN FETCH a.company
            LEFT JOIN FETCH a.createdBy
            LEFT JOIN FETCH a.resolvedBy
            LEFT JOIN FETCH a.dayPatterns
            WHERE a.id = :id
            """)
    Optional<ProfessionalAbsence> findByIdWithDetails(@Param("id") Long id);

    // ── Queries para lógica de negocio (generación, booking, disponibilidad) ──

    /**
     * Ausencias APPROVED del profesional que solapan con el rango dado.
     * Usado por AppointmentGenerationServiceImpl para saltar días de ausencia.
     */
    @Query("""
            SELECT a FROM ProfessionalAbsence a
            WHERE a.professional = :professional
              AND a.status = 'APPROVED'
              AND a.startDate <= :endDate
              AND a.endDate >= :startDate
            """)
    List<ProfessionalAbsence> findActiveOverlapping(
            @Param("professional") ProfessionalProfile professional,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    /**
     * Verifica si el profesional tiene alguna ausencia APPROVED en la fecha dada.
     * Solo para FULL_DAY; las parciales se verifican en el service con lógica de hora.
     */
    @Query("""
            SELECT CASE WHEN COUNT(a) > 0 THEN TRUE ELSE FALSE END FROM ProfessionalAbsence a
            WHERE a.professional = :professional
              AND a.status = 'APPROVED'
              AND a.startDate <= :date
              AND a.endDate >= :date
            """)
    boolean hasApprovedAbsenceOn(
            @Param("professional") ProfessionalProfile professional,
            @Param("date") LocalDate date);

    /**
     * Retorna ausencias APPROVED que cubren la fecha dada (incluye FULL_DAY y TIME_RANGE).
     * El service se encarga de verificar hora para TIME_RANGE.
     */
    @Query("""
            SELECT a FROM ProfessionalAbsence a
            LEFT JOIN FETCH a.dayPatterns
            WHERE a.professional = :professional
              AND a.status = 'APPROVED'
              AND a.startDate <= :date
              AND a.endDate >= :date
            """)
    List<ProfessionalAbsence> findApprovedAbsencesOn(
            @Param("professional") ProfessionalProfile professional,
            @Param("date") LocalDate date);

    // ── Queries del profesional ───────────────────────────────────────────────

    /**
     * Lista todas las ausencias del profesional en una empresa, ordenadas por fecha desc.
     */
    List<ProfessionalAbsence> findByProfessionalAndCompanyOrderByStartDateDesc(
            ProfessionalProfile professional, Company company);

    /**
     * Lista todas las ausencias del profesional (todas las empresas), ordenadas por fecha desc.
     */
    List<ProfessionalAbsence> findByProfessionalOrderByStartDateDesc(ProfessionalProfile professional);

    // ── Queries del owner ─────────────────────────────────────────────────────

    /**
     * Ausencias de todos los profesionales de una empresa, con un status específico.
     */
    List<ProfessionalAbsence> findByCompanyAndStatusOrderByCreatedAtDesc(Company company, AbsenceStatus status);

    /**
     * Todas las ausencias de una empresa, sin filtro de status.
     */
    List<ProfessionalAbsence> findByCompanyOrderByStartDateDesc(Company company);

    /**
     * Solicitudes pendientes (REQUESTED) de una empresa.
     */
    @Query("""
            SELECT a FROM ProfessionalAbsence a
            JOIN FETCH a.professional
            WHERE a.company = :company
              AND a.status = 'REQUESTED'
            ORDER BY a.createdAt ASC
            """)
    List<ProfessionalAbsence> findPendingRequestsByCompany(@Param("company") Company company);

    // ── Validación de solapamiento ────────────────────────────────────────────

    /**
     * Busca ausencias APPROVED o REQUESTED del profesional en la empresa
     * que se solapan con el rango [startDate, endDate].
     * Usado para prevenir ausencias duplicadas.
     */
    @Query("""
            SELECT a FROM ProfessionalAbsence a
            WHERE a.professional = :professional
              AND a.company = :company
              AND a.status IN ('REQUESTED', 'APPROVED')
              AND a.startDate <= :endDate
              AND a.endDate >= :startDate
            """)
    List<ProfessionalAbsence> findOverlappingAbsences(
            @Param("professional") ProfessionalProfile professional,
            @Param("company") Company company,
            @Param("startDate") LocalDate startDate,
            @Param("endDate") LocalDate endDate);

    // ── Quick Blocks ──────────────────────────────────────────────────────────

    /**
     * Lista bloqueos rápidos (QUICK_BLOCK) de un profesional en una empresa,
     * ordenados por fecha de inicio descendente.
     */
    List<ProfessionalAbsence> findByProfessionalAndCompanyAndAbsenceTypeOrderByStartDateDesc(
            ProfessionalProfile professional, Company company, AbsenceType absenceType);

    // ── Cron de cancelación automática ────────────────────────────────────────

    /**
     * Ausencias APPROVED ya notificadas cuya fecha de fin aún no pasó.
     * El filtro de timeout (plazo vencido) se aplica en Java con el plazo configurable
     * de cada empresa, ya que cada empresa puede tener un absenceResponseHours distinto.
     */
    @Query("""
            SELECT a FROM ProfessionalAbsence a
            LEFT JOIN FETCH a.dayPatterns
            WHERE a.status = 'APPROVED'
              AND a.notifiedAt IS NOT NULL
              AND a.endDate >= :today
            """)
    List<ProfessionalAbsence> findNotifiedApprovedAbsences(@Param("today") LocalDate today);

}

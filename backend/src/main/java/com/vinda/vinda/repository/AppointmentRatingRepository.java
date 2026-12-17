package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.AppointmentRating;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

@Repository
public interface AppointmentRatingRepository extends JpaRepository<AppointmentRating, Long> {

    boolean existsByAppointmentId(Long appointmentId);

    /**
     * C03-03 (2026-04-25): cross-company export — all ratings the user gave (Art. 14).
     * The user is the data subject of their own ratings (they wrote them) — Art. 14 grants access.
     * Joins via Appointment.client which links to ClientProfile.
     */
    @Query("SELECT r FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.client.id = :clientId " +
           "ORDER BY r.createdAt DESC")
    List<AppointmentRating> findAllByClientId(@Param("clientId") Long clientId);

    long countByFlaggedTrue();

    Optional<AppointmentRating> findByAppointmentId(Long appointmentId);

    // ── Promedios de profesional ─────────────────────────────────────────────

    @Query("SELECT AVG(r.professionalRating) FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.professional.id = :professionalId AND r.professionalRating IS NOT NULL")
    Double getAverageProfessionalRating(@Param("professionalId") Long professionalId);

    @Query("SELECT COUNT(r) FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.professional.id = :professionalId AND r.professionalRating IS NOT NULL")
    Long countProfessionalRatings(@Param("professionalId") Long professionalId);

    // ── Promedios de sucursal ────────────────────────────────────────────────

    @Query("SELECT AVG(r.branchRating) FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.branch.id = :branchId AND r.branchRating IS NOT NULL")
    Double getAverageBranchRating(@Param("branchId") Long branchId);

    @Query("SELECT COUNT(r) FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.branch.id = :branchId AND r.branchRating IS NOT NULL")
    Long countBranchRatings(@Param("branchId") Long branchId);

    // ── Promedios de servicio ────────────────────────────────────────────────

    @Query("SELECT AVG(r.serviceRating) FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.service.id = :serviceId AND r.serviceRating IS NOT NULL")
    Double getAverageServiceRating(@Param("serviceId") Long serviceId);

    // ── Reseñas recientes (para display público) ─────────────────────────────

    /** Últimas reseñas con comentario de un profesional (anónimas). */
    @Query("SELECT r FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.professional.id = :professionalId AND r.comment IS NOT NULL AND LENGTH(TRIM(r.comment)) > 0 " +
           "ORDER BY r.createdAt DESC")
    List<AppointmentRating> findRecentReviewsByProfessional(@Param("professionalId") Long professionalId);

    /** Últimas reseñas con comentario de una sucursal (anónimas). */
    @Query("SELECT r FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.branch.id = :branchId AND r.comment IS NOT NULL AND LENGTH(TRIM(r.comment)) > 0 " +
           "ORDER BY r.createdAt DESC")
    List<AppointmentRating> findRecentReviewsByBranch(@Param("branchId") Long branchId);

    /**
     * Verifica si el cliente tiene algún rating creado después de `since`.
     * Usado para frecuency suppression: no mostrar el modal si calificó recientemente.
     */
    @Query("SELECT COUNT(r) > 0 FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE (a.client.id = :clientId OR a.bookedByUser.id = :userId) " +
           "AND r.createdAt >= :since")
    boolean existsRecentRatingByClient(@Param("clientId") Long clientId,
                                       @Param("userId") Long userId,
                                       @Param("since") LocalDateTime since);

    /**
     * Busca turnos COMPLETED del cliente en las últimas 24h que no tienen calificación.
     * Usado por el modal de feedback para determinar elegibilidad.
     */
    @Query("SELECT CASE WHEN COUNT(a) > 0 THEN TRUE ELSE FALSE END FROM Appointment a " +
           "WHERE (a.client.id = :clientId OR a.bookedByUser.id = :userId) " +
           "AND a.status = 'COMPLETED' " +
           "AND (a.date > :sinceDate OR (a.date = :sinceDate AND a.startTime >= :sinceTime)) " +
           "AND NOT EXISTS (SELECT r FROM AppointmentRating r WHERE r.appointment = a)")
    boolean hasUnratedCompletedAppointmentSince(@Param("clientId") Long clientId,
                                                @Param("userId") Long userId,
                                                @Param("sinceDate") java.time.LocalDate sinceDate,
                                                @Param("sinceTime") java.time.LocalTime sinceTime);

    /** Ratings de una empresa con contexto enriquecido para la vista del owner. */
    @Query("SELECT r FROM AppointmentRating r " +
           "JOIN FETCH r.appointment a " +
           "LEFT JOIN FETCH a.professional " +
           "LEFT JOIN FETCH a.branch " +
           "LEFT JOIN FETCH a.service " +
           "LEFT JOIN FETCH a.client " +
           "WHERE a.company.id = :companyId " +
           "ORDER BY r.createdAt DESC")
    List<AppointmentRating> findAllByCompany(@Param("companyId") Long companyId);

    /** Owner reviews paginados con filtro opcional por rating. */
    @Query("SELECT r FROM AppointmentRating r " +
           "JOIN FETCH r.appointment a " +
           "LEFT JOIN FETCH a.professional " +
           "LEFT JOIN FETCH a.branch " +
           "LEFT JOIN FETCH a.service " +
           "LEFT JOIN FETCH a.client " +
           "WHERE a.company.id = :companyId " +
           "AND (:minRating IS NULL OR (COALESCE(r.professionalRating, r.branchRating, r.serviceRating) >= :minRating)) " +
           "AND (:maxRating IS NULL OR (COALESCE(r.professionalRating, r.branchRating, r.serviceRating) <= :maxRating)) " +
           "AND (:from IS NULL OR r.createdAt >= :from) " +
           "AND (:to IS NULL OR r.createdAt <= :to) " +
           "ORDER BY r.createdAt DESC")
    Page<AppointmentRating> findByCompanyFiltered(
            @Param("companyId") Long companyId,
            @Param("minRating") Integer minRating,
            @Param("maxRating") Integer maxRating,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            Pageable pageable);

    // ── Public top reviews ──────────────────────────────────────────────────

    /**
     * Top reviews globales para landing page:
     * rating promedio 4-5 stars, con reviewText no nulo/vacío, más recientes.
     */
    @Query("SELECT r FROM AppointmentRating r " +
           "JOIN FETCH r.appointment a " +
           "LEFT JOIN FETCH a.service " +
           "LEFT JOIN FETCH a.company " +
           "LEFT JOIN FETCH a.client " +
           "WHERE r.reviewText IS NOT NULL AND LENGTH(TRIM(r.reviewText)) > 0 " +
           "AND r.flagged = false " +
           "AND (COALESCE(r.professionalRating, 0) >= 4 " +
           "     OR COALESCE(r.branchRating, 0) >= 4 " +
           "     OR COALESCE(r.serviceRating, 0) >= 4) " +
           "ORDER BY r.createdAt DESC")
    List<AppointmentRating> findTopReviewsGlobal(Pageable pageable);

    /**
     * Top reviews para una empresa específica (CompanyPublicProfile).
     */
    @Query("SELECT r FROM AppointmentRating r " +
           "JOIN FETCH r.appointment a " +
           "LEFT JOIN FETCH a.service " +
           "LEFT JOIN FETCH a.company " +
           "LEFT JOIN FETCH a.client " +
           "WHERE a.company.id = :companyId " +
           "AND r.reviewText IS NOT NULL AND LENGTH(TRIM(r.reviewText)) > 0 " +
           "AND r.flagged = false " +
           "AND (COALESCE(r.professionalRating, 0) >= 4 " +
           "     OR COALESCE(r.branchRating, 0) >= 4 " +
           "     OR COALESCE(r.serviceRating, 0) >= 4) " +
           "ORDER BY r.createdAt DESC")
    List<AppointmentRating> findTopReviewsByCompany(@Param("companyId") Long companyId, Pageable pageable);

    // ── Admin cross-tenant ──────────────────────────────────────────────────

    /** Todos los reviews cross-tenant para admin, paginado y filtrable. */
    @Query("SELECT r FROM AppointmentRating r " +
           "JOIN FETCH r.appointment a " +
           "LEFT JOIN FETCH a.professional " +
           "LEFT JOIN FETCH a.branch " +
           "LEFT JOIN FETCH a.service " +
           "LEFT JOIN FETCH a.company " +
           "LEFT JOIN FETCH a.client " +
           "WHERE (:companyId IS NULL OR a.company.id = :companyId) " +
           "AND (:minRating IS NULL OR (COALESCE(r.professionalRating, r.branchRating, r.serviceRating) >= :minRating)) " +
           "AND (:maxRating IS NULL OR (COALESCE(r.professionalRating, r.branchRating, r.serviceRating) <= :maxRating)) " +
           "AND (:from IS NULL OR r.createdAt >= :from) " +
           "AND (:to IS NULL OR r.createdAt <= :to) " +
           "AND (:flagged IS NULL OR r.flagged = :flagged) " +
           "ORDER BY r.createdAt DESC")
    Page<AppointmentRating> findAllAdminFiltered(
            @Param("companyId") Long companyId,
            @Param("minRating") Integer minRating,
            @Param("maxRating") Integer maxRating,
            @Param("from") LocalDateTime from,
            @Param("to") LocalDateTime to,
            @Param("flagged") Boolean flagged,
            Pageable pageable);

    /** Conteo de reviews por empresa (para admin stats). */
    @Query("SELECT a.company.id, COUNT(r), AVG(COALESCE(r.serviceRating, r.professionalRating, r.branchRating)) " +
           "FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "GROUP BY a.company.id")
    List<Object[]> countAndAvgByCompany();

    /** Distribución de ratings para una empresa (para admin stats). */
    @Query("SELECT COALESCE(r.serviceRating, r.professionalRating, r.branchRating), COUNT(r) " +
           "FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.company.id = :companyId " +
           "AND COALESCE(r.serviceRating, r.professionalRating, r.branchRating) IS NOT NULL " +
           "GROUP BY COALESCE(r.serviceRating, r.professionalRating, r.branchRating)")
    List<Object[]> getRatingDistributionByCompany(@Param("companyId") Long companyId);

    /** Cuenta reviews negativos (<=2) por empresa — para alerta al owner. */
    @Query("SELECT COUNT(r) FROM AppointmentRating r " +
           "JOIN r.appointment a " +
           "WHERE a.company.id = :companyId " +
           "AND (r.professionalRating <= 2 OR r.branchRating <= 2 OR r.serviceRating <= 2)")
    long countNegativeByCompany(@Param("companyId") Long companyId);
}

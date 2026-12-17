package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.FixedClassEnrollment;
import com.vinda.vinda.model.enums.EnrollmentStatus;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

@Repository
public interface FixedClassEnrollmentRepository extends JpaRepository<FixedClassEnrollment, Long> {

    List<FixedClassEnrollment> findByScheduleSetIdAndStatus(Long scheduleSetId, EnrollmentStatus status);

    List<FixedClassEnrollment> findByClientIdAndCompanyIdAndStatus(Long clientId, Long companyId, EnrollmentStatus status);

    List<FixedClassEnrollment> findByClientIdAndStatus(Long clientId, EnrollmentStatus status);

    /** Verifica si el cliente ya está inscripto a la misma clase en un periodo que se solapa. */
    @Query("SELECT fce FROM FixedClassEnrollment fce WHERE fce.client.id = :clientId " +
           "AND fce.scheduleSet.id = :scheduleSetId " +
           "AND fce.status IN ('ACTIVE', 'PENDING_PAYMENT') " +
           "AND fce.periodStart <= :periodEnd AND fce.periodEnd >= :periodStart")
    List<FixedClassEnrollment> findOverlapping(
            @Param("clientId") Long clientId,
            @Param("scheduleSetId") Long scheduleSetId,
            @Param("periodStart") LocalDate periodStart,
            @Param("periodEnd") LocalDate periodEnd);

    /** Inscripciones cuyo periodo termina en una fecha específica (para renovación). */
    List<FixedClassEnrollment> findByPeriodEndAndStatusAndAutoRenew(
            LocalDate periodEnd, EnrollmentStatus status, Boolean autoRenew);

    /** Inscripciones activas de un ScheduleSet (para contar cupo ocupado por fijos). */
    @Query("SELECT COUNT(fce) FROM FixedClassEnrollment fce WHERE fce.scheduleSet.id = :scheduleSetId " +
           "AND fce.status = 'ACTIVE' AND fce.periodStart <= :date AND fce.periodEnd >= :date")
    long countActiveEnrollmentsOnDate(
            @Param("scheduleSetId") Long scheduleSetId,
            @Param("date") LocalDate date);

    /** Inscripciones PENDING_PAYMENT que superaron el grace period. */
    @Query("SELECT fce FROM FixedClassEnrollment fce WHERE fce.status = 'PENDING_PAYMENT' " +
           "AND fce.createdAt <= :cutoffDate")
    List<FixedClassEnrollment> findExpiredPendingPayments(@Param("cutoffDate") LocalDate cutoffDate);
}

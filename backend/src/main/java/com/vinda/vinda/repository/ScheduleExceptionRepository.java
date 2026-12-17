package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ScheduleException;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.util.List;

@Repository
public interface ScheduleExceptionRepository extends JpaRepository<ScheduleException, Long> {

    List<ScheduleException> findByProfessional(ProfessionalProfile professional);

    List<ScheduleException> findByProfessionalAndDate(
        ProfessionalProfile professional,
        LocalDate date
    );

    @Query("SELECT se FROM ScheduleException se WHERE se.professional = :professional " +
           "AND se.date >= :fromDate AND se.date <= :toDate ORDER BY se.date, se.startTime")
    List<ScheduleException> findByProfessionalAndDateRange(
        @Param("professional") ProfessionalProfile professional,
        @Param("fromDate") LocalDate fromDate,
        @Param("toDate") LocalDate toDate
    );

    List<ScheduleException> findByProfessionalAndTypeAndDate(
        ProfessionalProfile professional,
        ScheduleExceptionType type,
        LocalDate date
    );

    @Query("SELECT se FROM ScheduleException se WHERE se.professional = :professional " +
           "AND se.date = :date AND se.type = :type " +
           "AND ((se.startTime < :endTime AND se.endTime > :startTime))")
    List<ScheduleException> findOverlappingExceptions(
        @Param("professional") ProfessionalProfile professional,
        @Param("date") LocalDate date,
        @Param("startTime") java.time.LocalTime startTime,
        @Param("endTime") java.time.LocalTime endTime,
        @Param("type") ScheduleExceptionType type
    );

    /**
     * Returns all exceptions that COULD apply on {@code date}:
     *   (a) Non-recurrent (or legacy recurrenceType IS NULL) with date == :date, OR
     *   (b) Recurrent (recurrenceType <> 'NONE') where anchor (date) <= :date AND
     *       (recurrenceEndDate IS NULL OR recurrenceEndDate >= :date).
     *
     * The caller MUST filter the recurrent rows in-memory via
     * {@link com.vinda.vinda.service.schedule.ScheduleExceptionRecurrenceHelper#appliesOnDate}
     * to apply the pattern (weekday / parity / day-of-month). The DB is the cheap pre-filter;
     * the helper is the cheap precise filter.
     *
     * Created 2026-05-16 for GAP MEDIO #8c (recurrent absences).
     */
    @Query("SELECT se FROM ScheduleException se WHERE se.professional = :professional AND ( " +
           "  (se.date = :date AND (se.recurrenceType IS NULL OR se.recurrenceType = com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType.NONE)) " +
           "  OR (se.recurrenceType IS NOT NULL " +
           "      AND se.recurrenceType <> com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType.NONE " +
           "      AND se.date <= :date " +
           "      AND (se.recurrenceEndDate IS NULL OR se.recurrenceEndDate >= :date)) " +
           ")")
    List<ScheduleException> findApplicableOnDate(
        @Param("professional") ProfessionalProfile professional,
        @Param("date") LocalDate date
    );

    /**
     * Variant of {@link #findApplicableOnDate} filtered by exception type.
     * Used by BranchAvailabilityServiceImpl which only cares about BLOCKED exceptions.
     */
    @Query("SELECT se FROM ScheduleException se WHERE se.professional = :professional AND se.type = :type AND ( " +
           "  (se.date = :date AND (se.recurrenceType IS NULL OR se.recurrenceType = com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType.NONE)) " +
           "  OR (se.recurrenceType IS NOT NULL " +
           "      AND se.recurrenceType <> com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType.NONE " +
           "      AND se.date <= :date " +
           "      AND (se.recurrenceEndDate IS NULL OR se.recurrenceEndDate >= :date)) " +
           ")")
    List<ScheduleException> findApplicableOnDateByType(
        @Param("professional") ProfessionalProfile professional,
        @Param("type") ScheduleExceptionType type,
        @Param("date") LocalDate date
    );
}

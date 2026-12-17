package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.PersonalEvent;
import com.vinda.vinda.model.enums.PersonalEventRecurrence;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface PersonalEventRepository extends JpaRepository<PersonalEvent, Long> {

    Optional<PersonalEvent> findByIdAndUserAccountId(Long id, Long userAccountId);

    @Query("""
            SELECT e FROM PersonalEvent e WHERE e.userAccount.id = :userId
            AND (
              (e.recurrence = :noneRec AND e.date BETWEEN :start AND :end)
              OR (e.recurrence <> :noneRec AND e.date <= :end
                  AND (e.recurrenceEndDate IS NULL OR e.recurrenceEndDate >= :start))
            )
            """)
    List<PersonalEvent> findForAgendaExpansion(
            @Param("userId") Long userId,
            @Param("start") LocalDate start,
            @Param("end") LocalDate end,
            @Param("noneRec") PersonalEventRecurrence noneRec
    );

    List<PersonalEvent> findByReminderEnabledTrue();

    /**
     * WAVE-B4 fix CAT09-P-006 (audit 2026-04-25): bounded variant — only events whose primary date
     * (or recurrence window) intersects [start, end]. Replaces the unbounded findByReminderEnabledTrue()
     * call in the every-5min scheduler, which used to load ALL future-and-past reminder events
     * (including 2027 dorm events).
     *
     * Logic mirrors findForAgendaExpansion: non-recurring events whose date is in window OR
     * recurring events whose date is <= end and (recurrenceEndDate IS NULL OR >= start).
     */
    @Query("""
            SELECT e FROM PersonalEvent e WHERE e.reminderEnabled = true
            AND (
              (e.recurrence = :noneRec AND e.date BETWEEN :start AND :end)
              OR (e.recurrence <> :noneRec AND e.date <= :end
                  AND (e.recurrenceEndDate IS NULL OR e.recurrenceEndDate >= :start))
            )
            """)
    List<PersonalEvent> findReminderCandidatesInRange(
            @Param("start") LocalDate start,
            @Param("end") LocalDate end,
            @Param("noneRec") PersonalEventRecurrence noneRec
    );
}

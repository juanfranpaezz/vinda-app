package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.ScheduleExceptionRecurrenceType;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.repository.ServiceScheduleRuleRepository;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Tests for recurrent BLOCKED schedule exceptions in AvailabilityServiceImpl.
 * Verifies that WEEKLY / BIWEEKLY / MONTHLY exceptions properly subtract from
 * available slots on the dates they apply to — and DO NOT apply on other dates.
 *
 * Created 2026-05-16 for GAP MEDIO #8c.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AvailabilityServiceImpl — recurrent BLOCKED exceptions")
class AvailabilityServiceRecurrentExceptionsTest {

    @Mock private ProfessionalScheduleRepository scheduleRepository;
    @Mock private ScheduleExceptionRepository exceptionRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ProfessionalAbsenceService professionalAbsenceService;
    @Mock private com.vinda.vinda.service.GoogleCalendarService googleCalendarService;
    @Mock private GoogleCalendarTokenRepository googleCalendarTokenRepository;
    // Added with ServiceScheduleRule feature — AvailabilityServiceImpl now requires this via @RequiredArgsConstructor
    @Mock private ServiceScheduleRuleRepository serviceScheduleRuleRepository;
    // FIX 3 (2026-05-17): ProfessionalServiceRepository added for resolveProServiceId()
    @Mock private ProfessionalServiceRepository professionalServiceRepository;
    // Wave SD-AVAIL (2026-05-27): DynamicSlotsService added for resolveEffectiveDurationForDay()
    @Mock private com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;

    private AvailabilityServiceImpl service;
    private ProfessionalProfile professional;
    private ProfessionalSchedule wedSchedule;

    // Test dates — Wed 2026-05-13 anchor, 30-day window for the recurrence
    private static final LocalDate WED_ANCHOR = LocalDate.of(2026, 5, 13);
    private static final LocalDate WED_NEXT = LocalDate.of(2026, 5, 20);
    private static final LocalDate THU_NEXT_DAY = LocalDate.of(2026, 5, 14);

    @BeforeEach
    void setUp() {
        // Wave SD-AVAIL: constructor now requires DynamicSlotsService as 9th parameter
        service = new AvailabilityServiceImpl(
                scheduleRepository, exceptionRepository, appointmentRepository,
                professionalAbsenceService, googleCalendarService, googleCalendarTokenRepository,
                serviceScheduleRuleRepository, professionalServiceRepository, dynamicSlotsService);

        professional = new ProfessionalProfile();
        professional.setId(1L);

        wedSchedule = new ProfessionalSchedule();
        wedSchedule.setId(10L);
        wedSchedule.setWeekday(Weekday.WEDNESDAY);
        wedSchedule.setStartTime(LocalTime.of(16, 0));
        wedSchedule.setEndTime(LocalTime.of(20, 0));
        wedSchedule.setIsActive(true);

        ProfessionalSchedule thuSchedule = new ProfessionalSchedule();
        thuSchedule.setId(11L);
        thuSchedule.setWeekday(Weekday.THURSDAY);
        thuSchedule.setStartTime(LocalTime.of(16, 0));
        thuSchedule.setEndTime(LocalTime.of(20, 0));
        thuSchedule.setIsActive(true);

        // Default appointments empty
        lenient().when(appointmentRepository.findByProfessionalAndDate(eq(professional), any(LocalDate.class)))
                .thenReturn(Collections.emptyList());
        // No absences
        lenient().when(professionalAbsenceService.getAbsenceBlockedRanges(eq(professional), any(LocalDate.class)))
                .thenReturn(Collections.emptyList());
        // No GCal tokens
        lenient().when(googleCalendarTokenRepository.findAllByProfessional_Id(anyLong()))
                .thenReturn(Collections.emptyList());

        // Schedule per weekday
        lenient().when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(
                eq(professional), eq(Weekday.WEDNESDAY), eq(true)))
                .thenReturn(List.of(wedSchedule));
        lenient().when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(
                eq(professional), eq(Weekday.THURSDAY), eq(true)))
                .thenReturn(List.of(thuSchedule));
    }

    @Test
    @DisplayName("WEEKLY BLOCKED 18:00-20:00 on Wednesdays — anchor Wed has 16:00 slot only; next Wed same; Thu unaffected")
    void weeklyBlocked_appliesOnAllMatchingWedsAndNotOnThu() {
        ScheduleException blocked = ScheduleException.builder()
                .id(100L)
                .professional(professional)
                .date(WED_ANCHOR)
                .type(ScheduleExceptionType.BLOCKED)
                .startTime(LocalTime.of(18, 0))
                .endTime(LocalTime.of(20, 0))
                .recurrenceType(ScheduleExceptionRecurrenceType.WEEKLY)
                .recurrenceEndDate(WED_ANCHOR.plusDays(30))
                .build();

        // Stub: the repository returns the recurrent block when queried for any Wed in the window.
        // findApplicableOnDate is the lookup query the service now uses.
        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(WED_ANCHOR)))
                .thenReturn(List.of(blocked));
        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(WED_NEXT)))
                .thenReturn(List.of(blocked));
        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(THU_NEXT_DAY)))
                .thenReturn(List.of(blocked));

        // Anchor Wed: 16:00-20:00 minus 18:00-20:00 = 16:00-18:00 → with 60min slots: 16:00, 17:00
        List<AvailableSlotDTO> wedSlots = service.getAvailableSlots(professional, WED_ANCHOR, 60);
        assertThat(wedSlots).extracting(AvailableSlotDTO::getStartTime)
                .containsExactly(LocalTime.of(16, 0), LocalTime.of(17, 0));

        // Following Wednesday: same result — recurrence applies
        List<AvailableSlotDTO> nextWedSlots = service.getAvailableSlots(professional, WED_NEXT, 60);
        assertThat(nextWedSlots).extracting(AvailableSlotDTO::getStartTime)
                .as("Recurrent WEEKLY exception must also apply on the next Wednesday")
                .containsExactly(LocalTime.of(16, 0), LocalTime.of(17, 0));

        // Thursday following the anchor: exception does NOT apply (wrong weekday)
        // Slots should be the full 16:00-20:00 → 16:00, 17:00, 18:00, 19:00
        List<AvailableSlotDTO> thuSlots = service.getAvailableSlots(professional, THU_NEXT_DAY, 60);
        assertThat(thuSlots).extracting(AvailableSlotDTO::getStartTime)
                .as("WEEKLY exception anchored on Wed must NOT apply on Thursday")
                .containsExactly(LocalTime.of(16, 0), LocalTime.of(17, 0), LocalTime.of(18, 0), LocalTime.of(19, 0));
    }

    @Test
    @DisplayName("BIWEEKLY BLOCKED on Wed — applies anchor week (week 0) and +14 days; SKIPS +7 days")
    void biweeklyBlocked_evenWeeksOnly() {
        ScheduleException blocked = ScheduleException.builder()
                .id(101L)
                .professional(professional)
                .date(WED_ANCHOR)
                .type(ScheduleExceptionType.BLOCKED)
                .startTime(LocalTime.of(18, 0))
                .endTime(LocalTime.of(20, 0))
                .recurrenceType(ScheduleExceptionRecurrenceType.BIWEEKLY)
                .recurrenceEndDate(WED_ANCHOR.plusDays(60))
                .build();

        LocalDate weekOne = WED_ANCHOR.plusDays(7);   // "off" week
        LocalDate weekTwo = WED_ANCHOR.plusDays(14);  // "on" week

        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(WED_ANCHOR)))
                .thenReturn(List.of(blocked));
        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(weekOne)))
                .thenReturn(List.of(blocked));
        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(weekTwo)))
                .thenReturn(List.of(blocked));

        // Anchor: applied → 16:00, 17:00 only
        assertThat(service.getAvailableSlots(professional, WED_ANCHOR, 60))
                .extracting(AvailableSlotDTO::getStartTime)
                .containsExactly(LocalTime.of(16, 0), LocalTime.of(17, 0));

        // +7 days: BIWEEKLY off-week, so the helper rejects it → full window 16-20 returned
        assertThat(service.getAvailableSlots(professional, weekOne, 60))
                .extracting(AvailableSlotDTO::getStartTime)
                .as("BIWEEKLY exception must NOT apply on the off-week (+7 days)")
                .containsExactly(LocalTime.of(16, 0), LocalTime.of(17, 0), LocalTime.of(18, 0), LocalTime.of(19, 0));

        // +14 days: on-week → applies again
        assertThat(service.getAvailableSlots(professional, weekTwo, 60))
                .extracting(AvailableSlotDTO::getStartTime)
                .as("BIWEEKLY exception must apply again on +14 days (on-week)")
                .containsExactly(LocalTime.of(16, 0), LocalTime.of(17, 0));
    }

    @Test
    @DisplayName("Backwards compat: NONE / null recurrence — only the exact date is blocked")
    void noneRecurrence_legacyBehaviourPreserved() {
        ScheduleException blocked = ScheduleException.builder()
                .id(102L)
                .professional(professional)
                .date(WED_ANCHOR)
                .type(ScheduleExceptionType.BLOCKED)
                .startTime(LocalTime.of(18, 0))
                .endTime(LocalTime.of(20, 0))
                // recurrenceType deliberately NULL (legacy row pre-2026-05-16)
                .build();

        // The new query returns this row for the exact anchor date (because date = :date branch),
        // and returns empty for any other date (because recurrenceType IS NULL fails the recurrent branch).
        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(WED_ANCHOR)))
                .thenReturn(List.of(blocked));
        when(exceptionRepository.findApplicableOnDate(eq(professional), eq(WED_NEXT)))
                .thenReturn(Collections.emptyList());

        // Anchor Wed: blocked applies
        assertThat(service.getAvailableSlots(professional, WED_ANCHOR, 60))
                .extracting(AvailableSlotDTO::getStartTime)
                .containsExactly(LocalTime.of(16, 0), LocalTime.of(17, 0));

        // Next Wed: no rows returned → no block → full schedule
        assertThat(service.getAvailableSlots(professional, WED_NEXT, 60))
                .extracting(AvailableSlotDTO::getStartTime)
                .as("Legacy NONE exception must NOT bleed to next week")
                .containsExactly(LocalTime.of(16, 0), LocalTime.of(17, 0), LocalTime.of(18, 0), LocalTime.of(19, 0));
    }
}

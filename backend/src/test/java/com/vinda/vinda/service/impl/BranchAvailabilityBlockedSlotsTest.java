package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.BranchAvailabilityService;
import com.vinda.vinda.service.DynamicSlotsService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.service.ProfessionalServiceService;
import com.vinda.vinda.model.dto.availability.BranchServiceAvailabilityDTO;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Unit tests for FIX-5 (2026-04-11):
 * BranchAvailabilityServiceImpl.calculateDailySlotsForProfessional() must filter
 * BLOCKED ScheduleExceptions and not return those time slots as available.
 *
 * Test strategy (red-green):
 *   - Without FIX-5: a BLOCKED exception on 09:00–10:00 still returns a slot at 09:00.
 *   - With FIX-5: the same exception causes the slot at 09:00 to be excluded.
 *
 * These tests verify the post-fix behaviour (green state after fix applied).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BranchAvailabilityServiceImpl — FIX-5: BLOCKED schedule exceptions filter")
class BranchAvailabilityBlockedSlotsTest {

    // ── Dependencies ──────────────────────────────────────────────────────────

    @Mock private BranchRepository branchRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private ProfessionalScheduleRepository professionalScheduleRepository;
    @Mock private ProfessionalCompanyAssignmentRepository professionalCompanyAssignmentRepository;
    @Mock private ProfessionalServiceService professionalServiceService;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private ProfessionalAbsenceService professionalAbsenceService;
    @Mock private DynamicSlotsService dynamicSlotsService;
    @Mock private ScheduleExceptionRepository scheduleExceptionRepository;

    private BranchAvailabilityServiceImpl service;

    // ── Test fixtures ─────────────────────────────────────────────────────────

    private Branch branch;
    private Company company;
    private com.vinda.vinda.model.entity.Service pilatesService;
    private ProfessionalProfile professional;
    private ProfessionalSchedule mondaySchedule;

    // Fixed test date: a Monday
    private static final LocalDate MONDAY = LocalDate.of(2026, 4, 13);

    @BeforeEach
    void setUp() {
        // GAP 2 follow-up (2026-05-17): BranchAvailabilityServiceImpl agregó serviceScheduleRuleRepository
        // y professionalServiceRepository para la semántica B granular. Los tests FIX-5 existentes
        // no validan la nueva funcionalidad granular → pasar null (granularDynamicSlotsEnabled=false
        // por default en los tests, así que resolveServiceAllowedRanges retorna null sin tocarlos).
        service = new BranchAvailabilityServiceImpl(
                branchRepository, serviceRepository, professionalScheduleRepository,
                professionalCompanyAssignmentRepository, professionalServiceService,
                appointmentRepository, roomRepository, professionalProfileRepository,
                professionalAbsenceService, dynamicSlotsService, scheduleExceptionRepository,
                null, null, null, null);

        company = new Company();
        company.setId(10L);

        branch = new Branch();
        branch.setId(1L);
        branch.setCompany(company);

        pilatesService = new com.vinda.vinda.model.entity.Service();
        pilatesService.setId(5L);
        pilatesService.setDurationMinutes(60);
        pilatesService.setCompany(company);

        professional = new ProfessionalProfile();
        professional.setId(20L);

        // Monday schedule: 09:00–11:00 (allows slots at 09:00 and 10:00 for 60-min service)
        mondaySchedule = new ProfessionalSchedule();
        mondaySchedule.setId(100L);
        mondaySchedule.setWeekday(Weekday.MONDAY);
        mondaySchedule.setStartTime(LocalTime.of(9, 0));
        mondaySchedule.setEndTime(LocalTime.of(11, 0));
        mondaySchedule.setRoom(null);
        mondaySchedule.setCompany(company);
        mondaySchedule.setIsActive(true);

        // Default mocks for unrelated methods
        ProfessionalCompanyAssignment assignment = new ProfessionalCompanyAssignment();
        assignment.setProfessional(professional);

        when(branchRepository.findById(1L)).thenReturn(java.util.Optional.of(branch));
        when(serviceRepository.findById(5L)).thenReturn(java.util.Optional.of(pilatesService));
        when(professionalCompanyAssignmentRepository.findByCompanyAndIsActiveTrue(company))
                .thenReturn(List.of(assignment));
        when(professionalServiceService.isProfessionalQualifiedForService(eq(professional), eq(pilatesService)))
                .thenReturn(true);
        when(professionalScheduleRepository.findByProfessionalAndIsActive(eq(professional), eq(true)))
                .thenReturn(List.of(mondaySchedule));
        when(professionalAbsenceService.getAbsenceBlockedRanges(eq(professional), eq(MONDAY)))
                .thenReturn(Collections.emptyList());
        // lenient: el test classic_withPreGeneratedAvailable_filtersToPreGenerated override este
        // stub con su propia lista para validar el filtro de FIX B3. Sin lenient, Mockito strict
        // detecta el stub default como "unnecessary" en el test que lo redefine.
        lenient().when(appointmentRepository.findByProfessionalAndDateBetween(
                eq(professional), eq(MONDAY), eq(MONDAY)))
                .thenReturn(Collections.emptyList());
        when(dynamicSlotsService.isDynamicSlotsEnabled(anyLong(), anyLong())).thenReturn(false);
        // lenient: this stub is only invoked when slots are non-empty (the aggregation step
        // that loads profiles for the AvailableProfessionalDTO list). When all slots are blocked
        // the map is empty and findById is never called — lenient avoids UnnecessaryStubbingException.
        lenient().when(professionalProfileRepository.findById(20L)).thenReturn(java.util.Optional.of(professional));
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test 1 — Baseline: no BLOCKED exceptions → both slots (09:00, 10:00) returned
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("Baseline: no BLOCKED exceptions")
    class NoBlockedExceptions {

        @Test
        @DisplayName("Both 09:00 and 10:00 slots are returned when no BLOCKED exceptions exist")
        void noBlockedExceptions_allSlotsAvailable() {
            // No BLOCKED exceptions
            when(scheduleExceptionRepository.findApplicableOnDateByType(
                    eq(professional), eq(ScheduleExceptionType.BLOCKED), eq(MONDAY)))
                    .thenReturn(Collections.emptyList());

            BranchServiceAvailabilityDTO result =
                    service.getAggregatedAvailability(1L, 5L, null, MONDAY, MONDAY);

            assertThat(result.getSlots()).isNotNull();
            // 09:00–11:00 with 60-min service → slots at 09:00 and 10:00
            assertThat(result.getSlots()).hasSize(2);
            List<LocalTime> times = result.getSlots().stream()
                    .map(s -> s.getTime())
                    .toList();
            assertThat(times).containsExactlyInAnyOrder(
                    LocalTime.of(9, 0), LocalTime.of(10, 0));
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // Test 2 — FIX-5 core: BLOCKED exception on 09:00–10:00 removes the 09:00 slot
    // This is the regression test: without FIX-5 this test FAILS (09:00 still returned).
    // With FIX-5 applied: test PASSES (09:00 correctly excluded).
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("FIX-5: BLOCKED exception filters out overlapping slot")
    class BlockedExceptionFiltering {

        @Test
        @DisplayName("BLOCKED 09:00-10:00 removes the 09:00 slot — 10:00 slot still shown")
        void blockedException_09to10_removes_09slot() {
            // BLOCKED exception covering 09:00–10:00
            ScheduleException blocked = new ScheduleException();
            blocked.setId(1L);
            blocked.setProfessional(professional);
            blocked.setDate(MONDAY);
            blocked.setType(ScheduleExceptionType.BLOCKED);
            blocked.setStartTime(LocalTime.of(9, 0));
            blocked.setEndTime(LocalTime.of(10, 0));
            blocked.setReason("Personal appointment");

            when(scheduleExceptionRepository.findApplicableOnDateByType(
                    eq(professional), eq(ScheduleExceptionType.BLOCKED), eq(MONDAY)))
                    .thenReturn(List.of(blocked));

            BranchServiceAvailabilityDTO result =
                    service.getAggregatedAvailability(1L, 5L, null, MONDAY, MONDAY);

            assertThat(result.getSlots()).isNotNull();

            // Only the 10:00 slot must remain — 09:00 is blocked
            assertThat(result.getSlots()).hasSize(1);
            assertThat(result.getSlots().get(0).getTime())
                    .as("The remaining slot must be 10:00, not the blocked 09:00")
                    .isEqualTo(LocalTime.of(10, 0));
        }

        /**
         * FIX B3 (2026-05-16): cuando hay AVAILABLE pre-generados en modo clásico, solo se
         * muestran los slots cuyo start time coincide con un AVAILABLE pre-generado.
         * Sin este filtro, el endpoint mostraría "phantom slots" — horarios libres del schedule
         * sin appointment AVAILABLE detrás, que el cliente no puede reservar realmente.
         *
         * Caso testeado: schedule 09:00-11:00 con servicio 60min → genera potencial 09:00 y 10:00.
         * Owner pre-generó solo AVAILABLE a las 10:00 (no a las 09:00). Solo se debe mostrar 10:00.
         */
        @Test
        @DisplayName("FIX B3: clásico con AVAILABLE pre-generados → solo muestra esos horarios")
        void classic_withPreGeneratedAvailable_filtersToPreGenerated() {
            // No BLOCKED exceptions
            when(scheduleExceptionRepository.findApplicableOnDateByType(
                    eq(professional), eq(ScheduleExceptionType.BLOCKED), eq(MONDAY)))
                    .thenReturn(Collections.emptyList());

            // AVAILABLE pre-generado solo a las 10:00 (no a las 09:00)
            Appointment availableAt10 = new Appointment();
            availableAt10.setId(500L);
            availableAt10.setProfessional(professional);
            availableAt10.setDate(MONDAY);
            availableAt10.setStartTime(LocalTime.of(10, 0));
            availableAt10.setEndTime(LocalTime.of(11, 0));
            availableAt10.setStatus(AppointmentStatus.AVAILABLE);
            availableAt10.setCurrentParticipants(0);
            availableAt10.setMaxCapacity(1);

            when(appointmentRepository.findByProfessionalAndDateBetween(
                    eq(professional), eq(MONDAY), eq(MONDAY)))
                    .thenReturn(List.of(availableAt10));

            BranchServiceAvailabilityDTO result =
                    service.getAggregatedAvailability(1L, 5L, null, MONDAY, MONDAY);

            assertThat(result.getSlots()).isNotNull();
            // Solo el slot 10:00 (que tiene AVAILABLE pre-generado), NO el 09:00 (phantom)
            assertThat(result.getSlots()).hasSize(1);
            assertThat(result.getSlots().get(0).getTime())
                    .as("Solo el slot 10:00 debe aparecer — 09:00 era phantom (sin AVAILABLE pre-generado)")
                    .isEqualTo(LocalTime.of(10, 0));
        }

        @Test
        @DisplayName("BLOCKED exception covering full window returns no slots for the day")
        void blockedException_fullDay_returnsNoSlots() {
            // BLOCKED covering entire schedule window 09:00–11:00
            ScheduleException blocked = new ScheduleException();
            blocked.setId(2L);
            blocked.setProfessional(professional);
            blocked.setDate(MONDAY);
            blocked.setType(ScheduleExceptionType.BLOCKED);
            blocked.setStartTime(LocalTime.of(9, 0));
            blocked.setEndTime(LocalTime.of(11, 0));
            blocked.setReason("Equipment maintenance");

            when(scheduleExceptionRepository.findApplicableOnDateByType(
                    eq(professional), eq(ScheduleExceptionType.BLOCKED), eq(MONDAY)))
                    .thenReturn(List.of(blocked));

            BranchServiceAvailabilityDTO result =
                    service.getAggregatedAvailability(1L, 5L, null, MONDAY, MONDAY);

            assertThat(result.getSlots())
                    .as("All slots must be filtered when a BLOCKED exception covers the full schedule window")
                    .isEmpty();
        }
    }
}

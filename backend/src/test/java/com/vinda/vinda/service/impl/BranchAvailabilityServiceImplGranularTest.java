package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.availability.BranchServiceAvailabilityDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.model.enums.ScheduleExceptionType;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.DynamicSlotsService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
import com.vinda.vinda.service.ProfessionalServiceService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Tests for GAP 2 FIX (2026-05-17): BranchAvailabilityServiceImpl aplica semántica B
 * (granular dynamic slots) en la ruta de reserva via sucursal.
 *
 * Antes del fix: un cliente que reserva via Branch veía slots para "Consulta inicial"
 * en viernes aunque Laura solo configura ese servicio lun-mié.
 * Después del fix: BranchAvailability aplica la misma semántica B que AvailabilityServiceImpl.
 *
 * TC-B01: Laura con regla lun-mié, cliente reserva via Branch el viernes → 0 slots.
 * TC-B02: Backward compat — Marta sin reglas → disponibilidad completa via Branch.
 * TC-B03: Laura con regla miércoles [10-14], cliente via Branch el miércoles → slots en [10-14].
 * TC-B04: ProfessionalService no existe → backward compat (resolveProServiceId retorna null).
 *
 * Created: 2026-05-17 — cerrar deuda V1.0 pre-Laura.
 */
@ExtendWith(MockitoExtension.class)
// LENIENT: los setUp stubs son compartidos entre todos los tests;
// algunos tests usan solo un subconjunto de los stubs → evitar UnnecessaryStubbingException.
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("BranchAvailabilityServiceImpl — GAP 2: semántica B granular en ruta Branch")
class BranchAvailabilityServiceImplGranularTest {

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
    // GAP 2: nuevas dependencias para semántica B en Branch
    @Mock private ServiceScheduleRuleRepository serviceScheduleRuleRepository;
    @Mock private ProfessionalServiceRepository professionalServiceRepository;

    private BranchAvailabilityServiceImpl service;

    // Test fixtures
    private Branch branch;
    private Company company;
    private com.vinda.vinda.model.entity.Service consultaService;
    private ProfessionalProfile professional;

    // WEDNESDAY 2026-05-13: día con horario y regla activa para Laura
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 5, 13);
    // FRIDAY 2026-05-15: día SIN regla para "Consulta inicial" (Laura atiende lun-mié)
    private static final LocalDate FRIDAY = LocalDate.of(2026, 5, 15);

    @BeforeEach
    void setUp() {
        // Constructor con 15 parámetros (orden de declaración de campos final en la clase)
        service = new BranchAvailabilityServiceImpl(
                branchRepository, serviceRepository, professionalScheduleRepository,
                professionalCompanyAssignmentRepository, professionalServiceService,
                appointmentRepository, roomRepository, professionalProfileRepository,
                professionalAbsenceService, dynamicSlotsService, scheduleExceptionRepository,
                null, null,
                serviceScheduleRuleRepository, professionalServiceRepository);

        // Activar feature flag (default true en prod, default false en test hasta que se setea)
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        company = new Company();
        company.setId(10L);

        branch = new Branch();
        branch.setId(1L);
        branch.setCompany(company);

        // "Consulta inicial" de Laura — 60 min
        consultaService = new com.vinda.vinda.model.entity.Service();
        consultaService.setId(5L);
        consultaService.setDurationMinutes(60);
        consultaService.setCompany(company);

        professional = new ProfessionalProfile();
        professional.setId(20L);
        professional.setFullName("Laura Test");

        // Assignment: professional pertenece a la empresa
        ProfessionalCompanyAssignment assignment = new ProfessionalCompanyAssignment();
        assignment.setProfessional(professional);

        lenient().when(branchRepository.findById(1L)).thenReturn(Optional.of(branch));
        lenient().when(serviceRepository.findById(5L)).thenReturn(Optional.of(consultaService));
        lenient().when(professionalCompanyAssignmentRepository.findByCompanyAndIsActiveTrue(company))
                .thenReturn(List.of(assignment));
        lenient().when(professionalServiceService.isProfessionalQualifiedForService(
                eq(professional), eq(consultaService)))
                .thenReturn(true);
        lenient().when(professionalAbsenceService.getAbsenceBlockedRanges(any(), any()))
                .thenReturn(Collections.emptyList());
        lenient().when(appointmentRepository.findByProfessionalAndDateBetween(any(), any(), any()))
                .thenReturn(Collections.emptyList());
        // Modo dinámico para que no filtre por AVAILABLE pre-generados
        lenient().when(dynamicSlotsService.isDynamicSlotsEnabled(anyLong(), anyLong())).thenReturn(true);
        lenient().when(dynamicSlotsService.getBufferMinutes(anyLong(), anyLong())).thenReturn(0);
        lenient().when(scheduleExceptionRepository.findApplicableOnDateByType(any(), any(), any()))
                .thenReturn(Collections.emptyList());
        // profesional mockeable para el AvailableProfessionalDTO
        lenient().when(professionalProfileRepository.findById(20L))
                .thenReturn(Optional.of(professional));

        // Wave SD-AVAIL (2026-05-27): default lenient stub para resolveEffectiveDurationMinutes.
        // Simula el comportamiento real: override != null → retorna override; null → service.durationMinutes.
        // Tests que necesitan un valor específico pueden sobreescribir con stub explícito.
        lenient().when(dynamicSlotsService.resolveEffectiveDurationMinutes(any(), any()))
                .thenAnswer(invocation -> {
                    ServiceScheduleRule r = invocation.getArgument(0);
                    com.vinda.vinda.model.entity.Service s = invocation.getArgument(1);
                    if (r != null && r.getSlotDurationOverrideMinutes() != null) {
                        return r.getSlotDurationOverrideMinutes();
                    }
                    return s != null ? s.getDurationMinutes() : 60;
                });
    }

    /**
     * Helper: crea un ProfessionalSchedule para el día dado, 09:00-18:00.
     */
    private ProfessionalSchedule schedule(Weekday weekday) {
        ProfessionalSchedule s = new ProfessionalSchedule();
        s.setId(100L);
        s.setWeekday(weekday);
        s.setStartTime(LocalTime.of(9, 0));
        s.setEndTime(LocalTime.of(18, 0));
        s.setRoom(null);
        s.setCompany(company);
        s.setIsActive(true);
        return s;
    }

    /**
     * Helper: crea un ProfessionalService stub con el ID dado.
     */
    private ProfessionalService psStub(Long psId) {
        ProfessionalService ps = new ProfessionalService();
        ps.setId(psId);
        return ps;
    }

    /**
     * Helper: crea una ServiceScheduleRule para el día y rango dados.
     */
    private ServiceScheduleRule rule(Weekday weekday, LocalTime start, LocalTime end) {
        ServiceScheduleRule r = new ServiceScheduleRule();
        r.setId(200L);
        r.setWeekday(weekday);
        r.setStartTime(start);
        r.setEndTime(end);
        r.setActive(true);
        r.setCompanyId(10L);
        return r;
    }

    /**
     * TC-B01 — Semántica B en ruta Branch: Laura atiende "Consulta inicial" lun-mié.
     * Cliente reserva via Branch el VIERNES → 0 slots.
     *
     * Antes del fix: BranchAvailability ignoraba las reglas granulares → mostraba horario completo.
     * Después del fix: aplica semántica B → día sin regla = BLOQUEADO.
     */
    @Test
    @DisplayName("TC-B01: Laura lun-mié, cliente via Branch viernes → 0 slots (Semántica B)")
    void tcB01_lauraBranch_friday_blockedBySemanticsB() {
        // Laura trabaja viernes 09-18 en schedule base
        when(professionalScheduleRepository.findByProfessionalAndIsActive(eq(professional), eq(true)))
                .thenReturn(List.of(schedule(Weekday.FRIDAY)));

        // resolveProServiceId: Laura (id=20) + consultaService (id=5) → psId=42
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(20L), eq(5L)))
                .thenReturn(Optional.of(psStub(42L)));

        // Semántica B Paso A: psId=42 tiene reglas en otros días
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(42L)))
                .thenReturn(true);

        // Semántica B Paso B: no hay regla para VIERNES
        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(42L), eq(Weekday.FRIDAY)))
                .thenReturn(Collections.emptyList());

        BranchServiceAvailabilityDTO result =
                service.getAggregatedAvailability(1L, 5L, null, FRIDAY, FRIDAY);

        // Semántica B: servicio tiene reglas pero no para viernes → BLOQUEADO → 0 slots
        assertThat(result.getSlots()).isEmpty();
    }

    /**
     * TC-B02 — Backward compat en ruta Branch: Marta sin reglas → disponibilidad completa.
     *
     * Marta atiende lunes 09-11 (2 slots de 60min). Sin reglas configuradas → backward compat.
     * La semántica B NO se activa → mismo comportamiento que antes del fix.
     */
    @Test
    @DisplayName("TC-B02: Marta (sin reglas) via Branch → disponibilidad completa (backward compat)")
    void tcB02_martaBranch_noRules_fullAvailability() {
        // Marta trabaja lunes 09-11 (2 slots de 60min)
        ProfessionalSchedule mondaySchedule = new ProfessionalSchedule();
        mondaySchedule.setId(101L);
        mondaySchedule.setWeekday(Weekday.MONDAY);
        mondaySchedule.setStartTime(LocalTime.of(9, 0));
        mondaySchedule.setEndTime(LocalTime.of(11, 0));
        mondaySchedule.setRoom(null);
        mondaySchedule.setCompany(company);
        mondaySchedule.setIsActive(true);

        LocalDate monday = LocalDate.of(2026, 5, 11); // lunes
        when(professionalScheduleRepository.findByProfessionalAndIsActive(eq(professional), eq(true)))
                .thenReturn(List.of(mondaySchedule));
        when(professionalAbsenceService.getAbsenceBlockedRanges(eq(professional), eq(monday)))
                .thenReturn(Collections.emptyList());
        when(scheduleExceptionRepository.findApplicableOnDateByType(
                eq(professional), eq(ScheduleExceptionType.BLOCKED), eq(monday)))
                .thenReturn(Collections.emptyList());

        // resolveProServiceId retorna psId=77
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(20L), eq(5L)))
                .thenReturn(Optional.of(psStub(77L)));

        // Marta: 0 reglas configuradas → backward compat (resolveServiceAllowedRanges retorna null)
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(77L)))
                .thenReturn(false);

        BranchServiceAvailabilityDTO result =
                service.getAggregatedAvailability(1L, 5L, null, monday, monday);

        // Backward compat: 2 slots disponibles (09:00 y 10:00)
        assertThat(result.getSlots()).hasSize(2);
        assertThat(result.getSlots().get(0).getTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(result.getSlots().get(1).getTime()).isEqualTo(LocalTime.of(10, 0));
    }

    /**
     * TC-B03 — Semántica B en ruta Branch: regla activa para MIÉRCOLES [10:00-14:00].
     * Cliente reserva via Branch el miércoles → slots solo en [10:00-14:00].
     * Verifica que la intersección ocurra correctamente en la ruta Branch.
     */
    @Test
    @DisplayName("TC-B03: Laura regla miércoles [10-14], cliente via Branch miércoles → slots en [10-14]")
    void tcB03_lauraBranch_wednesday_slotsWithinRule() {
        // Laura trabaja miércoles 09-18 en schedule base
        when(professionalScheduleRepository.findByProfessionalAndIsActive(eq(professional), eq(true)))
                .thenReturn(List.of(schedule(Weekday.WEDNESDAY)));
        when(scheduleExceptionRepository.findApplicableOnDateByType(
                eq(professional), eq(ScheduleExceptionType.BLOCKED), eq(WEDNESDAY)))
                .thenReturn(Collections.emptyList());

        // resolveProServiceId: psId=42
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(20L), eq(5L)))
                .thenReturn(Optional.of(psStub(42L)));

        // Semántica B Paso A: tiene reglas
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(42L)))
                .thenReturn(true);

        // Semántica B Paso B: regla miércoles [10:00-14:00]
        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(42L), eq(Weekday.WEDNESDAY)))
                .thenReturn(List.of(rule(Weekday.WEDNESDAY, LocalTime.of(10, 0), LocalTime.of(14, 0))));

        BranchServiceAvailabilityDTO result =
                service.getAggregatedAvailability(1L, 5L, null, WEDNESDAY, WEDNESDAY);

        // Intersección: base [09-18] ∩ regla [10-14] → solo slots en [10-14]
        // Con servicio 60min y horario 09-18, sin restricción serían 9 slots.
        // Con regla [10-14] → solo 10:00, 11:00, 12:00, 13:00 (4 slots en el rango permitido)
        assertThat(result.getSlots()).isNotEmpty();
        result.getSlots().forEach(slot -> {
            assertThat(slot.getTime()).isAfterOrEqualTo(LocalTime.of(10, 0));
            assertThat(slot.getTime()).isBefore(LocalTime.of(14, 0));
        });
        assertThat(result.getSlots()).hasSize(4);
    }

    /**
     * TC-B04 — Backward compat en ruta Branch: ProfessionalService no existe.
     * resolveServiceAllowedRanges retorna null → sin restricción granular.
     *
     * Verifica que la ausencia de ProfessionalService no rompa la disponibilidad.
     * Horario: lunes 09-11 → 2 slots de 60min disponibles.
     */
    @Test
    @DisplayName("TC-B04: ProfessionalService no existe → backward compat (disponibilidad completa)")
    void tcB04_noProfessionalService_backwardCompat() {
        LocalDate monday = LocalDate.of(2026, 5, 11);

        ProfessionalSchedule mondaySchedule = new ProfessionalSchedule();
        mondaySchedule.setId(102L);
        mondaySchedule.setWeekday(Weekday.MONDAY);
        mondaySchedule.setStartTime(LocalTime.of(9, 0));
        mondaySchedule.setEndTime(LocalTime.of(11, 0));
        mondaySchedule.setRoom(null);
        mondaySchedule.setCompany(company);
        mondaySchedule.setIsActive(true);

        when(professionalScheduleRepository.findByProfessionalAndIsActive(eq(professional), eq(true)))
                .thenReturn(List.of(mondaySchedule));
        when(professionalAbsenceService.getAbsenceBlockedRanges(eq(professional), eq(monday)))
                .thenReturn(Collections.emptyList());
        when(scheduleExceptionRepository.findApplicableOnDateByType(
                eq(professional), eq(ScheduleExceptionType.BLOCKED), eq(monday)))
                .thenReturn(Collections.emptyList());

        // ProfessionalService no existe → resolveProServiceId retorna null → backward compat
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(20L), eq(5L)))
                .thenReturn(Optional.empty());

        BranchServiceAvailabilityDTO result =
                service.getAggregatedAvailability(1L, 5L, null, monday, monday);

        // Backward compat: sin ProfessionalService → sin restricción → 2 slots (09:00, 10:00)
        assertThat(result.getSlots()).hasSize(2);
    }
}

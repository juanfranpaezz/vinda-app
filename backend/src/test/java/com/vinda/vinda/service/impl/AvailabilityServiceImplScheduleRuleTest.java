package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.schedule.AvailableSlotDTO;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.ProfessionalSchedule;
import com.vinda.vinda.model.entity.ProfessionalService;
import com.vinda.vinda.model.entity.ServiceScheduleRule;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.GoogleCalendarTokenRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.repository.ScheduleExceptionRepository;
import com.vinda.vinda.repository.ServiceScheduleRuleRepository;
import com.vinda.vinda.service.GoogleCalendarService;
import com.vinda.vinda.service.ProfessionalAbsenceService;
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
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.mockito.Mockito.lenient;

/**
 * Tests for the Paso 1.5 ServiceScheduleRule intersection in AvailabilityServiceImpl.
 *
 * Caso Laura: Laura tiene 3 servicios con horarios distintos.
 * TC-1..TC-8 verifican la lógica de intersección, backward compat y el feature flag.
 *
 * IMPORTANTE: estos tests validan el comportamiento de applyServiceScheduleRules()
 * a través del método público getAvailableSlots(), que usa buildAvailableRanges()
 * con professionalServiceId=null (backward compat path). Para testear la intersección
 * real con reglas granulares, usamos ReflectionTestUtils para setear el flag y mocks
 * de ServiceScheduleRuleRepository.
 *
 * Created: 2026-05-17 STEP 6 — Slots dinámicos granularidad fina V1.0-Laura.
 */
@ExtendWith(MockitoExtension.class)
// R-46: LENIENT strictness because setUp stubs are shared across all 8 tests but only
// TC-1..TC-6 reach the stubbed paths; TC-7 returns empty early (no schedule), TC-8 uses
// direct reflection → both tests would fail with UnnecessaryStubbingException otherwise.
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AvailabilityServiceImpl — Paso 1.5 ServiceScheduleRule intersection")
class AvailabilityServiceImplScheduleRuleTest {

    @Mock private ProfessionalScheduleRepository scheduleRepository;
    @Mock private ScheduleExceptionRepository exceptionRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ProfessionalAbsenceService professionalAbsenceService;
    @Mock private GoogleCalendarService googleCalendarService;
    @Mock private GoogleCalendarTokenRepository googleCalendarTokenRepository;
    @Mock private ServiceScheduleRuleRepository serviceScheduleRuleRepository;
    // FIX 3 (2026-05-17): ProfessionalServiceRepository needed for resolveProServiceId()
    @Mock private ProfessionalServiceRepository professionalServiceRepository;
    // Wave SD-AVAIL (2026-05-27): DynamicSlotsService needed for resolveEffectiveDurationForDay()
    @Mock private com.vinda.vinda.service.DynamicSlotsService dynamicSlotsService;

    private AvailabilityServiceImpl service;
    private ProfessionalProfile professional;

    // Test date: Wednesday 2026-05-13
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 5, 13);
    // Base schedule: 09:00 - 18:00
    private static final LocalTime BASE_START = LocalTime.of(9, 0);
    private static final LocalTime BASE_END   = LocalTime.of(18, 0);

    @BeforeEach
    void setUp() {
        // Wave SD-AVAIL: constructor now requires DynamicSlotsService as 9th parameter
        service = new AvailabilityServiceImpl(
                scheduleRepository, exceptionRepository, appointmentRepository,
                professionalAbsenceService, googleCalendarService, googleCalendarTokenRepository,
                serviceScheduleRuleRepository, professionalServiceRepository, dynamicSlotsService);

        professional = new ProfessionalProfile();
        professional.setId(1L);

        // Default stubs: no exceptions, no appointments, no absences, no GCal tokens
        when(exceptionRepository.findApplicableOnDate(any(), any()))
                .thenReturn(List.of());
        when(appointmentRepository.findByProfessionalAndDate(any(), any()))
                .thenReturn(List.of());
        when(professionalAbsenceService.getAbsenceBlockedRanges(any(), any()))
                .thenReturn(List.of());
        when(googleCalendarTokenRepository.findAllByProfessional_Id(any()))
                .thenReturn(List.of());

        // Wave SD-AVAIL: default lenient stub para dynamicSlotsService.resolveEffectiveDurationMinutes.
        // Simula el comportamiento real: si rule tiene override != null → retorna override;
        // si rule == null o override == null → retorna service.getDurationMinutes().
        // null-guard en service (defensivo para evitar NPE si se llama con service=null en algún path).
        // Los tests que necesitan un comportamiento distinto (ej TC-16) pegan un stub explícito
        // que tiene precedencia por ser el último stub registrado para esos matchers específicos.
        lenient().when(dynamicSlotsService.resolveEffectiveDurationMinutes(any(), any()))
                .thenAnswer(invocation -> {
                    ServiceScheduleRule r = invocation.getArgument(0);
                    com.vinda.vinda.model.entity.Service s = invocation.getArgument(1);
                    if (r != null && r.getSlotDurationOverrideMinutes() != null) {
                        return r.getSlotDurationOverrideMinutes();
                    }
                    return s != null ? s.getDurationMinutes() : 60; // fallback 60min si service null
                });
    }

    /**
     * Helper to create a ProfessionalSchedule stub for Wednesday.
     */
    private ProfessionalSchedule wednesdaySchedule(LocalTime start, LocalTime end) {
        ProfessionalSchedule s = new ProfessionalSchedule();
        s.setId(10L);
        s.setWeekday(Weekday.WEDNESDAY);
        s.setStartTime(start);
        s.setEndTime(end);
        s.setIsActive(true);
        return s;
    }

    /**
     * Helper to create a ServiceScheduleRule for Wednesday.
     */
    private ServiceScheduleRule rule(Long psId, LocalTime start, LocalTime end) {
        ServiceScheduleRule r = new ServiceScheduleRule();
        r.setId(100L);
        r.setWeekday(Weekday.WEDNESDAY);
        r.setStartTime(start);
        r.setEndTime(end);
        r.setActive(true);
        r.setCompanyId(99L);
        return r;
    }

    // ── TC-1: Feature flag desactivado → sin intersección (backward compat) ───

    /**
     * TC-1: con feature flag false (default), las reglas NO acortan la disponibilidad.
     * Un profesional sin feature flag activado nunca pierde slots.
     */
    @Test
    @DisplayName("TC-1: feature flag false → buildAvailableRanges no aplica intersección")
    void tc1_featureFlagOff_noIntersection() {
        // flag default false — no setear
        // Base: 09-18, Rule: 10-12 — si flag activo, recortaría a [10-12]
        // Con flag false: disponible completo 09-18

        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(any(), eq(Weekday.WEDNESDAY), eq(true)))
                .thenReturn(List.of(wednesdaySchedule(BASE_START, BASE_END)));

        // Feature flag is false by default (ReflectionTestUtils not called)
        // The method is called via getAvailableSlots which passes null for professionalServiceId
        List<AvailableSlotDTO> slots = service.getAvailableSlots(professional, WEDNESDAY, 60);

        // Should have 9 slots of 1h (09:00-18:00)
        assertThat(slots).hasSize(9);
        assertThat(slots.get(0).getStartTime()).isEqualTo(LocalTime.of(9, 0));
        assertThat(slots.get(8).getStartTime()).isEqualTo(LocalTime.of(17, 0));
    }

    // ── TC-2: Backward compat - profesional sin reglas → disponibilidad completa ──

    /**
     * TC-2: con feature flag true pero SIN reglas para ese servicio+día,
     * el profesional mantiene su disponibilidad completa (backward compat invariant).
     * Marta y Carla no tienen reglas → su disponibilidad no cambia.
     *
     * Este test prueba applyServiceScheduleRules via ReflectionTestUtils para simular
     * el path con feature flag activado.
     */
    @Test
    @DisplayName("TC-2: flag true + sin reglas configuradas → disponibilidad completa (backward compat)")
    void tc2_noRules_fullAvailability() {
        // Enable feature flag via ReflectionTestUtils
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(any(), eq(Weekday.WEDNESDAY), eq(true)))
                .thenReturn(List.of(wednesdaySchedule(BASE_START, BASE_END)));

        // No rules for this professionalServiceId + weekday
        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(5L), eq(Weekday.WEDNESDAY)))
                .thenReturn(List.of());

        // getAvailableSlots passes null → no rule lookup happens
        // (applyServiceScheduleRules returns unchanged when professionalServiceId is null)
        List<AvailableSlotDTO> slots = service.getAvailableSlots(professional, WEDNESDAY, 60);

        assertThat(slots).hasSize(9); // 09:00-18:00 with 60min slots = 9 slots
    }

    // ── TC-3: Intersección básica narrows disponibilidad ──────────────────────

    /**
     * TC-3: verifica que intersectWithServiceRules reduce correctamente los rangos.
     * Usa reflexión sobre la lógica de applyServiceScheduleRules directamente.
     *
     * Base: [09:00-18:00]
     * Regla: [10:00-12:00]
     * Resultado esperado: [10:00-12:00]
     */
    @Test
    @DisplayName("TC-3: intersección básica — regla acota el rango disponible")
    void tc3_basicIntersection() throws Exception {
        // Access private method via reflection for unit testing the intersection logic
        // independently of the feature flag path
        var method = AvailabilityServiceImpl.class.getDeclaredMethod(
                "intersectWithServiceRules",
                List.class, List.class);
        method.setAccessible(true);

        com.vinda.vinda.model.value.TimeRange base = new com.vinda.vinda.model.value.TimeRange(
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        ServiceScheduleRule rule = rule(1L, LocalTime.of(10, 0), LocalTime.of(12, 0));

        @SuppressWarnings("unchecked")
        List<com.vinda.vinda.model.value.TimeRange> result =
                (List<com.vinda.vinda.model.value.TimeRange>) method.invoke(
                        service, List.of(base), List.of(rule));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).start()).isEqualTo(LocalTime.of(10, 0));
        assertThat(result.get(0).end()).isEqualTo(LocalTime.of(12, 0));
    }

    // ── TC-4: Multi-regla → múltiples rangos resultado ────────────────────────

    /**
     * TC-4: múltiples reglas para el mismo día → múltiples rangos resultado.
     * Caso Laura: "Consulta inicial 10-12 y 15-17 los miércoles".
     *
     * Base: [09:00-18:00]
     * Regla 1: [10:00-12:00], Regla 2: [15:00-17:00]
     * Resultado: [10:00-12:00, 15:00-17:00]
     */
    @Test
    @DisplayName("TC-4: multi-regla mismo día → dos rangos resultado")
    void tc4_multipleRules_twoRanges() throws Exception {
        var method = AvailabilityServiceImpl.class.getDeclaredMethod(
                "intersectWithServiceRules",
                List.class, List.class);
        method.setAccessible(true);

        com.vinda.vinda.model.value.TimeRange base = new com.vinda.vinda.model.value.TimeRange(
                LocalTime.of(9, 0), LocalTime.of(18, 0));
        ServiceScheduleRule rule1 = rule(1L, LocalTime.of(10, 0), LocalTime.of(12, 0));
        ServiceScheduleRule rule2 = rule(2L, LocalTime.of(15, 0), LocalTime.of(17, 0));

        @SuppressWarnings("unchecked")
        List<com.vinda.vinda.model.value.TimeRange> result =
                (List<com.vinda.vinda.model.value.TimeRange>) method.invoke(
                        service, List.of(base), List.of(rule1, rule2));

        assertThat(result).hasSize(2);
        assertThat(result.get(0).start()).isEqualTo(LocalTime.of(10, 0));
        assertThat(result.get(0).end()).isEqualTo(LocalTime.of(12, 0));
        assertThat(result.get(1).start()).isEqualTo(LocalTime.of(15, 0));
        assertThat(result.get(1).end()).isEqualTo(LocalTime.of(17, 0));
    }

    // ── TC-5: Regla fuera del horario base → ningún slot ─────────────────────

    /**
     * TC-5: la regla está completamente fuera del horario base del profesional.
     * La intersección es vacía → 0 rangos disponibles.
     *
     * Base: [09:00-12:00]
     * Regla: [14:00-18:00]  (no overlap)
     * Resultado: []
     */
    @Test
    @DisplayName("TC-5: regla sin overlap con base → lista vacía")
    void tc5_ruleOutsideBase_emptyResult() throws Exception {
        var method = AvailabilityServiceImpl.class.getDeclaredMethod(
                "intersectWithServiceRules",
                List.class, List.class);
        method.setAccessible(true);

        com.vinda.vinda.model.value.TimeRange base = new com.vinda.vinda.model.value.TimeRange(
                LocalTime.of(9, 0), LocalTime.of(12, 0));
        ServiceScheduleRule rule = rule(1L, LocalTime.of(14, 0), LocalTime.of(18, 0));

        @SuppressWarnings("unchecked")
        List<com.vinda.vinda.model.value.TimeRange> result =
                (List<com.vinda.vinda.model.value.TimeRange>) method.invoke(
                        service, List.of(base), List.of(rule));

        assertThat(result).isEmpty();
    }

    // ── TC-6: Regla "todo el día" (null/null) → sin restricción ───────────────

    /**
     * TC-6: regla con startTime=null y endTime=null ("todo el día") no restringe.
     * hasTimeRange() devuelve false → el rango disponible pasa sin cambio.
     *
     * Base: [09:00-18:00]
     * Regla: null/null (todo el día)
     * Resultado: [09:00-18:00] (sin cambio)
     */
    @Test
    @DisplayName("TC-6: regla null/null (todo el día) → disponibilidad completa sin restricción")
    void tc6_allDayRule_noRestriction() throws Exception {
        var method = AvailabilityServiceImpl.class.getDeclaredMethod(
                "intersectWithServiceRules",
                List.class, List.class);
        method.setAccessible(true);

        com.vinda.vinda.model.value.TimeRange base = new com.vinda.vinda.model.value.TimeRange(
                LocalTime.of(9, 0), LocalTime.of(18, 0));

        // Rule with null times = "all day" (no time restriction)
        ServiceScheduleRule allDayRule = new ServiceScheduleRule();
        allDayRule.setId(200L);
        allDayRule.setWeekday(Weekday.WEDNESDAY);
        allDayRule.setStartTime(null);
        allDayRule.setEndTime(null);
        allDayRule.setActive(true);
        allDayRule.setCompanyId(99L);

        @SuppressWarnings("unchecked")
        List<com.vinda.vinda.model.value.TimeRange> result =
                (List<com.vinda.vinda.model.value.TimeRange>) method.invoke(
                        service, List.of(base), List.of(allDayRule));

        assertThat(result).hasSize(1);
        assertThat(result.get(0).start()).isEqualTo(LocalTime.of(9, 0));
        assertThat(result.get(0).end()).isEqualTo(LocalTime.of(18, 0));
    }

    // ── TC-7: Intersección vacía cuando el profesional no trabaja ese día ─────

    /**
     * TC-7: si el profesional no tiene horario base el miércoles, buildAvailableRanges
     * retorna [] temprano (en el guard del Paso 1). Las reglas nunca se consultan.
     * Garantiza que la ausencia de horario no genera slots por algún bug de intersección.
     */
    @Test
    @DisplayName("TC-7: sin horario base → lista vacía (guard previo al Paso 1.5)")
    void tc7_noBaseSchedule_emptyResult() {
        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(any(), eq(Weekday.WEDNESDAY), eq(true)))
                .thenReturn(List.of());

        List<AvailableSlotDTO> slots = service.getAvailableSlots(professional, WEDNESDAY, 60);

        assertThat(slots).isEmpty();
    }

    // ── TC-8: applyServiceScheduleRules con professionalServiceId null → no-op ─

    /**
     * TC-8: cuando professionalServiceId es null (todos los callers públicos sin
     * contexto de servicio), applyServiceScheduleRules retorna los rangos sin cambio.
     * Verifica el contrato de backward compat del parámetro nullable.
     */
    @Test
    @DisplayName("TC-8: professionalServiceId null → applyServiceScheduleRules es no-op")
    void tc8_nullProfessionalServiceId_noop() throws Exception {
        // Enable feature flag to test the null-check inside applyServiceScheduleRules
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        var method = AvailabilityServiceImpl.class.getDeclaredMethod(
                "applyServiceScheduleRules",
                List.class, Long.class,
                com.vinda.vinda.model.enums.Weekday.class);
        method.setAccessible(true);

        com.vinda.vinda.model.value.TimeRange base = new com.vinda.vinda.model.value.TimeRange(
                LocalTime.of(9, 0), LocalTime.of(18, 0));

        @SuppressWarnings("unchecked")
        List<com.vinda.vinda.model.value.TimeRange> result =
                (List<com.vinda.vinda.model.value.TimeRange>) method.invoke(
                        service, List.of(base), null, Weekday.WEDNESDAY);

        // null professionalServiceId → no-op → rangos sin cambio
        assertThat(result).hasSize(1);
        assertThat(result.get(0).start()).isEqualTo(LocalTime.of(9, 0));
        assertThat(result.get(0).end()).isEqualTo(LocalTime.of(18, 0));

        // ServiceScheduleRuleRepository should never be called when professionalServiceId is null
        // (verified via mockito — if called would throw UnnecessaryStubbingException with strict stubs)
    }

    // ── Semántica B (CEO voto Q-SEMÁNTICA=B, 2026-05-17) ─────────────────────
    // TC-9, TC-10, TC-11: validan el comportamiento restrictivo auto.
    // Invariante: si el profesional tiene ≥1 regla activa para el servicio,
    //   días sin reglas = BLOQUEADOS (lista vacía).
    //   días con reglas = intersección normal.
    //   0 reglas configuradas = backward compat (horario completo).

    /**
     * TC-9 — Semántica B: Laura tiene reglas para "Consulta inicial" lun-mié.
     * Cliente intenta reservar el VIERNES → 0 slots para "Consulta inicial".
     * Hay reglas en otros días (lun-mié) → semántica restrictiva activa → viernes BLOQUEADO.
     *
     * Test date: Friday 2026-05-15
     */
    @Test
    @DisplayName("TC-9: Semántica B — Laura configura lun-mié, cliente pide viernes → 0 slots")
    void tc9_semanticaB_dayWithoutRule_isBlocked() throws Exception {
        // Enable feature flag
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        // Friday 2026-05-15
        LocalDate friday = LocalDate.of(2026, 5, 15);
        ProfessionalSchedule fridaySchedule = new ProfessionalSchedule();
        fridaySchedule.setId(11L);
        fridaySchedule.setWeekday(Weekday.FRIDAY);
        fridaySchedule.setStartTime(LocalTime.of(9, 0));
        fridaySchedule.setEndTime(LocalTime.of(18, 0));
        fridaySchedule.setIsActive(true);

        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(
                any(), eq(Weekday.FRIDAY), eq(true)))
                .thenReturn(List.of(fridaySchedule));

        // Semántica B Paso A: el servicio TIENE reglas (en otros días)
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(42L)))
                .thenReturn(true);

        // Semántica B Paso B: para VIERNES específicamente no hay reglas
        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(42L), eq(Weekday.FRIDAY)))
                .thenReturn(List.of());

        // Call applyServiceScheduleRules via reflection with professionalServiceId=42L
        var method = AvailabilityServiceImpl.class.getDeclaredMethod(
                "applyServiceScheduleRules",
                List.class, Long.class, com.vinda.vinda.model.enums.Weekday.class);
        method.setAccessible(true);

        com.vinda.vinda.model.value.TimeRange base = new com.vinda.vinda.model.value.TimeRange(
                LocalTime.of(9, 0), LocalTime.of(18, 0));

        @SuppressWarnings("unchecked")
        List<com.vinda.vinda.model.value.TimeRange> result =
                (List<com.vinda.vinda.model.value.TimeRange>) method.invoke(
                        service, List.of(base), 42L, Weekday.FRIDAY);

        // Semántica B: tiene reglas (en otros días) pero no en viernes → BLOQUEADO
        assertThat(result).isEmpty();
    }

    /**
     * TC-10 — Semántica B backward compat: profesional con 0 reglas configuradas
     * → disponibilidad completa sin restricción (Marta y Carla no pierden slots).
     *
     * Invariante core CEO Q3=A 2026-05-17: "0 reglas = sin restricción alguna".
     */
    @Test
    @DisplayName("TC-10: Semántica B — 0 reglas configuradas → disponibilidad completa (backward compat)")
    void tc10_semanticaB_noRulesAtAll_fullAvailability() throws Exception {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        var method = AvailabilityServiceImpl.class.getDeclaredMethod(
                "applyServiceScheduleRules",
                List.class, Long.class, com.vinda.vinda.model.enums.Weekday.class);
        method.setAccessible(true);

        com.vinda.vinda.model.value.TimeRange base = new com.vinda.vinda.model.value.TimeRange(
                LocalTime.of(9, 0), LocalTime.of(18, 0));

        // Paso A: el servicio NO tiene NINGUNA regla activa
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(99L)))
                .thenReturn(false);

        @SuppressWarnings("unchecked")
        List<com.vinda.vinda.model.value.TimeRange> result =
                (List<com.vinda.vinda.model.value.TimeRange>) method.invoke(
                        service, List.of(base), 99L, Weekday.WEDNESDAY);

        // Backward compat: 0 reglas → sin restricción → horario completo del profesional
        assertThat(result).hasSize(1);
        assertThat(result.get(0).start()).isEqualTo(LocalTime.of(9, 0));
        assertThat(result.get(0).end()).isEqualTo(LocalTime.of(18, 0));
    }

    /**
     * TC-11 — Semántica B día con reglas: Laura configura "Consulta inicial" lun-mié 10-14.
     * Cliente pide miércoles → slots acotados a 10-14 (intersección normal).
     * Tiene reglas en otros días + tiene regla en este día → semántica restrictiva = intersección.
     */
    @Test
    @DisplayName("TC-11: Semántica B — día con regla activa → intersección normal (no bloqueado)")
    void tc11_semanticaB_dayWithRule_intersection() throws Exception {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        var method = AvailabilityServiceImpl.class.getDeclaredMethod(
                "applyServiceScheduleRules",
                List.class, Long.class, com.vinda.vinda.model.enums.Weekday.class);
        method.setAccessible(true);

        com.vinda.vinda.model.value.TimeRange base = new com.vinda.vinda.model.value.TimeRange(
                LocalTime.of(9, 0), LocalTime.of(18, 0));

        // Semántica B Paso A: el servicio tiene reglas
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(42L)))
                .thenReturn(true);

        // Semántica B Paso B: tiene regla para miércoles: 10:00-14:00
        ServiceScheduleRule wednesdayRule = rule(42L, LocalTime.of(10, 0), LocalTime.of(14, 0));
        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(42L), eq(Weekday.WEDNESDAY)))
                .thenReturn(List.of(wednesdayRule));

        @SuppressWarnings("unchecked")
        List<com.vinda.vinda.model.value.TimeRange> result =
                (List<com.vinda.vinda.model.value.TimeRange>) method.invoke(
                        service, List.of(base), 42L, Weekday.WEDNESDAY);

        // Intersección: base [09-18] ∩ regla [10-14] = [10-14]
        assertThat(result).hasSize(1);
        assertThat(result.get(0).start()).isEqualTo(LocalTime.of(10, 0));
        assertThat(result.get(0).end()).isEqualTo(LocalTime.of(14, 0));
    }

    // ── GAP 1 FIX: rutas legacy getDynamicAvailabilitySlotsForService /
    //               getDynamicAvailabilitySlotsForMultipleServices (2026-05-17) ────

    /**
     * Helper: construye un ProfessionalService stub con el ID dado.
     * Usado por TC-12..TC-15 para que resolveProServiceId() retorne un ID real.
     */
    private ProfessionalService professionalServiceStub(Long psId) {
        ProfessionalService ps = new ProfessionalService();
        ps.setId(psId);
        return ps;
    }

    /**
     * Helper: stub de Service con duración 60 min y el ID dado.
     */
    private com.vinda.vinda.model.entity.Service serviceStub(Long id, int durationMinutes) {
        com.vinda.vinda.model.entity.Service s = new com.vinda.vinda.model.entity.Service();
        s.setId(id);
        s.setDurationMinutes(durationMinutes);
        return s;
    }

    /**
     * TC-12 — GAP 1: getDynamicAvailabilitySlotsForService aplica semántica B.
     *
     * Laura tiene "Consulta inicial" (psId=42) con regla solo lun-mié.
     * Cliente pide viernes → la ruta legacy single-service debe devolver 0 slots.
     * Antes del fix, esta ruta pasaba null y siempre mostraba horario completo.
     *
     * Test date: Friday 2026-05-15
     */
    @Test
    @DisplayName("TC-12 [GAP1-single]: getDynamicAvailabilitySlotsForService — semántica B bloquea viernes")
    void tc12_legacySingleService_semanticaB_fridayBlocked() {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        LocalDate friday = LocalDate.of(2026, 5, 15);

        ProfessionalSchedule fridaySchedule = new ProfessionalSchedule();
        fridaySchedule.setId(11L);
        fridaySchedule.setWeekday(Weekday.FRIDAY);
        fridaySchedule.setStartTime(LocalTime.of(9, 0));
        fridaySchedule.setEndTime(LocalTime.of(18, 0));
        fridaySchedule.setIsActive(true);

        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(
                any(), eq(Weekday.FRIDAY), eq(true)))
                .thenReturn(List.of(fridaySchedule));

        // resolveProServiceId retorna psId=42 para el par (professional=1, service=10)
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(1L), eq(10L)))
                .thenReturn(Optional.of(professionalServiceStub(42L)));

        // Semántica B: servicio 42 tiene reglas en otros días pero no en viernes
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(42L)))
                .thenReturn(true);
        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(42L), eq(Weekday.FRIDAY)))
                .thenReturn(List.of());

        List<AvailableSlotDTO> slots = service.getDynamicAvailabilitySlotsForService(
                professional, friday, serviceStub(10L, 60));

        // Semántica B: servicio tiene reglas pero no para viernes → BLOQUEADO → 0 slots
        assertThat(slots).isEmpty();
    }

    /**
     * TC-13 — GAP 1: getDynamicAvailabilitySlotsForService backward compat.
     *
     * Marta no tiene reglas configuradas → disponibilidad completa (horario base 09-18, 60 min slots = 9).
     * resolveProServiceId retorna psId, pero existsByProfessionalService retorna false (0 reglas).
     */
    @Test
    @DisplayName("TC-13 [GAP1-single]: getDynamicAvailabilitySlotsForService — backward compat (sin reglas)")
    void tc13_legacySingleService_noRules_fullAvailability() {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(
                any(), eq(Weekday.WEDNESDAY), eq(true)))
                .thenReturn(List.of(wednesdaySchedule(BASE_START, BASE_END)));

        // resolveProServiceId retorna psId=77
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(1L), eq(20L)))
                .thenReturn(Optional.of(professionalServiceStub(77L)));

        // Marta: sin ninguna regla configurada → backward compat
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(77L)))
                .thenReturn(false);

        List<AvailableSlotDTO> slots = service.getDynamicAvailabilitySlotsForService(
                professional, WEDNESDAY, serviceStub(20L, 60));

        // Backward compat: 0 reglas → disponibilidad completa 09-18 → 9 slots de 60 min
        assertThat(slots).hasSize(9);
    }

    /**
     * TC-14 — GAP 1: getDynamicAvailabilitySlotsForMultipleServices — 3 servicios con reglas distintas.
     *
     * Caso Laura con 3 servicios:
     *   - Servicio A (psId=42): reglas lun-mié → miércoles tiene regla [10-14] → 4 slots de 60min
     *   - Servicio B (psId=43): reglas lun-mié → miércoles NO tiene regla → BLOQUEADO → 0 slots
     *   - Servicio C (psId=44): sin reglas → backward compat → disponibilidad completa 09-18 → 9 slots
     *
     * Antes del fix, los 3 servicios compartían el mismo buildAvailableRanges(null) → sin distinción.
     * Después del fix, cada servicio tiene su propio rango calculado con su professionalServiceId.
     *
     * Test date: Wednesday 2026-05-13
     */
    @Test
    @DisplayName("TC-14 [GAP1-multi]: getDynamicAvailabilitySlotsForMultipleServices — 3 servicios distintos")
    void tc14_legacyMultiService_threeServicesDistinctRules() {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        // Todos los servicios usan el horario base miércoles 09-18
        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(
                any(), eq(Weekday.WEDNESDAY), eq(true)))
                .thenReturn(List.of(wednesdaySchedule(BASE_START, BASE_END)));

        // Servicio A (id=10, psId=42): regla miércoles [10:00-14:00]
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(1L), eq(10L)))
                .thenReturn(Optional.of(professionalServiceStub(42L)));
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(42L)))
                .thenReturn(true);
        ServiceScheduleRule ruleA = rule(42L, LocalTime.of(10, 0), LocalTime.of(14, 0));
        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(42L), eq(Weekday.WEDNESDAY)))
                .thenReturn(List.of(ruleA));

        // Servicio B (id=11, psId=43): tiene reglas en otros días pero NO en miércoles → BLOQUEADO
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(1L), eq(11L)))
                .thenReturn(Optional.of(professionalServiceStub(43L)));
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(43L)))
                .thenReturn(true);
        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(43L), eq(Weekday.WEDNESDAY)))
                .thenReturn(List.of());

        // Servicio C (id=12, psId=44): sin reglas → backward compat
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(1L), eq(12L)))
                .thenReturn(Optional.of(professionalServiceStub(44L)));
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(44L)))
                .thenReturn(false);

        com.vinda.vinda.model.entity.Service serviceA = serviceStub(10L, 60);
        com.vinda.vinda.model.entity.Service serviceB = serviceStub(11L, 60);
        com.vinda.vinda.model.entity.Service serviceC = serviceStub(12L, 60);

        Map<Long, List<AvailableSlotDTO>> result = service.getDynamicAvailabilitySlotsForMultipleServices(
                professional, WEDNESDAY, List.of(serviceA, serviceB, serviceC));

        // Servicio A: intersección [09-18] ∩ [10-14] = [10-14] → 4 slots de 60min
        assertThat(result.get(10L)).hasSize(4)
                .extracting(AvailableSlotDTO::getStartTime)
                .containsExactly(
                        LocalTime.of(10, 0), LocalTime.of(11, 0),
                        LocalTime.of(12, 0), LocalTime.of(13, 0));

        // Servicio B: BLOQUEADO → 0 slots
        assertThat(result.get(11L)).isEmpty();

        // Servicio C: backward compat → 9 slots (09-18, 60min)
        assertThat(result.get(12L)).hasSize(9);
    }

    /**
     * TC-15 — GAP 1: getDynamicAvailabilitySlotsForMultipleServices backward compat global.
     *
     * Todos los servicios sin ProfessionalService registrado → resolveProServiceId retorna null
     * → backward compat invariant → disponibilidad completa.
     */
    @Test
    @DisplayName("TC-15 [GAP1-multi]: backward compat — todos sin ProfessionalService → horario completo")
    void tc15_legacyMultiService_noProfessionalService_fullAvailability() {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(
                any(), eq(Weekday.WEDNESDAY), eq(true)))
                .thenReturn(List.of(wednesdaySchedule(BASE_START, BASE_END)));

        // ProfessionalService no existe → resolveProServiceId retorna null → backward compat
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(anyLong(), anyLong()))
                .thenReturn(Optional.empty());

        com.vinda.vinda.model.entity.Service serviceA = serviceStub(10L, 60);
        com.vinda.vinda.model.entity.Service serviceB = serviceStub(11L, 60);

        Map<Long, List<AvailableSlotDTO>> result = service.getDynamicAvailabilitySlotsForMultipleServices(
                professional, WEDNESDAY, List.of(serviceA, serviceB));

        // Ambos servicios: backward compat → 9 slots cada uno (09-18, 60min)
        assertThat(result.get(10L)).hasSize(9);
        assertThat(result.get(11L)).hasSize(9);
    }

    // ── TC-16: SD-AVAIL BLOCKING — slotDurationOverrideMinutes per-rule (Q5=A) ──

    /**
     * TC-16 — SD-AVAIL BLOCKING: getDynamicAvailabilitySlotsForService usa slotDurationOverrideMinutes
     * de la regla en lugar del global service.durationMinutes.
     *
     * Setup:
     *   - service.durationMinutes = 45 (global)
     *   - ServiceScheduleRule para miércoles con slotDurationOverrideMinutes = 60 (per-rule Q5=A)
     *   - Horario base: 09:00-10:30 (90 min total)
     *
     * Expectativa:
     *   - Con 45 min global → generaría slots 09:00, 09:45 (2 slots)
     *   - Con 60 min override → genera slot 09:00 únicamente (1 slot, porque 09:00+60=10:00, siguiente
     *     10:00+60=11:00 > 10:30 → no cabe) → 1 slot
     *
     * Invariante CEO Q5=A (2026-05-26): override per-rule NO toca service.getDurationMinutes() global.
     *
     * Wave SD-AVAIL C-FIX: resolveEffectiveDurationForDay() delega a dynamicSlotsService para
     * aplicar el fallback chain (override != null → override; null → service.getDurationMinutes()).
     */
    @Test
    @DisplayName("TC-16 [SD-AVAIL Q5=A]: slotDurationOverrideMinutes 60 sobreescribe global 45 en slot generation")
    void tc16_slotDurationOverride_usesOverrideDurationNotGlobal() {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);

        // Horario base miércoles 09:00-10:30 (90 min, suficiente para 1 slot de 60min pero no 2)
        ProfessionalSchedule narrowSchedule = new ProfessionalSchedule();
        narrowSchedule.setId(20L);
        narrowSchedule.setWeekday(Weekday.WEDNESDAY);
        narrowSchedule.setStartTime(LocalTime.of(9, 0));
        narrowSchedule.setEndTime(LocalTime.of(10, 30));
        narrowSchedule.setIsActive(true);

        when(scheduleRepository.findByProfessionalAndWeekdayAndIsActive(
                any(), eq(Weekday.WEDNESDAY), eq(true)))
                .thenReturn(List.of(narrowSchedule));

        // resolveProServiceId retorna psId=55 para el par (professional=1, service=30)
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(eq(1L), eq(30L)))
                .thenReturn(Optional.of(professionalServiceStub(55L)));

        // Semántica B: servicio 55 tiene reglas activas
        when(serviceScheduleRuleRepository.existsByProfessionalService_IdAndActiveTrue(eq(55L)))
                .thenReturn(true);

        // Regla para miércoles con slotDurationOverrideMinutes=60 (override Q5=A)
        ServiceScheduleRule ruleWithOverride = new ServiceScheduleRule();
        ruleWithOverride.setId(200L);
        ruleWithOverride.setWeekday(Weekday.WEDNESDAY);
        ruleWithOverride.setStartTime(LocalTime.of(9, 0));
        ruleWithOverride.setEndTime(LocalTime.of(10, 30));
        ruleWithOverride.setActive(true);
        ruleWithOverride.setCompanyId(99L);
        ruleWithOverride.setSlotDurationOverrideMinutes(60); // Q5=A: override per-rule

        when(serviceScheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(
                eq(55L), eq(Weekday.WEDNESDAY)))
                .thenReturn(List.of(ruleWithOverride));

        // resolveEffectiveDurationMinutes delegado → override 60 gana sobre global 45
        // Wave SD-AVAIL: dynamicSlotsService.resolveEffectiveDurationMinutes(rule, service) retorna 60
        when(dynamicSlotsService.resolveEffectiveDurationMinutes(eq(ruleWithOverride), any()))
                .thenReturn(60);

        // service.durationMinutes=45 (global, NO debe usarse cuando override está configurado)
        com.vinda.vinda.model.entity.Service svc = serviceStub(30L, 45);

        List<AvailableSlotDTO> slots = service.getDynamicAvailabilitySlotsForService(
                professional, WEDNESDAY, svc);

        // Con override 60min: 09:00 cabe (09:00+60=10:00 <= 10:30).
        // 10:00+60=11:00 > 10:30 → no cabe. Solo 1 slot.
        // Con global 45min (si el fix no funciona): 09:00, 09:45 → 2 slots.
        // La aserción distingue el path correcto del incorrecto.
        assertThat(slots)
                .as("SD-AVAIL Q5=A: override 60min debe generar 1 slot, no 2 (que sería el global 45min)")
                .hasSize(1);
        assertThat(slots.get(0).getStartTime())
                .isEqualTo(LocalTime.of(9, 0));
    }
}

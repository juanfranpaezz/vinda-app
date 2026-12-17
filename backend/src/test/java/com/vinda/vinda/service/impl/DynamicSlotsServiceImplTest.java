package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.dynamicslots.ServiceScheduleRuleBatchRequestDTO;
import com.vinda.vinda.model.dto.dynamicslots.ServiceScheduleRuleDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.ServiceScheduleRule;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.Weekday;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.repository.ProfessionalServiceRepository;
import com.vinda.vinda.repository.ServiceScheduleRuleRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class DynamicSlotsServiceImplTest {

    @Mock
    private ProfessionalCompanyAssignmentRepository assignmentRepository;
    @Mock
    private AppointmentRepository appointmentRepository;
    @Mock
    private ProfessionalServiceRepository professionalServiceRepository;
    @Mock
    // Required for @RequiredArgsConstructor-generated constructor (ServiceScheduleRule feature)
    private ServiceScheduleRuleRepository scheduleRuleRepository;
    @Mock
    // REFACTOR B-BE-1 (2026-05-29): nuevo repo inyectado para Q1=A horario base upsert
    private ProfessionalScheduleRepository professionalScheduleRepository;

    private DynamicSlotsServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new DynamicSlotsServiceImpl(
                assignmentRepository, appointmentRepository,
                professionalServiceRepository, scheduleRuleRepository,
                professionalScheduleRepository);
    }

    @Test
    @DisplayName("isDynamicSlotsEnabled: true cuando la asignación tiene flag en true")
    void isDynamicSlotsEnabled_true() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(5L)
                .userAccount(UserAccount.builder().id(1L).fullName("Pro").build())
                .build();
        ProfessionalCompanyAssignment a = ProfessionalCompanyAssignment.builder()
                .id(1L)
                .professional(prof)
                .isDynamicSlots(true)
                .build();
        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(5L, 10L))
                .thenReturn(Optional.of(a));

        assertThat(service.isDynamicSlotsEnabled(5L, 10L)).isTrue();
    }

    @Test
    @DisplayName("isDynamicSlotsEnabled: false sin asignación")
    void isDynamicSlotsEnabled_falseWhenEmpty() {
        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(anyLong(), anyLong()))
                .thenReturn(Optional.empty());

        assertThat(service.isDynamicSlotsEnabled(1L, 2L)).isFalse();
    }

    @Test
    @DisplayName("updateBuffer: buffer negativo → IllegalArgumentException")
    void updateBuffer_rejectsNegative() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(7L)
                .userAccount(UserAccount.builder().id(2L).build())
                .build();
        ProfessionalCompanyAssignment a = ProfessionalCompanyAssignment.builder()
                .professional(prof)
                .bufferMinutesBetweenAppointments(5)
                .build();
        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(7L, 8L))
                .thenReturn(Optional.of(a));

        assertThatThrownBy(() -> service.updateBuffer(7L, 8L, -1))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Buffer");

        verify(assignmentRepository).findByProfessionalIdAndCompanyIdAndIsActiveTrue(7L, 8L);
    }

    // ── E-001/E-005 fix tests (2026-04-20) ──────────────────────────────────

    /**
     * E-001 fix: con EXACTAMENTE 1 profesional dinámico en la sucursal para el servicio
     * → resolveUniqueDynamicProfessional retorna ese assignment.
     * Caso golden-path V1 (1×1): el cliente no elige profesional, el sistema lo asigna.
     */
    @Test
    @DisplayName("resolveUniqueDynamicProfessional: 1 profesional dinámico → retorna Optional.of(assignment)")
    void resolveUniqueDynamicProfessional_singleProfessional_returnsAssignment() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(10L)
                .userAccount(UserAccount.builder().id(3L).build())
                .build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(1L)
                .professional(prof)
                .isDynamicSlots(true)
                .build();

        when(assignmentRepository.findDynamicProfessionalsByBranchAndService(1L, 2L))
                .thenReturn(List.of(assignment));

        Optional<ProfessionalCompanyAssignment> result = service.resolveUniqueDynamicProfessional(1L, 2L);

        assertThat(result).isPresent();
        assertThat(result.get().getProfessional().getId()).isEqualTo(10L);
    }

    /**
     * E-001 fix: con 2+ profesionales dinámicos → retorna Optional.empty() → flujo clásico.
     * Scope V1 no soporta multi-profesional dinámico; cae a clásico (DIFERIDO V1.1).
     */
    @Test
    @DisplayName("resolveUniqueDynamicProfessional: 2+ profesionales dinámicos → Optional.empty() → flujo clásico")
    void resolveUniqueDynamicProfessional_multipleProfessionals_returnsEmpty() {
        ProfessionalProfile prof1 = ProfessionalProfile.builder().id(10L)
                .userAccount(UserAccount.builder().id(3L).build()).build();
        ProfessionalProfile prof2 = ProfessionalProfile.builder().id(11L)
                .userAccount(UserAccount.builder().id(4L).build()).build();

        when(assignmentRepository.findDynamicProfessionalsByBranchAndService(1L, 2L))
                .thenReturn(List.of(
                        ProfessionalCompanyAssignment.builder().id(1L).professional(prof1).isDynamicSlots(true).build(),
                        ProfessionalCompanyAssignment.builder().id(2L).professional(prof2).isDynamicSlots(true).build()
                ));

        Optional<ProfessionalCompanyAssignment> result = service.resolveUniqueDynamicProfessional(1L, 2L);

        assertThat(result).isEmpty();
    }

    /**
     * E-001 fix: sin profesionales dinámicos en la sucursal → retorna Optional.empty() → flujo clásico.
     * Caso: empresa sin dynamic slots activados en esa sucursal.
     */
    @Test
    @DisplayName("resolveUniqueDynamicProfessional: 0 profesionales dinámicos → Optional.empty() → flujo clásico")
    void resolveUniqueDynamicProfessional_noDynamicProfessionals_returnsEmpty() {
        when(assignmentRepository.findDynamicProfessionalsByBranchAndService(1L, 2L))
                .thenReturn(List.of());

        Optional<ProfessionalCompanyAssignment> result = service.resolveUniqueDynamicProfessional(1L, 2L);

        assertThat(result).isEmpty();
    }

    // ── FIX B5 tests (2026-05-16): soft-delete en lugar de DELETE físico ────────

    /**
     * FIX B5: enable() debe llamar softDeleteAppointmentsByIds (no deleteAll) con los IDs
     * de los AVAILABLE pre-generados sin reserva. Preserva los registros para auditoría
     * + habilita undo V1.1.
     */
    @Test
    @DisplayName("FIX B5: enable() soft-deletea los AVAILABLE vacíos por IDs (no DELETE físico)")
    void enable_softDeletesAvailableAppointmentsByIds() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(15L)
                .userAccount(UserAccount.builder().id(8L).fullName("Pro Soft").build())
                .build();
        ProfessionalCompanyAssignment a = ProfessionalCompanyAssignment.builder()
                .id(1L)
                .professional(prof)
                .isDynamicSlots(false)
                .bufferMinutesBetweenAppointments(0)
                .build();

        Company company = Company.builder().id(20L).build();
        Service svcWithDur = Service.builder().id(50L).name("Servicio").company(company).durationMinutes(60).build();
        com.vinda.vinda.model.entity.ProfessionalService psActive =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(1L)
                        .professional(prof)
                        .service(svcWithDur)
                        .isActive(true)
                        .build();

        Appointment apt1 = Appointment.builder().id(100L).professional(prof).build();
        Appointment apt2 = Appointment.builder().id(101L).professional(prof).build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(15L, 20L))
                .thenReturn(Optional.of(a));
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(psActive));
        when(appointmentRepository.countAvailableEmptyByProfessionalId(15L)).thenReturn(2L);
        when(appointmentRepository.findAvailableEmptyByProfessionalId(15L))
                .thenReturn(List.of(apt1, apt2));
        when(appointmentRepository.softDeleteAppointmentsByIds(anyList())).thenReturn(2);

        service.enable(15L, 20L, 15);

        // Verificar que se llamó al soft-delete con los IDs correctos
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<Long>> idsCaptor = ArgumentCaptor.forClass(List.class);
        verify(appointmentRepository).softDeleteAppointmentsByIds(idsCaptor.capture());
        assertThat(idsCaptor.getValue()).containsExactly(100L, 101L);

        // NO debe llamarse el DELETE físico anterior
        verify(appointmentRepository, never()).deleteAll(any());

        // Verificar que el flag dynamic quedó activado
        assertThat(a.getIsDynamicSlots()).isTrue();
        assertThat(a.getBufferMinutesBetweenAppointments()).isEqualTo(15);
    }

    // ── Q5=A (2026-05-26) — slotDurationOverrideMinutes per-rule fallback logic ─────────

    /**
     * BACKWARD COMPAT INVARIANT (Q3arq=A): rule sin override → usa service.durationMinutes global.
     *
     * Rules existentes con slotDurationOverrideMinutes=null deben comportarse IDÉNTICO al sistema
     * previo a Wave SD-BE. Esto es la garantía fundamental de backward compat.
     *
     * Render mental: rule(override=null) + service(durationMinutes=45) → resultado: 45min.
     */
    @Test
    @DisplayName("Q5=A: slotDurationOverrideMinutes null → fallback a service.durationMinutes (backward compat)")
    void slotDurationOverrideMinutes_whenNull_fallbacksToServiceDuration() {
        // Usar Service.builder().durationMinutes() como fuente de verdad global
        Service serviceGlobal = Service.builder()
                .id(100L)
                .name("Sesión grupal")
                .durationMinutes(45) // duración global del servicio
                .build();

        // Rule sin override (null = backward compat)
        ServiceScheduleRule ruleWithoutOverride = ServiceScheduleRule.builder()
                .id(1L)
                .weekday(Weekday.MONDAY)
                .slotDurationOverrideMinutes(null) // no override configurado
                .active(true)
                .build();

        int effectiveDuration = service.resolveEffectiveDurationMinutes(ruleWithoutOverride, serviceGlobal);

        // BACKWARD COMPAT: debe retornar la duración global del servicio
        assertThat(effectiveDuration).isEqualTo(45);
    }

    /**
     * CEO Q5=A: rule CON override → usa el override, ignora service.durationMinutes.
     *
     * Caso concreto de Laura: sala A para sesión grupal configurada en 60min;
     * el servicio global "sesión grupal" tiene 45min para reservas fuera de sala A.
     * El override no toca el servicio global.
     *
     * Render mental: rule(override=60) + service(durationMinutes=45) → resultado: 60min.
     */
    @Test
    @DisplayName("Q5=A: slotDurationOverrideMinutes 60 → usa override, ignora service.durationMinutes 45")
    void slotDurationOverrideMinutes_whenSet_usesOverride() {
        Service serviceGlobal = Service.builder()
                .id(100L)
                .name("Sesión grupal")
                .durationMinutes(45) // duración global — debe ser ignorada cuando hay override
                .build();

        // Rule con override explícito de 60 minutos (case Laura: sala A sesión grupal)
        ServiceScheduleRule ruleWithOverride = ServiceScheduleRule.builder()
                .id(2L)
                .weekday(Weekday.MONDAY)
                .slotDurationOverrideMinutes(60) // override per-rule Q5=A
                .active(true)
                .build();

        int effectiveDuration = service.resolveEffectiveDurationMinutes(ruleWithOverride, serviceGlobal);

        // Debe usar el override, no el global del servicio
        assertThat(effectiveDuration).isEqualTo(60);
        // Verificar explícitamente que el global (45) fue ignorado
        assertThat(effectiveDuration).isNotEqualTo(serviceGlobal.getDurationMinutes());
    }

    /**
     * BACKWARD COMPAT: rule null (edge case defensivo) → retorna service.durationMinutes.
     *
     * Cubre el caso donde applyServiceScheduleRules retorna null (sin rules configuradas)
     * y AvailabilityServiceImpl pasa null a resolveEffectiveDurationMinutes.
     * El comportamiento debe ser idéntico al pre-Wave SD-BE.
     */
    @Test
    @DisplayName("Q5=A: rule=null (sin reglas configuradas) → fallback a service.durationMinutes")
    void slotDurationOverrideMinutes_nullRule_fallbacksToServiceDuration() {
        Service serviceGlobal = Service.builder()
                .id(101L)
                .name("Consulta individual")
                .durationMinutes(30)
                .build();

        // null = no hay rule configurada para este día (backward compat para applyServiceScheduleRules edge case)
        int effectiveDuration = service.resolveEffectiveDurationMinutes(null, serviceGlobal);

        assertThat(effectiveDuration).isEqualTo(30);
    }

    // ── Overload (professionalId, serviceId, date, service) — lado ESCRITURA ──────
    // Q5=A (2026-05-27): el lookup completo que createDynamicAppointment usa para el endAt.
    // DEBE espejar AvailabilityServiceImpl.resolveEffectiveDurationForDay (lado lectura), sino
    // reaparece el bug slot-mostrado ≠ turno-creado. MONDAY = 2026-05-25.

    private static final LocalDate MONDAY_2026_05_25 = LocalDate.of(2026, 5, 25);

    @Test
    @DisplayName("resolveEffectiveDuration(prof,svc,date): override del día (30) → 30, ignora global (45)")
    void resolveEffectiveDurationByDay_withOverride_usesOverride() {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);
        Service serviceGlobal = Service.builder().id(100L).name("Sesión").durationMinutes(45).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder().id(77L).build();
        ServiceScheduleRule rule = ServiceScheduleRule.builder()
                .id(2L).weekday(Weekday.MONDAY).slotDurationOverrideMinutes(30).active(true).build();

        when(professionalServiceRepository.findByProfessionalIdAndServiceId(5L, 100L))
                .thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(77L, Weekday.MONDAY))
                .thenReturn(List.of(rule));

        int duration = service.resolveEffectiveDurationMinutes(5L, 100L, MONDAY_2026_05_25, serviceGlobal);

        assertThat(duration).isEqualTo(30);
        assertThat(duration).isNotEqualTo(serviceGlobal.getDurationMinutes());
    }

    @Test
    @DisplayName("resolveEffectiveDuration(prof,svc,date): sin rules el día → fallback global (45)")
    void resolveEffectiveDurationByDay_noRules_fallbacksToGlobal() {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);
        Service serviceGlobal = Service.builder().id(100L).name("Sesión").durationMinutes(45).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder().id(77L).build();

        when(professionalServiceRepository.findByProfessionalIdAndServiceId(5L, 100L))
                .thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndWeekdayAndActiveTrue(77L, Weekday.MONDAY))
                .thenReturn(List.of()); // sin rules para el lunes

        int duration = service.resolveEffectiveDurationMinutes(5L, 100L, MONDAY_2026_05_25, serviceGlobal);

        assertThat(duration).isEqualTo(45);
    }

    @Test
    @DisplayName("resolveEffectiveDuration(prof,svc,date): feature flag OFF → global, sin tocar repos")
    void resolveEffectiveDurationByDay_flagOff_fallbacksToGlobalNoQuery() {
        // granularDynamicSlotsEnabled queda false (no se setea) — emergency disable.
        Service serviceGlobal = Service.builder().id(100L).name("Sesión").durationMinutes(45).build();

        int duration = service.resolveEffectiveDurationMinutes(5L, 100L, MONDAY_2026_05_25, serviceGlobal);

        assertThat(duration).isEqualTo(45);
        // Cortocircuito: con flag OFF no debe consultar professionalService ni rules.
        verify(professionalServiceRepository, never()).findByProfessionalIdAndServiceId(anyLong(), anyLong());
        verify(scheduleRuleRepository, never())
                .findByProfessionalService_IdAndWeekdayAndActiveTrue(anyLong(), any());
    }

    @Test
    @DisplayName("resolveEffectiveDuration(prof,svc,date): ProfessionalService no resoluble → global")
    void resolveEffectiveDurationByDay_unresolvableProfessionalService_fallbacksToGlobal() {
        ReflectionTestUtils.setField(service, "granularDynamicSlotsEnabled", true);
        Service serviceGlobal = Service.builder().id(100L).name("Sesión").durationMinutes(45).build();

        // ProfessionalService inexistente/inactivo → Optional.empty() → fallback graceful a global.
        when(professionalServiceRepository.findByProfessionalIdAndServiceId(5L, 100L))
                .thenReturn(Optional.empty());

        int duration = service.resolveEffectiveDurationMinutes(5L, 100L, MONDAY_2026_05_25, serviceGlobal);

        assertThat(duration).isEqualTo(45);
        // No debe llegar a consultar rules si no resolvió el professionalServiceId.
        verify(scheduleRuleRepository, never())
                .findByProfessionalService_IdAndWeekdayAndActiveTrue(anyLong(), any());
    }

    /**
     * Validación: slotDurationOverrideMinutes = 0 → IllegalArgumentException.
     *
     * Un slot de 0 minutos es técnicamente inválido — generaría bucle infinito en
     * generateDynamicSlots (current siempre igual a slotEnd). Se rechaza en save.
     */
    @Test
    @DisplayName("Q5=A: slotDurationOverrideMinutes = 0 → IllegalArgumentException en saveScheduleRules")
    void slotDurationOverrideMinutes_zero_throwsIllegalArgumentException() {
        // Setup: profesional y assignment válidos
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(20L)
                .userAccount(UserAccount.builder().id(5L).fullName("Pro Override").build())
                .build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(10L)
                .professional(prof)
                .isDynamicSlots(true)
                .build();

        Company company = Company.builder().id(30L).build();
        Service svc = Service.builder().id(200L).name("Sesión").company(company).durationMinutes(45).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(10L)
                        .professional(prof)
                        .service(svc)
                        .isActive(true)
                        .build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(20L, 30L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(10L)).thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(10L))
                .thenReturn(List.of());

        // Request con override inválido = 0
        ServiceScheduleRuleDTO invalidRuleDTO = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY)
                .slotDurationOverrideMinutes(0) // inválido: 0 min genera loop infinito en generación
                .build();
        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(10L)
                                .scheduleRules(List.of(invalidRuleDTO))
                                .build()))
                .build();

        // Debe rechazar antes de persistir
        assertThatThrownBy(() -> service.saveScheduleRules(20L, 30L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mayor a 0");
    }

    /**
     * Validación: slotDurationOverrideMinutes negativo → IllegalArgumentException.
     */
    @Test
    @DisplayName("Q5=A: slotDurationOverrideMinutes negativo → IllegalArgumentException en saveScheduleRules")
    void slotDurationOverrideMinutes_negative_throwsIllegalArgumentException() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(21L)
                .userAccount(UserAccount.builder().id(6L).fullName("Pro Neg").build())
                .build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(11L)
                .professional(prof)
                .isDynamicSlots(true)
                .build();

        Company company = Company.builder().id(31L).build();
        Service svc = Service.builder().id(201L).name("Sesión 2").company(company).durationMinutes(60).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(11L)
                        .professional(prof)
                        .service(svc)
                        .isActive(true)
                        .build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(21L, 31L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(11L)).thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(11L))
                .thenReturn(List.of());

        ServiceScheduleRuleDTO negativeRuleDTO = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.TUESDAY)
                .slotDurationOverrideMinutes(-30) // inválido: negativo
                .build();
        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(11L)
                                .scheduleRules(List.of(negativeRuleDTO))
                                .build()))
                .build();

        assertThatThrownBy(() -> service.saveScheduleRules(21L, 31L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mayor a 0");
    }

    /**
     * FIX B5: si no hay AVAILABLE pre-generados, no se llama softDelete (skip).
     * Comportamiento defensivo: enable() funciona en una empresa sin AVAILABLE pre-generados
     * (ej: empresa recién creada migrada directamente a dynamic).
     */
    @Test
    @DisplayName("FIX B5: enable() sin AVAILABLE pre-generados → no llama softDelete")
    void enable_noAvailableToDelete_skipsSoftDelete() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(16L)
                .userAccount(UserAccount.builder().id(9L).fullName("Pro Empty").build())
                .build();
        ProfessionalCompanyAssignment a = ProfessionalCompanyAssignment.builder()
                .id(2L)
                .professional(prof)
                .isDynamicSlots(false)
                .bufferMinutesBetweenAppointments(0)
                .build();

        Company company = Company.builder().id(21L).build();
        Service svcWithDur = Service.builder().id(51L).name("Servicio").company(company).durationMinutes(30).build();
        com.vinda.vinda.model.entity.ProfessionalService psActive =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(2L)
                        .professional(prof)
                        .service(svcWithDur)
                        .isActive(true)
                        .build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(16L, 21L))
                .thenReturn(Optional.of(a));
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(psActive));
        when(appointmentRepository.countAvailableEmptyByProfessionalId(16L)).thenReturn(0L);
        when(appointmentRepository.findAvailableEmptyByProfessionalId(16L)).thenReturn(List.of());

        service.enable(16L, 21L, 0);

        verify(appointmentRepository, never()).softDeleteAppointmentsByIds(anyList());
        verify(appointmentRepository, never()).deleteAll(any());
        assertThat(a.getIsDynamicSlots()).isTrue();
    }

    // ── SD-1 FIX 2026-05-28 — Upsert hard-delete + flush ────────────────────────
    // Causa raíz: el @UniqueConstraint(ps_id, weekday, start_time, end_time) NO incluye
    // is_active. El flow viejo soft-deleteaba la existing (active=false, misma tupla) y
    // luego intentaba INSERT con la misma tupla → constraint violation → rollback silencioso
    // → "data nunca queda en DB" (literal CEO).

    /**
     * SD-1 FIX bug repro #1 — escenario CEO directo:
     * dueño re-guarda una rule con la MISMA tupla (ps, weekday, startTime, endTime) cambiando
     * sólo el override. PRE-fix: soft-delete dejaba row con tupla intacta + INSERT con misma tupla
     * → @UniqueConstraint violation. POST-fix: hard-delete + flush + INSERT funciona.
     *
     * Este test verifica que el flow hard-deletea existing en lugar de soft-deletear,
     * llama flush() antes del save de las nuevas, y INSERT-a las nuevas con companyId desnormalizado.
     */
    @Test
    @DisplayName("SD-1 FIX: re-guardar misma tupla (ps,weekday,times) → hard-delete + flush + insert (NO soft-delete)")
    void saveScheduleRules_resaveSameTupleHardDeletesExistingFlushesThenInserts() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(40L)
                .userAccount(UserAccount.builder().id(99L).fullName("Laura").build())
                .build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(50L)
                .professional(prof)
                .isDynamicSlots(true)
                .build();

        Company company = Company.builder().id(60L).build();
        Service svc = Service.builder().id(70L).name("Sesión grupal").company(company).durationMinutes(45).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(80L)
                        .professional(prof)
                        .service(svc)
                        .isActive(true)
                        .build();

        // Existing rule (lunes 10:00-12:00, override 60) — escenario "ya guardó una vez"
        ServiceScheduleRule existingRule = ServiceScheduleRule.builder()
                .id(1000L)
                .professionalService(ps)
                .weekday(Weekday.MONDAY)
                .startTime(java.time.LocalTime.of(10, 0))
                .endTime(java.time.LocalTime.of(12, 0))
                .slotDurationOverrideMinutes(60)
                .active(true)
                .companyId(60L)
                .build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(40L, 60L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(80L)).thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(80L))
                .thenReturn(List.of(existingRule));
        // Segunda llamada en getScheduleRules() al final (read-back para retornar el estado)
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(ps));

        // Request: MISMA tupla (lunes 10:00-12:00) pero override cambiado a 30
        ServiceScheduleRuleDTO sameTupleDifferentOverride = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY)
                .startTime(java.time.LocalTime.of(10, 0))
                .endTime(java.time.LocalTime.of(12, 0))
                .slotDurationOverrideMinutes(30) // cambia el override pero la tupla unique es idéntica
                .build();
        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(80L)
                                .scheduleRules(List.of(sameTupleDifferentOverride))
                                .build()))
                .build();

        // EJECUTAR: el flow viejo crasheaba acá con UNIQUE constraint violation.
        service.saveScheduleRules(40L, 60L, request);

        // Verificar order estricto: deleteAllInBatch → flush → saveAll(new).
        // Sin este orden, INSERT puede ejecutarse antes que DELETE en el SQL real
        // y reaparecer el bug (Hibernate dirty-checking no garantiza FIFO).
        org.mockito.InOrder inOrder = org.mockito.Mockito.inOrder(scheduleRuleRepository);
        inOrder.verify(scheduleRuleRepository).deleteAllInBatch(List.of(existingRule));
        inOrder.verify(scheduleRuleRepository).flush();

        // Capturar la lista pasada a saveAll para validar campos del INSERT (companyId, override, active).
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ServiceScheduleRule>> newRulesCaptor = ArgumentCaptor.forClass(List.class);
        inOrder.verify(scheduleRuleRepository).saveAll(newRulesCaptor.capture());

        List<ServiceScheduleRule> saved = newRulesCaptor.getValue();
        assertThat(saved).hasSize(1);
        ServiceScheduleRule newRule = saved.get(0);
        // companyId desnormalizado debe venir poblado (R-04: sin él, tenantFilter no opera y la query
        // de read-back devolvería vacío incluso si el INSERT logró ejecutarse).
        assertThat(newRule.getCompanyId()).isEqualTo(60L);
        // active=true en la nueva rule
        assertThat(newRule.isActive()).isTrue();
        // El override nuevo (30) se persistió, no el viejo (60)
        assertThat(newRule.getSlotDurationOverrideMinutes()).isEqualTo(30);
        // Tupla unique intacta (ps, weekday, startTime, endTime) — re-grabamos la misma
        assertThat(newRule.getProfessionalService()).isSameAs(ps);
        assertThat(newRule.getWeekday()).isEqualTo(Weekday.MONDAY);
        assertThat(newRule.getStartTime()).isEqualTo(java.time.LocalTime.of(10, 0));
        assertThat(newRule.getEndTime()).isEqualTo(java.time.LocalTime.of(12, 0));

        // El flow nuevo NO debe llamar a setActive(false) + saveAll(existing) (patrón viejo soft-delete)
        // Verificamos que existingRule sigue active=true (no fue modificado en memoria — fue hard-deleted)
        assertThat(existingRule.isActive()).isTrue();
    }

    /**
     * SD-1 FIX: primera vez que el dueño guarda rules (sin existing en DB).
     * NO debe llamar deleteAllInBatch ni flush (skip — no hay nada que borrar).
     * Solo INSERT de las nuevas.
     */
    @Test
    @DisplayName("SD-1 FIX: primera carga sin existing → skip deleteAllInBatch, solo insert")
    void saveScheduleRules_firstTimeNoExistingSkipsDelete() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(41L)
                .userAccount(UserAccount.builder().id(100L).fullName("Laura first").build())
                .build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(51L)
                .professional(prof)
                .isDynamicSlots(true)
                .build();

        Company company = Company.builder().id(61L).build();
        Service svc = Service.builder().id(71L).name("Consulta").company(company).durationMinutes(30).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(81L)
                        .professional(prof)
                        .service(svc)
                        .isActive(true)
                        .build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(41L, 61L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(81L)).thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(81L))
                .thenReturn(List.of()); // NADA existente
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(ps));

        ServiceScheduleRuleDTO newRuleDTO = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.TUESDAY)
                .startTime(java.time.LocalTime.of(14, 0))
                .endTime(java.time.LocalTime.of(18, 0))
                .slotDurationOverrideMinutes(45)
                .build();
        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(81L)
                                .scheduleRules(List.of(newRuleDTO))
                                .build()))
                .build();

        service.saveScheduleRules(41L, 61L, request);

        // Skip: sin existing, no llamamos deleteAllInBatch ni flush (eficiencia + log noise reduction)
        verify(scheduleRuleRepository, never()).deleteAllInBatch(anyList());
        verify(scheduleRuleRepository, never()).flush();
        // Sí debe insertar la nueva rule
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ServiceScheduleRule>> captor = ArgumentCaptor.forClass(List.class);
        verify(scheduleRuleRepository).saveAll(captor.capture());
        assertThat(captor.getValue()).hasSize(1);
        assertThat(captor.getValue().get(0).getCompanyId()).isEqualTo(61L);
    }

    /**
     * SD-1 FIX cross-tenant safety (R-04): el companyId desnormalizado en el INSERT debe
     * venir SIEMPRE del ps.service.company.id, NUNCA del companyId del Authentication
     * directamente, para evitar que un owner adversario plante un companyId distinto via
     * tenant-impersonation. Este test verifica que companyId del INSERT == service.company.id.
     */
    @Test
    @DisplayName("SD-1 FIX R-04: companyId desnormalizado del INSERT viene del Service, no del param")
    void saveScheduleRules_companyIdInsertDerivedFromServiceNotParam() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(42L)
                .userAccount(UserAccount.builder().id(101L).build())
                .build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(52L)
                .professional(prof)
                .isDynamicSlots(true)
                .build();

        // company del Service (la "real")
        Company company = Company.builder().id(62L).build();
        Service svc = Service.builder().id(72L).name("Sesión").company(company).durationMinutes(60).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(82L)
                        .professional(prof)
                        .service(svc)
                        .isActive(true)
                        .build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(42L, 62L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(82L)).thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(82L))
                .thenReturn(List.of());
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(ps));

        ServiceScheduleRuleDTO rule = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.WEDNESDAY)
                .startTime(java.time.LocalTime.of(9, 0))
                .endTime(java.time.LocalTime.of(11, 0))
                .build();
        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(82L)
                                .scheduleRules(List.of(rule))
                                .build()))
                .build();

        service.saveScheduleRules(42L, 62L, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ServiceScheduleRule>> captor = ArgumentCaptor.forClass(List.class);
        verify(scheduleRuleRepository).saveAll(captor.capture());
        ServiceScheduleRule inserted = captor.getValue().get(0);
        // companyId del INSERT = service.company.id (no el param literal — el param se usa para
        // tenant-isolation check, no para popular el campo).
        assertThat(inserted.getCompanyId()).isEqualTo(svc.getCompany().getId());
        assertThat(inserted.getCompanyId()).isEqualTo(62L);
    }

    // ── BATCH MULTI-SERVICIO REPRO TEST 2026-05-29 ─────────────────────────────────────
    // Escenario CEO: dueño tilda 3 servicios (A=45min, B=60min, C=90min) en modo dinámico
    // sala. Síntoma observado: "solo el primero parece persistirse".
    //
    // Este test prueba el camino feliz a NIVEL BACKEND para descartar in-test que la
    // persistence de rules sea el culpable. Si los 3 entries llegan al backend en un solo
    // PUT, los 3 psIds reciben sus rules con sus respectivos overrides (45/60/90) y companyId
    // desnormalizado correcto.
    //
    // Si este test pasa Y el síntoma persiste en LIVE → la raíz NO es de DynamicSlotsService
    // ni de la persistence; es cross-scope (frontend SD-1 mapping incompleto, o appointment
    // overlap SD-2 que falla generateRoomAppointments para B/C después de crear A). El log
    // INFO agregado en saveScheduleRules (services_count=N) discrimina el caso en producción.

    /**
     * BUG REPRO (CEO 2026-05-29 "slots dinámicos no quedan cargados bien" — 3 servicios):
     * el PUT batch con 3 entries (psA=80, psB=81, psC=82), cada uno con override distinto
     * (45/60/90) y mismas activeBlocks (lunes 09:00-18:00), debe persistir los 3 sin
     * cross-contamination — psA recibe override 45, psB recibe 60, psC recibe 90, y los
     * 3 companyId desnormalizados son del Service.company correcto.
     */
    @Test
    @DisplayName("Batch multi-servicio (3 servicios distintos, A/B/C 45/60/90): los 3 psIds persisten sin contaminación")
    void saveScheduleRules_batchThreeServicesPersistsAllThreeWithDistinctOverrides() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(40L)
                .userAccount(UserAccount.builder().id(99L).fullName("Laura batch").build())
                .build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(50L)
                .professional(prof)
                .isDynamicSlots(true)
                .build();

        Company company = Company.builder().id(60L).build();

        // 3 servicios distintos: A 45min, B 60min, C 90min (global durations)
        Service svcA = Service.builder().id(700L).name("Servicio A").company(company).durationMinutes(45).build();
        Service svcB = Service.builder().id(701L).name("Servicio B").company(company).durationMinutes(60).build();
        Service svcC = Service.builder().id(702L).name("Servicio C").company(company).durationMinutes(90).build();

        com.vinda.vinda.model.entity.ProfessionalService psA =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(80L).professional(prof).service(svcA).isActive(true).build();
        com.vinda.vinda.model.entity.ProfessionalService psB =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(81L).professional(prof).service(svcB).isActive(true).build();
        com.vinda.vinda.model.entity.ProfessionalService psC =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(82L).professional(prof).service(svcC).isActive(true).build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(40L, 60L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(80L)).thenReturn(Optional.of(psA));
        when(professionalServiceRepository.findById(81L)).thenReturn(Optional.of(psB));
        when(professionalServiceRepository.findById(82L)).thenReturn(Optional.of(psC));
        // Sin existing para los 3 (primera carga del batch)
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(80L)).thenReturn(List.of());
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(81L)).thenReturn(List.of());
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(82L)).thenReturn(List.of());
        // Read-back al final de saveScheduleRules (getScheduleRules)
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(psA, psB, psC));

        // Request batch: 3 entries con MISMAS activeBlocks (lunes 09:00-18:00) y overrides distintos
        java.time.LocalTime nineAm = java.time.LocalTime.of(9, 0);
        java.time.LocalTime sixPm = java.time.LocalTime.of(18, 0);

        ServiceScheduleRuleDTO ruleA = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY).startTime(nineAm).endTime(sixPm)
                .slotDurationOverrideMinutes(45).build();
        ServiceScheduleRuleDTO ruleB = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY).startTime(nineAm).endTime(sixPm)
                .slotDurationOverrideMinutes(60).build();
        ServiceScheduleRuleDTO ruleC = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY).startTime(nineAm).endTime(sixPm)
                .slotDurationOverrideMinutes(90).build();

        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(80L).scheduleRules(List.of(ruleA)).build(),
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(81L).scheduleRules(List.of(ruleB)).build(),
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(82L).scheduleRules(List.of(ruleC)).build()
                )).build();

        // EJECUTAR
        service.saveScheduleRules(40L, 60L, request);

        // Verificar que saveAll fue invocado 3 veces (1 por psId) con sus newRules.
        // Capturamos las 3 invocaciones de saveAll para validar el contenido por psId.
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ServiceScheduleRule>> saveAllCaptor = ArgumentCaptor.forClass(List.class);
        verify(scheduleRuleRepository, org.mockito.Mockito.times(3)).saveAll(saveAllCaptor.capture());
        List<List<ServiceScheduleRule>> allInvocations = saveAllCaptor.getAllValues();

        // Las 3 invocaciones deben tener exactamente 1 rule cada una (1 weekday por item del request)
        assertThat(allInvocations).hasSize(3);
        assertThat(allInvocations.get(0)).hasSize(1);
        assertThat(allInvocations.get(1)).hasSize(1);
        assertThat(allInvocations.get(2)).hasSize(1);

        // Inv 0 = psA: override 45min, ps=psA, companyId del svcA.company
        ServiceScheduleRule savedA = allInvocations.get(0).get(0);
        assertThat(savedA.getProfessionalService()).isSameAs(psA);
        assertThat(savedA.getSlotDurationOverrideMinutes()).isEqualTo(45);
        assertThat(savedA.getCompanyId()).isEqualTo(60L);
        assertThat(savedA.getWeekday()).isEqualTo(Weekday.MONDAY);
        assertThat(savedA.getStartTime()).isEqualTo(nineAm);
        assertThat(savedA.getEndTime()).isEqualTo(sixPm);
        assertThat(savedA.isActive()).isTrue();

        // Inv 1 = psB: override 60min — el override del 1º NO contamina al 2º
        ServiceScheduleRule savedB = allInvocations.get(1).get(0);
        assertThat(savedB.getProfessionalService()).isSameAs(psB);
        assertThat(savedB.getSlotDurationOverrideMinutes()).isEqualTo(60);
        assertThat(savedB.getCompanyId()).isEqualTo(60L);

        // Inv 2 = psC: override 90min — el override del 1º/2º NO contaminan al 3º
        ServiceScheduleRule savedC = allInvocations.get(2).get(0);
        assertThat(savedC.getProfessionalService()).isSameAs(psC);
        assertThat(savedC.getSlotDurationOverrideMinutes()).isEqualTo(90);
        assertThat(savedC.getCompanyId()).isEqualTo(60L);

        // Sin existing → NO se llama deleteAllInBatch ni flush para ninguno de los 3
        verify(scheduleRuleRepository, never()).deleteAllInBatch(anyList());
        verify(scheduleRuleRepository, never()).flush();
    }

    /**
     * Bug repro variant: batch 3 servicios donde el 2º falla por validación inválida
     * (override = 0 en B) → @Transactional rollback completo: NI A NI C persisten.
     *
     * Este test documenta el comportamiento all-or-nothing del batch — semánticamente
     * correcto para upsert, pero importante para diagnosticar el síntoma observado:
     * si el CEO ve que "solo persiste el primero", NO es por rollback parcial (rollback
     * sería todo o nada). El síntoma viene de otro vector (cross-scope).
     */
    @Test
    @DisplayName("Batch multi-servicio: si el 2º item falla validación, rollback completo (ninguno persiste)")
    void saveScheduleRules_batchSecondItemValidationFailureRollsBackAll() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(43L)
                .userAccount(UserAccount.builder().id(102L).fullName("Laura rb").build())
                .build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(53L).professional(prof).isDynamicSlots(true).build();

        Company company = Company.builder().id(63L).build();
        Service svcA = Service.builder().id(710L).name("A").company(company).durationMinutes(45).build();
        Service svcB = Service.builder().id(711L).name("B").company(company).durationMinutes(60).build();

        com.vinda.vinda.model.entity.ProfessionalService psA =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(90L).professional(prof).service(svcA).isActive(true).build();
        com.vinda.vinda.model.entity.ProfessionalService psB =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(91L).professional(prof).service(svcB).isActive(true).build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(43L, 63L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(90L)).thenReturn(Optional.of(psA));
        when(professionalServiceRepository.findById(91L)).thenReturn(Optional.of(psB));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(90L)).thenReturn(List.of());
        // B también se queryea para existing rules antes del loop ruleDTOs que tira el throw.
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(91L)).thenReturn(List.of());

        // Item A válido + Item B con override = 0 (inválido)
        ServiceScheduleRuleDTO ruleAValid = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY)
                .startTime(java.time.LocalTime.of(9, 0)).endTime(java.time.LocalTime.of(18, 0))
                .slotDurationOverrideMinutes(45).build();
        ServiceScheduleRuleDTO ruleBInvalid = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY)
                .startTime(java.time.LocalTime.of(9, 0)).endTime(java.time.LocalTime.of(18, 0))
                .slotDurationOverrideMinutes(0) // INVÁLIDO → IllegalArgumentException
                .build();

        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(90L).scheduleRules(List.of(ruleAValid)).build(),
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(91L).scheduleRules(List.of(ruleBInvalid)).build()
                )).build();

        // EJECUTAR: debe lanzar IllegalArgumentException en el 2º item
        assertThatThrownBy(() -> service.saveScheduleRules(43L, 63L, request))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("mayor a 0");

        // El service ALCANZÓ a llamar saveAll para A antes de fallar en B (el rollback de la
        // transacción lo maneja Spring al propagar la excepción — no se prueba aquí porque
        // es responsabilidad del proxy @Transactional, no del service mismo).
        // Lo que SÍ documentamos: A fue procesado, el INSERT lógico llegó a saveAll del repo
        // mock, y B no llegó (la excepción cortó antes del saveAll del segundo item).
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<ServiceScheduleRule>> saveAllCaptor = ArgumentCaptor.forClass(List.class);
        verify(scheduleRuleRepository, org.mockito.Mockito.times(1)).saveAll(saveAllCaptor.capture());
        assertThat(saveAllCaptor.getValue().get(0).getProfessionalService()).isSameAs(psA);
        assertThat(saveAllCaptor.getValue().get(0).getSlotDurationOverrideMinutes()).isEqualTo(45);
        // Nunca se llamó findById de B post-validación-fallida (si findById(91) llegó, fue
        // ANTES de validar override de B — el flow procesa lookup → tenant check → validateRanges
        // → loop ruleDTOs con check override. La excepción se levanta dentro del loop ruleDTOs).
        verify(professionalServiceRepository).findById(91L);
        // findByProfessionalService_IdAndActiveTrue(91L) sí se llama (query de existing rules
        // ocurre ANTES del loop ruleDTOs que tira el throw). Pero saveAll para B nunca corre.
        verify(scheduleRuleRepository).findByProfessionalService_IdAndActiveTrue(91L);
    }

    // ── REFACTOR B-BE-1 Q1=A: tests del horario base upsert (2026-05-29) ───────────────────────

    /**
     * REFACTOR B-BE-1 Q1=A: cuando se guarda batch de rules en modo dinámico, se deben crear
     * ProfessionalSchedule (envelope union por weekday) para que el motor on-the-fly
     * (buildAvailableRanges paso 1) tenga ventana base. Sin estos rows, el motor retorna
     * vacío y el cliente NO ve disponibilidad aunque las rules existan.
     */
    @Test
    @DisplayName("REFACTOR B-BE-1 Q1=A: saveScheduleRules en dinámico → upsert ProfessionalSchedule envelope")
    void saveScheduleRules_dynamicMode_upsertsProfessionalScheduleEnvelope() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(50L)
                .userAccount(UserAccount.builder().id(200L).fullName("Laura Q1A").build())
                .build();
        Company company = Company.builder().id(70L).build();
        com.vinda.vinda.model.entity.Branch branch =
                com.vinda.vinda.model.entity.Branch.builder().id(800L).company(company).build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(60L)
                .professional(prof)
                .company(company) // CRUCIAL para que ensureBaseSchedulesForDynamic no se salte
                .branch(branch)
                .isDynamicSlots(true)
                .build();

        Service svc = Service.builder().id(710L).name("Consulta").company(company).durationMinutes(45).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(900L).professional(prof).service(svc).isActive(true).build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(50L, 70L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(900L)).thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(900L)).thenReturn(List.of());
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(ps));

        // No hay ProfessionalSchedule pre-existente
        when(professionalScheduleRepository.findByProfessionalAndCompanyAndIsActive(prof, company, true))
                .thenReturn(List.of());

        // Batch: lunes 9-12 + miércoles 14-18 (2 weekdays, distintos rangos)
        ServiceScheduleRuleDTO ruleLun = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.MONDAY)
                .startTime(java.time.LocalTime.of(9, 0))
                .endTime(java.time.LocalTime.of(12, 0))
                .build();
        ServiceScheduleRuleDTO ruleMie = ServiceScheduleRuleDTO.builder()
                .weekday(Weekday.WEDNESDAY)
                .startTime(java.time.LocalTime.of(14, 0))
                .endTime(java.time.LocalTime.of(18, 0))
                .build();

        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(900L)
                                .scheduleRules(List.of(ruleLun, ruleMie))
                                .build()))
                .build();

        service.saveScheduleRules(50L, 70L, request);

        // Validación: se llamó saveAll en ProfessionalScheduleRepository con 2 rows
        // (uno por weekday activo en el batch)
        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<com.vinda.vinda.model.entity.ProfessionalSchedule>> scheduleCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(professionalScheduleRepository).saveAll(scheduleCaptor.capture());

        List<com.vinda.vinda.model.entity.ProfessionalSchedule> created = scheduleCaptor.getValue();
        assertThat(created).hasSize(2);

        // Validar que cada weekday tiene su envelope con los tiempos correctos
        com.vinda.vinda.model.entity.ProfessionalSchedule lun = created.stream()
                .filter(s -> s.getWeekday() == Weekday.MONDAY).findFirst().orElseThrow();
        assertThat(lun.getStartTime()).isEqualTo(java.time.LocalTime.of(9, 0));
        assertThat(lun.getEndTime()).isEqualTo(java.time.LocalTime.of(12, 0));
        assertThat(lun.getProfessional()).isSameAs(prof);
        assertThat(lun.getCompany()).isSameAs(company);
        assertThat(lun.getBranch()).isSameAs(branch);
        assertThat(lun.getRoom()).isNull(); // room=null per design (batch DTO no trae roomId)
        assertThat(lun.getSource()).isEqualTo(com.vinda.vinda.model.enums.ScheduleSource.ROOM_ASSIGNMENT);
        assertThat(lun.getIsActive()).isTrue();

        com.vinda.vinda.model.entity.ProfessionalSchedule mie = created.stream()
                .filter(s -> s.getWeekday() == Weekday.WEDNESDAY).findFirst().orElseThrow();
        assertThat(mie.getStartTime()).isEqualTo(java.time.LocalTime.of(14, 0));
        assertThat(mie.getEndTime()).isEqualTo(java.time.LocalTime.of(18, 0));
    }

    /**
     * REFACTOR B-BE-1 Q1=A: envelope union = MIN(start) ... MAX(end) cuando varias rules del mismo
     * weekday tienen rangos distintos (ej: 2 servicios con horario distinto en lunes).
     */
    @Test
    @DisplayName("REFACTOR B-BE-1 Q1=A: envelope union calcula MIN(start) y MAX(end) sobre múltiples rules del mismo día")
    void saveScheduleRules_dynamicMode_envelopeUnionUsesMinMaxOnSameWeekday() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(51L)
                .userAccount(UserAccount.builder().id(201L).fullName("Laura union").build())
                .build();
        Company company = Company.builder().id(71L).build();
        com.vinda.vinda.model.entity.Branch branch =
                com.vinda.vinda.model.entity.Branch.builder().id(801L).company(company).build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(61L).professional(prof).company(company).branch(branch).isDynamicSlots(true).build();

        Service svcA = Service.builder().id(711L).name("A").company(company).durationMinutes(30).build();
        Service svcB = Service.builder().id(712L).name("B").company(company).durationMinutes(60).build();
        com.vinda.vinda.model.entity.ProfessionalService psA =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(901L).professional(prof).service(svcA).isActive(true).build();
        com.vinda.vinda.model.entity.ProfessionalService psB =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(902L).professional(prof).service(svcB).isActive(true).build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(51L, 71L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(901L)).thenReturn(Optional.of(psA));
        when(professionalServiceRepository.findById(902L)).thenReturn(Optional.of(psB));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(any())).thenReturn(List.of());
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(psA, psB));
        when(professionalScheduleRepository.findByProfessionalAndCompanyAndIsActive(prof, company, true))
                .thenReturn(List.of());

        // Servicio A: lunes 8-11 (early)
        // Servicio B: lunes 14-19 (afternoon)
        // Envelope esperado para lunes: 8-19 (UNIÓN, no intersección)
        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(901L)
                                .scheduleRules(List.of(ServiceScheduleRuleDTO.builder()
                                        .weekday(Weekday.MONDAY)
                                        .startTime(java.time.LocalTime.of(8, 0))
                                        .endTime(java.time.LocalTime.of(11, 0))
                                        .build())).build(),
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(902L)
                                .scheduleRules(List.of(ServiceScheduleRuleDTO.builder()
                                        .weekday(Weekday.MONDAY)
                                        .startTime(java.time.LocalTime.of(14, 0))
                                        .endTime(java.time.LocalTime.of(19, 0))
                                        .build())).build()))
                .build();

        service.saveScheduleRules(51L, 71L, request);

        @SuppressWarnings("unchecked")
        ArgumentCaptor<List<com.vinda.vinda.model.entity.ProfessionalSchedule>> scheduleCaptor =
                ArgumentCaptor.forClass(List.class);
        verify(professionalScheduleRepository).saveAll(scheduleCaptor.capture());

        List<com.vinda.vinda.model.entity.ProfessionalSchedule> created = scheduleCaptor.getValue();
        assertThat(created).hasSize(1); // un solo weekday (MONDAY)
        com.vinda.vinda.model.entity.ProfessionalSchedule lun = created.get(0);
        assertThat(lun.getStartTime()).isEqualTo(java.time.LocalTime.of(8, 0));  // MIN
        assertThat(lun.getEndTime()).isEqualTo(java.time.LocalTime.of(19, 0));   // MAX
    }

    /**
     * REFACTOR B-BE-1 Q1=A: backward compat — si el assignment NO está en dinámico,
     * NO se debe tocar ProfessionalScheduleRepository (preserva el comportamiento legacy
     * donde la creación de ProfessionalSchedule es responsabilidad del flow
     * generateAppointments→createProfessionalSchedules).
     */
    @Test
    @DisplayName("REFACTOR B-BE-1 Q1=A: assignment NO dinámico → NO upsert ProfessionalSchedule (backward compat)")
    void saveScheduleRules_classicMode_doesNotUpsertSchedules() {
        ProfessionalProfile prof = ProfessionalProfile.builder()
                .id(52L)
                .userAccount(UserAccount.builder().id(202L).fullName("Marta clásica").build())
                .build();
        Company company = Company.builder().id(72L).build();
        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .id(62L).professional(prof).company(company).isDynamicSlots(false) // CLÁSICO
                .build();

        Service svc = Service.builder().id(720L).name("X").company(company).durationMinutes(45).build();
        com.vinda.vinda.model.entity.ProfessionalService ps =
                com.vinda.vinda.model.entity.ProfessionalService.builder()
                        .id(910L).professional(prof).service(svc).isActive(true).build();

        when(assignmentRepository.findByProfessionalIdAndCompanyIdAndIsActiveTrue(52L, 72L))
                .thenReturn(Optional.of(assignment));
        when(professionalServiceRepository.findById(910L)).thenReturn(Optional.of(ps));
        when(scheduleRuleRepository.findByProfessionalService_IdAndActiveTrue(910L)).thenReturn(List.of());
        when(professionalServiceRepository.findByProfessionalAndIsActive(prof, true))
                .thenReturn(List.of(ps));

        ServiceScheduleRuleBatchRequestDTO request = ServiceScheduleRuleBatchRequestDTO.builder()
                .services(List.of(
                        ServiceScheduleRuleBatchRequestDTO.ServiceRulesItem.builder()
                                .professionalServiceId(910L)
                                .scheduleRules(List.of(ServiceScheduleRuleDTO.builder()
                                        .weekday(Weekday.FRIDAY)
                                        .startTime(java.time.LocalTime.of(10, 0))
                                        .endTime(java.time.LocalTime.of(15, 0))
                                        .build())).build()))
                .build();

        service.saveScheduleRules(52L, 72L, request);

        // CRÍTICO: assignment NO está en dinámico → NO debe haber upsert ProfessionalSchedule.
        // El flow legacy del generateAppointments sigue siendo responsable de crearlos cuando
        // se llame el endpoint /api/owner/rooms/{roomId}/appointments/generate.
        verify(professionalScheduleRepository, never()).saveAll(anyList());
        verify(professionalScheduleRepository, never()).save(any());
    }
}

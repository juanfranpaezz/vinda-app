package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.plan.EntitlementsSummaryDTO;
import com.vinda.vinda.model.entitlement.EntitlementCheckResult;
import com.vinda.vinda.model.entitlement.PlanCapacityLimits;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.RoomRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

/**
 * Unit tests para {@link EntitlementServiceImpl} (Pricing V4 — D6.1 2026-04-28).
 *
 * <p>Cobertura objetivo:
 * <ul>
 *   <li>Mapping límites por plan (4 planes × 4 dimensiones cuantitativas).</li>
 *   <li>check / enforce / isAllowed / getLimit / getSummary.</li>
 *   <li>Override admin (capacityLimitsOverrideJson): valid + null + corrupted.</li>
 *   <li>Features cualitativas siempre allowed=true en V1.0 (Variante A).</li>
 *   <li>Edge: empresa sin sucursales/salas/profes (currentMaxRoomsInAnyBranch = 0).</li>
 * </ul>
 *
 * <p>Bug acá deja a un cliente acceder a capacidades de un plan superior
 * (revenue leak crítico para SaaS).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("EntitlementServiceImpl — Pricing V4 capacity gating")
class EntitlementServiceImplTest {

    @Mock private BranchRepository branchRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private ProfessionalCompanyAssignmentRepository assignmentRepository;
    @Mock private AppointmentRepository appointmentRepository;

    private EntitlementServiceImpl service;

    private Company esencialCompany;
    private Company asistenteCompany;
    private Company secretariaCompany;
    private Company oficinaCompany;

    @BeforeEach
    void setUp() {
        ObjectMapper objectMapper = new ObjectMapper();
        service = new EntitlementServiceImpl(
                branchRepository, roomRepository, assignmentRepository, appointmentRepository, objectMapper);

        // HIGH-4.21 fix (2026-05-06): selfProxy es @Autowired @Lazy — en tests Mockito no hay
        // Spring ApplicationContext. Inyectamos el service mismo como selfProxy para que las
        // llamadas a capacityLimitsForPlan() funcionen sin cache (unit test no testea el cache
        // — ese es el rol de EntitlementServiceCacheIntegrationTest).
        ReflectionTestUtils.setField(service, "selfProxy", service);

        esencialCompany = Company.builder().id(1L).name("Laura Esencial").isActive(true)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL).build();
        asistenteCompany = Company.builder().id(2L).name("Clinica Asistente").isActive(true)
                .subscriptionPlan(SubscriptionPlan.ASISTENTE).build();
        secretariaCompany = Company.builder().id(3L).name("Clinica Secretaria").isActive(true)
                .subscriptionPlan(SubscriptionPlan.SECRETARIA).build();
        oficinaCompany = Company.builder().id(4L).name("Cadena Oficina").isActive(true)
                .subscriptionPlan(SubscriptionPlan.OFICINA).build();
    }

    // ─── PlanCapacityLimits.forPlan: tabla canónica Bloque A ────────────────────

    @Nested
    @DisplayName("PlanCapacityLimits.forPlan — tabla Bloque A 2026-04-27")
    class PlanCapacities {

        @Test
        @DisplayName("ESENCIAL: 1×1×1 + 50 turnos/mes")
        void esencial_one_one_one_fifty() {
            PlanCapacityLimits l = PlanCapacityLimits.forPlan(SubscriptionPlan.ESENCIAL);
            assertThat(l.maxBranches()).isEqualTo(1);
            assertThat(l.maxRoomsPerBranch()).isEqualTo(1);
            assertThat(l.maxProfessionals()).isEqualTo(1);
            assertThat(l.maxMonthlyAppointments()).isEqualTo(50);
        }

        @Test
        @DisplayName("ASISTENTE: 1×3×3 + ilimitados turnos")
        void asistente_one_three_three_unlimited() {
            PlanCapacityLimits l = PlanCapacityLimits.forPlan(SubscriptionPlan.ASISTENTE);
            assertThat(l.maxBranches()).isEqualTo(1);
            assertThat(l.maxRoomsPerBranch()).isEqualTo(3);
            assertThat(l.maxProfessionals()).isEqualTo(3);
            assertThat(l.maxMonthlyAppointments()).isEqualTo(PlanCapacityLimits.UNLIMITED);
        }

        @Test
        @DisplayName("SECRETARIA: 3×5×10 + ilimitados turnos")
        void secretaria_three_five_ten_unlimited() {
            PlanCapacityLimits l = PlanCapacityLimits.forPlan(SubscriptionPlan.SECRETARIA);
            assertThat(l.maxBranches()).isEqualTo(3);
            assertThat(l.maxRoomsPerBranch()).isEqualTo(5);
            assertThat(l.maxProfessionals()).isEqualTo(10);
            assertThat(l.maxMonthlyAppointments()).isEqualTo(PlanCapacityLimits.UNLIMITED);
        }

        @Test
        @DisplayName("OFICINA: ilimitado en TODAS las dimensiones")
        void oficina_all_unlimited() {
            PlanCapacityLimits l = PlanCapacityLimits.forPlan(SubscriptionPlan.OFICINA);
            assertThat(l.maxBranches()).isEqualTo(PlanCapacityLimits.UNLIMITED);
            assertThat(l.maxRoomsPerBranch()).isEqualTo(PlanCapacityLimits.UNLIMITED);
            assertThat(l.maxProfessionals()).isEqualTo(PlanCapacityLimits.UNLIMITED);
            assertThat(l.maxMonthlyAppointments()).isEqualTo(PlanCapacityLimits.UNLIMITED);
        }
    }

    // ─── ADD_BRANCH gating ──────────────────────────────────────────────────────

    @Nested
    @DisplayName("ADD_BRANCH — gating sucursales")
    class AddBranchCheck {

        @Test
        @DisplayName("ESENCIAL: 0 sucursales actuales → puede crear primera")
        void esencial_zeroBranches_canAddFirst() {
            when(branchRepository.countByCompany_IdAndIsActiveTrue(1L)).thenReturn(0L);
            EntitlementCheckResult r = service.check(esencialCompany, EntitlementType.ADD_BRANCH);
            assertThat(r.allowed()).isTrue();
            assertThat(r.currentUsage()).isEqualTo(0);
            assertThat(r.limit()).isEqualTo(1);
        }

        @Test
        @DisplayName("ESENCIAL: 1 sucursal activa → bloquea segunda con mensaje en español")
        void esencial_oneBranch_blocksSecond() {
            when(branchRepository.countByCompany_IdAndIsActiveTrue(1L)).thenReturn(1L);
            EntitlementCheckResult r = service.check(esencialCompany, EntitlementType.ADD_BRANCH);
            assertThat(r.allowed()).isFalse();
            assertThat(r.currentUsage()).isEqualTo(1);
            assertThat(r.limit()).isEqualTo(1);
            assertThat(r.reasonIfDenied()).contains("Esencial").contains("máximo 1 sucursal");
        }

        @Test
        @DisplayName("OFICINA: 100 sucursales → todavía permite agregar (UNLIMITED)")
        void oficina_unlimited_alwaysAllows() {
            when(branchRepository.countByCompany_IdAndIsActiveTrue(4L)).thenReturn(100L);
            EntitlementCheckResult r = service.check(oficinaCompany, EntitlementType.ADD_BRANCH);
            assertThat(r.allowed()).isTrue();
            assertThat(r.limit()).isEqualTo(PlanCapacityLimits.UNLIMITED);
        }

        @Test
        @DisplayName("SECRETARIA: 3 sucursales activas (límite exacto) → bloquea cuarta")
        void secretaria_atLimit_blocks() {
            when(branchRepository.countByCompany_IdAndIsActiveTrue(3L)).thenReturn(3L);
            EntitlementCheckResult r = service.check(secretariaCompany, EntitlementType.ADD_BRANCH);
            assertThat(r.allowed()).isFalse();
            assertThat(r.limit()).isEqualTo(3);
        }

        @Test
        @DisplayName("MAX_SUCURSALES (alias query) — mismo behavior que ADD_BRANCH")
        void maxSucursales_aliasOfAddBranch() {
            when(branchRepository.countByCompany_IdAndIsActiveTrue(1L)).thenReturn(1L);
            EntitlementCheckResult r1 = service.check(esencialCompany, EntitlementType.MAX_SUCURSALES);
            EntitlementCheckResult r2 = service.check(esencialCompany, EntitlementType.ADD_BRANCH);
            assertThat(r1).isEqualTo(r2);
        }
    }

    // ─── ADD_ROOM_TO_BRANCH gating ──────────────────────────────────────────────

    @Nested
    @DisplayName("ADD_ROOM_TO_BRANCH — gating salas por sucursal")
    class AddRoomCheck {

        @Test
        @DisplayName("ASISTENTE con sucursal de 2 salas: puede agregar tercera (límite 3)")
        void asistente_twoRooms_canAddThird() {
            when(roomRepository.activeRoomsCountPerBranchDesc(2L)).thenReturn(List.of(2L));
            EntitlementCheckResult r = service.check(asistenteCompany, EntitlementType.ADD_ROOM_TO_BRANCH);
            assertThat(r.allowed()).isTrue();
        }

        @Test
        @DisplayName("ASISTENTE con sucursal en el límite (3 salas) — bloquea cuarta")
        void asistente_threeRooms_blocks() {
            when(roomRepository.activeRoomsCountPerBranchDesc(2L)).thenReturn(List.of(3L));
            EntitlementCheckResult r = service.check(asistenteCompany, EntitlementType.ADD_ROOM_TO_BRANCH);
            assertThat(r.allowed()).isFalse();
            assertThat(r.reasonIfDenied()).contains("Asistente").contains("3 sala");
        }

        @Test
        @DisplayName("SECRETARIA: peor sucursal con 5 salas (max), bloquea — usa el MAX, no promedio")
        void secretaria_maxRoomLogic() {
            // Sucursal A: 3 salas, Sucursal B: 5 salas → max = 5 → en límite
            when(roomRepository.activeRoomsCountPerBranchDesc(3L)).thenReturn(List.of(5L, 3L));
            EntitlementCheckResult r = service.check(secretariaCompany, EntitlementType.ADD_ROOM_TO_BRANCH);
            assertThat(r.allowed()).isFalse();
            assertThat(r.currentUsage()).isEqualTo(5);
        }

        @Test
        @DisplayName("Empresa sin salas (lista vacía) → currentUsage=0, allowed para cualquier plan no-zero")
        void noBranches_currentZero_allowed() {
            when(roomRepository.activeRoomsCountPerBranchDesc(2L)).thenReturn(List.of());
            EntitlementCheckResult r = service.check(asistenteCompany, EntitlementType.ADD_ROOM_TO_BRANCH);
            assertThat(r.allowed()).isTrue();
            assertThat(r.currentUsage()).isEqualTo(0);
        }
    }

    // ─── ADD_PROFESSIONAL gating ────────────────────────────────────────────────

    @Nested
    @DisplayName("ADD_PROFESSIONAL — gating profesionales")
    class AddProfessionalCheck {

        @Test
        @DisplayName("ESENCIAL: 1 profe activo → bloquea segundo")
        void esencial_atLimit_blocks() {
            when(assignmentRepository.countByCompanyIdAndIsActive(1L, true)).thenReturn(1);
            EntitlementCheckResult r = service.check(esencialCompany, EntitlementType.ADD_PROFESSIONAL);
            assertThat(r.allowed()).isFalse();
            assertThat(r.reasonIfDenied()).contains("Esencial").contains("1 profesional");
        }

        @Test
        @DisplayName("SECRETARIA: 9 profes → puede agregar el décimo (límite 10)")
        void secretaria_nineProfes_canAddTenth() {
            when(assignmentRepository.countByCompanyIdAndIsActive(3L, true)).thenReturn(9);
            EntitlementCheckResult r = service.check(secretariaCompany, EntitlementType.ADD_PROFESSIONAL);
            assertThat(r.allowed()).isTrue();
        }
    }

    // ─── CREATE_APPOINTMENT gating ──────────────────────────────────────────────

    @Nested
    @DisplayName("CREATE_APPOINTMENT — gating turnos mensuales")
    class CreateAppointmentCheck {

        @Test
        @DisplayName("ESENCIAL: 50 turnos del mes → bloquea siguiente")
        void esencial_atMonthlyLimit_blocks() {
            when(appointmentRepository.countScheduledByCompanyAndDateBetween(eq(1L), any(), any(), any()))
                    .thenReturn(50L);
            EntitlementCheckResult r = service.check(esencialCompany, EntitlementType.CREATE_APPOINTMENT);
            assertThat(r.allowed()).isFalse();
            assertThat(r.reasonIfDenied()).contains("50 turnos por mes");
        }

        @Test
        @DisplayName("ASISTENTE: 9999 turnos del mes → permitido (UNLIMITED)")
        void asistente_unlimited() {
            // No stub para appointmentRepository.count* — UNLIMITED short-circuit no consulta DB
            EntitlementCheckResult r = service.check(asistenteCompany, EntitlementType.CREATE_APPOINTMENT);
            assertThat(r.allowed()).isTrue();
            assertThat(r.limit()).isEqualTo(PlanCapacityLimits.UNLIMITED);
        }
    }

    // ─── Features cualitativas: V1.0 SIEMPRE TRUE (Variante A) ──────────────────

    @Nested
    @DisplayName("Features cualitativas — V1.0 todos los planes")
    class QualitativeFeatures {

        @Test
        @DisplayName("FEATURE_WHATSAPP_AI: ESENCIAL allowed (Variante A)")
        void whatsappAi_esencial_allowed() {
            assertThat(service.check(esencialCompany, EntitlementType.FEATURE_WHATSAPP_AI).allowed()).isTrue();
        }

        @Test
        @DisplayName("FEATURE_RECORDATORIOS, MEMBRESIAS, LOYALTY, REPORTS, DYNAMIC_SLOTS: allowed para los 4 planes")
        void allFeatures_allPlans_allowed() {
            EntitlementType[] features = {
                    EntitlementType.FEATURE_RECORDATORIOS, EntitlementType.FEATURE_MEMBRESIAS,
                    EntitlementType.FEATURE_LOYALTY, EntitlementType.FEATURE_REPORTS,
                    EntitlementType.FEATURE_DYNAMIC_SLOTS
            };
            Company[] all = {esencialCompany, asistenteCompany, secretariaCompany, oficinaCompany};
            for (Company c : all) {
                for (EntitlementType f : features) {
                    assertThat(service.check(c, f).allowed())
                            .as("plan=%s feature=%s", c.getSubscriptionPlan(), f).isTrue();
                }
            }
        }
    }

    // ─── enforce: lanza BadRequestException ─────────────────────────────────────

    @Nested
    @DisplayName("enforce — throw on denied")
    class Enforce {

        @Test
        @DisplayName("ESENCIAL al límite: enforce(ADD_PROFESSIONAL) lanza BadRequestException")
        void enforce_throws_whenDenied() {
            when(assignmentRepository.countByCompanyIdAndIsActive(1L, true)).thenReturn(1);
            assertThatThrownBy(() -> service.enforce(esencialCompany, EntitlementType.ADD_PROFESSIONAL))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("Esencial");
        }

        @Test
        @DisplayName("OFICINA con 100 sucursales: enforce(ADD_BRANCH) NO lanza")
        void enforce_noThrow_whenAllowed() {
            when(branchRepository.countByCompany_IdAndIsActiveTrue(4L)).thenReturn(100L);
            // No exception
            service.enforce(oficinaCompany, EntitlementType.ADD_BRANCH);
        }
    }

    // ─── isAllowed atajo ────────────────────────────────────────────────────────

    @Nested
    @DisplayName("isAllowed — atajo no-throwing")
    class IsAllowed {

        @Test
        @DisplayName("ESENCIAL al límite profes: isAllowed(ADD_PROFESSIONAL) = false")
        void atLimit_returnsFalse() {
            when(assignmentRepository.countByCompanyIdAndIsActive(1L, true)).thenReturn(1);
            assertThat(service.isAllowed(esencialCompany, EntitlementType.ADD_PROFESSIONAL)).isFalse();
        }
    }

    // ─── getLimit ───────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getLimit — retorna entero per plan")
    class GetLimit {

        @Test
        @DisplayName("ESENCIAL.MAX_PROFESIONALES = 1, ASISTENTE.MAX_PROFESIONALES = 3, etc.")
        void limit_perPlan() {
            assertThat(service.getLimit(esencialCompany, EntitlementType.MAX_PROFESIONALES)).isEqualTo(1);
            assertThat(service.getLimit(asistenteCompany, EntitlementType.MAX_PROFESIONALES)).isEqualTo(3);
            assertThat(service.getLimit(secretariaCompany, EntitlementType.MAX_PROFESIONALES)).isEqualTo(10);
            assertThat(service.getLimit(oficinaCompany, EntitlementType.MAX_PROFESIONALES))
                    .isEqualTo(PlanCapacityLimits.UNLIMITED);
        }

        @Test
        @DisplayName("ESENCIAL.MAX_TURNOS_POR_MES = 50, ASISTENTE+ = UNLIMITED")
        void limit_appointments() {
            assertThat(service.getLimit(esencialCompany, EntitlementType.MAX_TURNOS_POR_MES)).isEqualTo(50);
            assertThat(service.getLimit(asistenteCompany, EntitlementType.MAX_TURNOS_POR_MES))
                    .isEqualTo(PlanCapacityLimits.UNLIMITED);
        }

        @Test
        @DisplayName("FEATURE_*: getLimit retorna UNLIMITED (semántica feature on)")
        void limit_features_unlimited() {
            assertThat(service.getLimit(esencialCompany, EntitlementType.FEATURE_WHATSAPP_AI))
                    .isEqualTo(PlanCapacityLimits.UNLIMITED);
        }
    }

    // ─── Override admin ─────────────────────────────────────────────────────────

    @Nested
    @DisplayName("capacityLimitsOverrideJson — override admin")
    class CapacityOverride {

        @Test
        @DisplayName("Override valid: maxProfessionals=25 sobreescribe el del plan")
        void override_appliesValidJson() {
            Company custom = Company.builder().id(99L).name("Custom Enterprise").isActive(true)
                    .subscriptionPlan(SubscriptionPlan.OFICINA)
                    .capacityLimitsOverrideJson("{\"maxProfessionals\": 25}")
                    .build();
            int limit = service.getLimit(custom, EntitlementType.MAX_PROFESIONALES);
            assertThat(limit).isEqualTo(25);
        }

        @Test
        @DisplayName("Override null: usa defaults del plan")
        void override_null_usesPlanDefault() {
            // esencialCompany no tiene override → 1
            assertThat(service.getLimit(esencialCompany, EntitlementType.MAX_PROFESIONALES)).isEqualTo(1);
        }

        @Test
        @DisplayName("Override blank string: usa defaults del plan")
        void override_blank_usesPlanDefault() {
            Company c = Company.builder().id(50L).name("X").isActive(true)
                    .subscriptionPlan(SubscriptionPlan.ASISTENTE)
                    .capacityLimitsOverrideJson("   ")
                    .build();
            assertThat(service.getLimit(c, EntitlementType.MAX_PROFESIONALES)).isEqualTo(3);
        }

        @Test
        @DisplayName("Override JSON corrupto: log WARN + fallback a defaults del plan (no rompe)")
        void override_corrupted_fallsBackGracefully() {
            Company c = Company.builder().id(50L).name("X").isActive(true)
                    .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                    .capacityLimitsOverrideJson("{not_valid_json")
                    .build();
            // No exception, fallback a 1 (ESENCIAL default)
            assertThat(service.getLimit(c, EntitlementType.MAX_PROFESIONALES)).isEqualTo(1);
        }

        @Test
        @DisplayName("Override parcial: solo maxBranches=5, otros campos default del plan")
        void override_partial_otherFieldsUseDefault() {
            Company c = Company.builder().id(50L).name("X").isActive(true)
                    .subscriptionPlan(SubscriptionPlan.ASISTENTE)
                    .capacityLimitsOverrideJson("{\"maxBranches\": 5}")
                    .build();
            PlanCapacityLimits eff = service.getEffectiveLimits(c);
            assertThat(eff.maxBranches()).isEqualTo(5); // override
            assertThat(eff.maxRoomsPerBranch()).isEqualTo(3); // ASISTENTE default
            assertThat(eff.maxProfessionals()).isEqualTo(3); // ASISTENTE default
        }
    }

    // ─── getSummary ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getSummary — DTO agregado para UI")
    class GetSummary {

        @Test
        @DisplayName("ASISTENTE con 1 sucursal, 2 salas peor caso, 2 profes, 30 turnos: summary correcto")
        void summary_populatesAllFields() {
            lenient().when(branchRepository.countByCompany_IdAndIsActiveTrue(2L)).thenReturn(1L);
            lenient().when(roomRepository.activeRoomsCountPerBranchDesc(2L)).thenReturn(List.of(2L));
            lenient().when(assignmentRepository.countByCompanyIdAndIsActive(2L, true)).thenReturn(2);
            lenient().when(appointmentRepository.countScheduledByCompanyAndDateBetween(
                    eq(2L), any(), any(), any())).thenReturn(30L);

            EntitlementsSummaryDTO dto = service.getSummary(asistenteCompany);

            assertThat(dto.getPlan()).isEqualTo(SubscriptionPlan.ASISTENTE);
            assertThat(dto.getMaxBranches()).isEqualTo(1);
            assertThat(dto.getCurrentBranches()).isEqualTo(1);
            assertThat(dto.isCanAddBranch()).isFalse(); // 1 == max
            assertThat(dto.getMaxRoomsPerBranch()).isEqualTo(3);
            assertThat(dto.getCurrentMaxRoomsAcrossBranches()).isEqualTo(2);
            assertThat(dto.isCanAddRoomToAnyBranch()).isTrue(); // 2 < 3
            assertThat(dto.getMaxProfessionals()).isEqualTo(3);
            assertThat(dto.getCurrentProfessionals()).isEqualTo(2);
            assertThat(dto.isCanAddProfessional()).isTrue(); // 2 < 3
            // pricing-cleanup/c-p1-a-high2-caps-999 (2026-04-28): UNLIMITED → null en DTO
            // (null = "∞" para frontend; Integer.MAX_VALUE era contrato frágil).
            // ASISTENTE tiene maxMonthlyAppointments=UNLIMITED → DTO debe ser null.
            assertThat(dto.getMaxMonthlyAppointments()).isNull();
            // Features V1.0: TODAS true
            assertThat(dto.isFeatureWhatsappAi()).isTrue();
            assertThat(dto.isFeatureRecordatorios()).isTrue();
            assertThat(dto.isFeatureMembresias()).isTrue();
            assertThat(dto.isFeatureLoyalty()).isTrue();
            assertThat(dto.isFeatureReports()).isTrue();
            assertThat(dto.isFeatureDynamicSlots()).isTrue();
        }
    }
}

package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.model.dto.plan.PlanLimitsDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for PlanLimitServiceImpl.
 *
 * Critical: This service enforces subscription plan limits.
 * A bug here allows free accounts to use paid features (revenue leak).
 *
 * Plan limits:
 * - AGENDA:     1 professional, 50 appointments/month
 * - ASISTENTE:  3 professionals, unlimited appointments
 * - SECRETARIA: 10 professionals, unlimited appointments
 * - OFICINA:    unlimited professionals, unlimited appointments
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PlanLimitServiceImpl — Subscription Enforcement")
class PlanLimitServiceImplTest {

    @Mock
    private ProfessionalCompanyAssignmentRepository assignmentRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    @InjectMocks
    private PlanLimitServiceImpl service;

    private Company agendaCompany;
    private Company asistenteCompany;
    private Company secretariaCompany;
    private Company oficinaCompany;

    @BeforeEach
    void setUp() {
        agendaCompany = Company.builder().id(1L).name("Gym Agenda").isActive(true)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL).build();
        asistenteCompany = Company.builder().id(2L).name("Gym Asistente").isActive(true)
                .subscriptionPlan(SubscriptionPlan.ASISTENTE).build();
        secretariaCompany = Company.builder().id(3L).name("Gym Secretaria").isActive(true)
                .subscriptionPlan(SubscriptionPlan.SECRETARIA).build();
        oficinaCompany = Company.builder().id(4L).name("Gym Oficina").isActive(true)
                .subscriptionPlan(SubscriptionPlan.OFICINA).build();
    }

    // ──── getMaxProfessionals ─────────────────────────────────────────────────

    @Nested
    @DisplayName("getMaxProfessionals")
    class GetMaxProfessionals {

        @Test
        @DisplayName("AGENDA plan: max 1 professional")
        void agendaPlan_maxOneProfessional() {
            assertThat(service.getMaxProfessionals(SubscriptionPlan.ESENCIAL)).isEqualTo(1);
        }

        @Test
        @DisplayName("ASISTENTE plan: max 3 professionals")
        void asistentePlan_maxThreeProfessionals() {
            assertThat(service.getMaxProfessionals(SubscriptionPlan.ASISTENTE)).isEqualTo(3);
        }

        @Test
        @DisplayName("SECRETARIA plan: max 10 professionals")
        void secretariaPlan_maxTenProfessionals() {
            assertThat(service.getMaxProfessionals(SubscriptionPlan.SECRETARIA)).isEqualTo(10);
        }

        @Test
        @DisplayName("OFICINA plan: unlimited professionals (Integer.MAX_VALUE)")
        void ofifinaPlan_unlimitedProfessionals() {
            assertThat(service.getMaxProfessionals(SubscriptionPlan.OFICINA))
                    .isEqualTo(Integer.MAX_VALUE);
        }
    }

    // ──── getMaxMonthlyAppointments ────────────────────────────────────────────

    @Nested
    @DisplayName("getMaxMonthlyAppointments")
    class GetMaxMonthlyAppointments {

        @Test
        @DisplayName("AGENDA plan: max 50 appointments/month")
        void agendaPlan_max50Appointments() {
            assertThat(service.getMaxMonthlyAppointments(SubscriptionPlan.ESENCIAL)).isEqualTo(50);
        }

        @Test
        @DisplayName("ASISTENTE plan: unlimited appointments")
        void asistentePlan_unlimitedAppointments() {
            assertThat(service.getMaxMonthlyAppointments(SubscriptionPlan.ASISTENTE))
                    .isEqualTo(Integer.MAX_VALUE);
        }

        @Test
        @DisplayName("SECRETARIA plan: unlimited appointments")
        void secretariaPlan_unlimitedAppointments() {
            assertThat(service.getMaxMonthlyAppointments(SubscriptionPlan.SECRETARIA))
                    .isEqualTo(Integer.MAX_VALUE);
        }

        @Test
        @DisplayName("OFICINA plan: unlimited appointments")
        void ofifinaPlan_unlimitedAppointments() {
            assertThat(service.getMaxMonthlyAppointments(SubscriptionPlan.OFICINA))
                    .isEqualTo(Integer.MAX_VALUE);
        }
    }

    // ──── validateProfessionalLimit ────────────────────────────────────────────

    @Nested
    @DisplayName("validateProfessionalLimit")
    class ValidateProfessionalLimit {

        @Test
        @DisplayName("AGENDA with 0 professionals — allows adding")
        void agendaWithZeroProfessionals_allows() {
            when(assignmentRepository.countByCompanyIdAndIsActive(1L, true)).thenReturn(0);

            assertThatNoException().isThrownBy(() -> service.validateProfessionalLimit(agendaCompany));
        }

        @Test
        @DisplayName("AGENDA already at limit (1 professional) — throws BadRequestException")
        void agendaAtLimit_throws() {
            when(assignmentRepository.countByCompanyIdAndIsActive(1L, true)).thenReturn(1);

            assertThatThrownBy(() -> service.validateProfessionalLimit(agendaCompany))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("plan Esencial");
        }

        @Test
        @DisplayName("ASISTENTE with 2 professionals — allows adding a 3rd")
        void asistenteWithTwoProfessionals_allows() {
            when(assignmentRepository.countByCompanyIdAndIsActive(2L, true)).thenReturn(2);

            assertThatNoException().isThrownBy(() -> service.validateProfessionalLimit(asistenteCompany));
        }

        @Test
        @DisplayName("ASISTENTE at limit (3 professionals) — throws BadRequestException")
        void asistenteAtLimit_throws() {
            when(assignmentRepository.countByCompanyIdAndIsActive(2L, true)).thenReturn(3);

            assertThatThrownBy(() -> service.validateProfessionalLimit(asistenteCompany))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("plan Asistente");
        }

        @Test
        @DisplayName("SECRETARIA with 9 professionals — allows adding a 10th")
        void secretariaWithNineProfessionals_allows() {
            when(assignmentRepository.countByCompanyIdAndIsActive(3L, true)).thenReturn(9);

            assertThatNoException().isThrownBy(() -> service.validateProfessionalLimit(secretariaCompany));
        }

        @Test
        @DisplayName("SECRETARIA at limit (10 professionals) — throws BadRequestException")
        void secretariaAtLimit_throws() {
            when(assignmentRepository.countByCompanyIdAndIsActive(3L, true)).thenReturn(10);

            assertThatThrownBy(() -> service.validateProfessionalLimit(secretariaCompany))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("plan Secretaria");
        }

        @Test
        @DisplayName("OFICINA with 100 professionals — never throws (unlimited)")
        void oficina_neverThrows() {
            // Should NOT call repo at all when plan is unlimited
            assertThatNoException().isThrownBy(() -> service.validateProfessionalLimit(oficinaCompany));

            verify(assignmentRepository, never()).countByCompanyIdAndIsActive(anyLong(), anyBoolean());
        }
    }

    // ──── validateAppointmentLimit ─────────────────────────────────────────────

    @Nested
    @DisplayName("validateAppointmentLimit")
    class ValidateAppointmentLimit {

        @Test
        @DisplayName("AGENDA with 49 appointments — allows creating one more")
        void agendaWith49Appointments_allows() {
            when(appointmentRepository.countScheduledByCompanyAndDateBetween(
                    eq(1L), any(LocalDate.class), any(LocalDate.class), isNull()))
                    .thenReturn(49L);

            assertThatNoException().isThrownBy(() -> service.validateAppointmentLimit(agendaCompany));
        }

        @Test
        @DisplayName("AGENDA at limit (50 appointments) — throws BadRequestException")
        void agendaAtLimit_throws() {
            when(appointmentRepository.countScheduledByCompanyAndDateBetween(
                    eq(1L), any(LocalDate.class), any(LocalDate.class), isNull()))
                    .thenReturn(50L);

            assertThatThrownBy(() -> service.validateAppointmentLimit(agendaCompany))
                    .isInstanceOf(BadRequestException.class)
                    .hasMessageContaining("50 turnos por mes");
        }

        @Test
        @DisplayName("ASISTENTE — never throws (unlimited)")
        void asistente_neverThrows() {
            assertThatNoException().isThrownBy(() -> service.validateAppointmentLimit(asistenteCompany));

            verify(appointmentRepository, never()).countScheduledByCompanyAndDateBetween(
                    anyLong(), any(), any(), any());
        }

        @Test
        @DisplayName("SECRETARIA — never throws (unlimited)")
        void secretaria_neverThrows() {
            assertThatNoException().isThrownBy(() -> service.validateAppointmentLimit(secretariaCompany));

            verify(appointmentRepository, never()).countScheduledByCompanyAndDateBetween(
                    anyLong(), any(), any(), any());
        }

        @Test
        @DisplayName("OFICINA — never throws (unlimited)")
        void oficina_neverThrows() {
            assertThatNoException().isThrownBy(() -> service.validateAppointmentLimit(oficinaCompany));

            verify(appointmentRepository, never()).countScheduledByCompanyAndDateBetween(
                    anyLong(), any(), any(), any());
        }
    }

    // ──── canAddProfessional ──────────────────────────────────────────────────

    @Nested
    @DisplayName("canAddProfessional")
    class CanAddProfessional {

        @Test
        @DisplayName("AGENDA with 0 professionals — returns true")
        void agendaWithZero_returnsTrue() {
            when(assignmentRepository.countByCompanyIdAndIsActive(1L, true)).thenReturn(0);

            assertThat(service.canAddProfessional(agendaCompany)).isTrue();
        }

        @Test
        @DisplayName("AGENDA at limit — returns false")
        void agendaAtLimit_returnsFalse() {
            when(assignmentRepository.countByCompanyIdAndIsActive(1L, true)).thenReturn(1);

            assertThat(service.canAddProfessional(agendaCompany)).isFalse();
        }

        @Test
        @DisplayName("OFICINA — always returns true (unlimited)")
        void oficina_alwaysTrue() {
            assertThat(service.canAddProfessional(oficinaCompany)).isTrue();

            verify(assignmentRepository, never()).countByCompanyIdAndIsActive(anyLong(), anyBoolean());
        }
    }

    // ──── getPlanLimits ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("getPlanLimits")
    class GetPlanLimits {

        @Test
        @DisplayName("Returns correct DTO with current usage for AGENDA plan")
        void agendaPlan_returnsCorrectDTO() {
            when(assignmentRepository.countByCompanyIdAndIsActive(1L, true)).thenReturn(1);
            when(appointmentRepository.countScheduledByCompanyAndDateBetween(
                    eq(1L), any(), any(), isNull())).thenReturn(30L);

            PlanLimitsDTO dto = service.getPlanLimits(agendaCompany);

            assertThat(dto.getPlan()).isEqualTo(SubscriptionPlan.ESENCIAL);
            assertThat(dto.getMaxProfessionals()).isEqualTo(1);
            assertThat(dto.getCurrentProfessionals()).isEqualTo(1);
            assertThat(dto.getMaxMonthlyAppointments()).isEqualTo(50);
            assertThat(dto.getCurrentMonthlyAppointments()).isEqualTo(30);
            assertThat(dto.isCanAddProfessional()).isFalse(); // at limit
            assertThat(dto.isCanCreateAppointment()).isTrue(); // 30 < 50
        }

        @Test
        @DisplayName("Returns correct DTO for ASISTENTE plan")
        void asistentePlan_returnsCorrectDTO() {
            when(assignmentRepository.countByCompanyIdAndIsActive(2L, true)).thenReturn(2);
            when(appointmentRepository.countScheduledByCompanyAndDateBetween(
                    eq(2L), any(), any(), isNull())).thenReturn(120L);

            PlanLimitsDTO dto = service.getPlanLimits(asistenteCompany);

            assertThat(dto.getPlan()).isEqualTo(SubscriptionPlan.ASISTENTE);
            assertThat(dto.getMaxProfessionals()).isEqualTo(3);
            assertThat(dto.getCurrentProfessionals()).isEqualTo(2);
            assertThat(dto.getMaxMonthlyAppointments()).isEqualTo(Integer.MAX_VALUE);
            assertThat(dto.isCanAddProfessional()).isTrue(); // 2 < 3
            assertThat(dto.isCanCreateAppointment()).isTrue(); // unlimited
        }

        @Test
        @DisplayName("Returns correct DTO for SECRETARIA plan")
        void secretariaPlan_returnsCorrectDTO() {
            when(assignmentRepository.countByCompanyIdAndIsActive(3L, true)).thenReturn(10);
            when(appointmentRepository.countScheduledByCompanyAndDateBetween(
                    eq(3L), any(), any(), isNull())).thenReturn(500L);

            PlanLimitsDTO dto = service.getPlanLimits(secretariaCompany);

            assertThat(dto.getPlan()).isEqualTo(SubscriptionPlan.SECRETARIA);
            assertThat(dto.getMaxProfessionals()).isEqualTo(10);
            assertThat(dto.getCurrentProfessionals()).isEqualTo(10);
            assertThat(dto.isCanAddProfessional()).isFalse(); // at limit
            assertThat(dto.isCanCreateAppointment()).isTrue(); // unlimited
        }
    }
}

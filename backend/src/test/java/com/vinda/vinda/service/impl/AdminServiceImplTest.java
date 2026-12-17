package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.admin.AdminSearchResultDTO;
import com.vinda.vinda.model.dto.admin.AdminStatsDTO;
import com.vinda.vinda.model.dto.admin.AdminSuspendCompanyRequestDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.dto.admin.AdminCompanyDetailDTO;
import com.vinda.vinda.repository.*;
import com.vinda.vinda.service.AdminAuditLogService;
import com.vinda.vinda.service.AdminFinanceService;
import com.vinda.vinda.service.PasswordResetService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests for AdminServiceImpl.
 *
 * Covers:
 * - getStats() verifies count aggregation
 * - suspendCompany() cascades: deactivates company + available slots + booked appointments
 * - reactivateCompany() sets isActive=true and logs the action
 * - search() returns results for users and companies
 * - suspendCompany_CompanyNotFound throws EntityNotFoundException
 */
@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("AdminServiceImpl — Unit Tests")
class AdminServiceImplTest {

    @Mock private UserAccountRepository userAccountRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Mock private AdminAuditLogRepository adminAuditLogRepository;
    @Mock private AdminAuditLogService adminAuditLogService;
    @Mock private PasswordResetService passwordResetService;
    @Mock private AdminFinanceService adminFinanceService;

    @InjectMocks
    private AdminServiceImpl service;

    private UserAccount admin;
    private Company company;

    @BeforeEach
    void setUp() {
        admin = new UserAccount();
        admin.setId(1L);
        admin.setEmail("admin@vinda.app");

        company = new Company();
        company.setId(10L);
        company.setName("Test Gym");
        company.setIsActive(true);
        company.setSubscriptionPlan(SubscriptionPlan.ESENCIAL);
        company.setCreatedAt(LocalDateTime.now().minusDays(60));

        // Stub AdminFinanceService for any test that triggers buildCompanyDetail
        when(adminFinanceService.getCompanyFinancialSummary(anyLong()))
                .thenReturn(AdminCompanyDetailDTO.AdminCompanyFinancialSummaryDTO.builder().build());
    }

    // ──────────────────────────────────────────────────────────────────────────
    // getStats
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("getStats")
    class GetStats {

        @Test
        @DisplayName("getStats_ReturnsAggregatedCountsFromRepositories")
        void getStats_ReturnsAggregatedCountsFromRepositories() {
            when(userAccountRepository.count()).thenReturn(100L);
            when(companyRepository.count()).thenReturn(20L);
            when(companyRepository.countByIsActiveTrue()).thenReturn(18L);
            when(appointmentRepository.countByDateExcludingAvailable(any())).thenReturn(5L);
            when(appointmentRepository.countByDateBetweenExcludingAvailable(any(), any())).thenReturn(30L, 120L);
            when(userAccountRepository.countCreatedSince(any())).thenReturn(10L);
            when(companyRepository.countCreatedSince(any())).thenReturn(2L);

            AdminStatsDTO stats = service.getStats();

            assertThat(stats.getTotalUsers()).isEqualTo(100L);
            assertThat(stats.getTotalCompanies()).isEqualTo(20L);
            assertThat(stats.getActiveCompanies()).isEqualTo(18L);
            assertThat(stats.getTotalAppointmentsToday()).isEqualTo(5L);
            assertThat(stats.getNewUsersThisWeek()).isEqualTo(10L);
            assertThat(stats.getNewCompaniesThisWeek()).isEqualTo(2L);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // suspendCompany
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("suspendCompany")
    class SuspendCompany {

        @Test
        @DisplayName("suspendCompany_DeactivatesCompanyAndAvailableSlots_WhenCancelFalse")
        void suspendCompany_DeactivatesCompanyAndAvailableSlots_WhenCancelFalse() {
            // Arrange
            AdminSuspendCompanyRequestDTO request = new AdminSuspendCompanyRequestDTO("fraud", false);

            Appointment availableSlot = new Appointment();
            availableSlot.setId(100L);
            availableSlot.setIsActive(true);
            availableSlot.setStatus(AppointmentStatus.AVAILABLE);

            when(companyRepository.findById(10L)).thenReturn(Optional.of(company));
            when(appointmentRepository.findFutureAvailableByCompany(eq(10L), any(LocalDate.class)))
                    .thenReturn(List.of(availableSlot));
            when(branchRepository.findByCompany(company)).thenReturn(List.of());
            when(serviceRepository.findByCompany(company)).thenReturn(List.of());
            when(professionalProfileRepository.findByCompany(company)).thenReturn(List.of());
            when(appointmentRepository.countByCompanyAndDateAfter(anyLong(), any())).thenReturn(0L);
            when(appointmentRepository.findLastActivityDateByCompany(anyLong())).thenReturn(null);

            // Act
            service.suspendCompany(10L, request, admin, "1.2.3.4");

            // Assert: company deactivated
            assertThat(company.getIsActive()).isFalse();
            verify(companyRepository).save(company);

            // Assert: available slot deactivated
            assertThat(availableSlot.getIsActive()).isFalse();
            verify(appointmentRepository).saveAll(List.of(availableSlot));

            // Assert: future booked NOT queried when cancelFutureAppointments=false
            verify(appointmentRepository, never()).findFutureBookedByCompany(anyLong(), any());

            // Assert: audit log recorded via logWithDetails (ADMIN-01: ObjectMapper serialization, not raw string).
            verify(adminAuditLogService).logWithDetails(eq(admin), eq("SUSPEND_COMPANY"), eq("COMPANY"),
                    eq(10L), any(Map.class), eq("1.2.3.4"));
        }

        @Test
        @DisplayName("suspendCompany_CancelsFutureBookings_WhenCancelFutureTrue")
        void suspendCompany_CancelsFutureBookings_WhenCancelFutureTrue() {
            // Arrange
            AdminSuspendCompanyRequestDTO request = new AdminSuspendCompanyRequestDTO("policy", true);

            Appointment bookedAppt = new Appointment();
            bookedAppt.setId(200L);
            bookedAppt.setStatus(AppointmentStatus.CONFIRMED);

            when(companyRepository.findById(10L)).thenReturn(Optional.of(company));
            when(appointmentRepository.findFutureAvailableByCompany(eq(10L), any())).thenReturn(List.of());
            when(appointmentRepository.findFutureBookedByCompany(eq(10L), any(LocalDate.class)))
                    .thenReturn(List.of(bookedAppt));
            when(branchRepository.findByCompany(company)).thenReturn(List.of());
            when(serviceRepository.findByCompany(company)).thenReturn(List.of());
            when(professionalProfileRepository.findByCompany(company)).thenReturn(List.of());
            when(appointmentRepository.countByCompanyAndDateAfter(anyLong(), any())).thenReturn(0L);
            when(appointmentRepository.findLastActivityDateByCompany(anyLong())).thenReturn(null);

            // Act
            service.suspendCompany(10L, request, admin, "1.2.3.4");

            // Assert: booked appointment cancelled
            assertThat(bookedAppt.getStatus()).isEqualTo(AppointmentStatus.CANCELLED);
            assertThat(bookedAppt.getCancellationReason()).isEqualTo("Empresa suspendida por la plataforma");
            assertThat(bookedAppt.getCancelledAt()).isNotNull();

            // Verify the list was saved
            verify(appointmentRepository).saveAll(List.of(bookedAppt));
        }

        @Test
        @DisplayName("suspendCompany_ThrowsEntityNotFoundException_WhenCompanyNotFound")
        void suspendCompany_ThrowsEntityNotFoundException_WhenCompanyNotFound() {
            when(companyRepository.findById(999L)).thenReturn(Optional.empty());

            AdminSuspendCompanyRequestDTO request = new AdminSuspendCompanyRequestDTO(null, false);

            assertThatThrownBy(() -> service.suspendCompany(999L, request, admin, "1.2.3.4"))
                    .isInstanceOf(EntityNotFoundException.class);
        }

        @Test
        @DisplayName("suspendCompany_NoAvailableSlots_DoesNotCallSaveAll")
        void suspendCompany_NoAvailableSlots_DoesNotCallSaveAll() {
            AdminSuspendCompanyRequestDTO request = new AdminSuspendCompanyRequestDTO(null, false);

            when(companyRepository.findById(10L)).thenReturn(Optional.of(company));
            when(appointmentRepository.findFutureAvailableByCompany(eq(10L), any())).thenReturn(List.of());
            when(branchRepository.findByCompany(company)).thenReturn(List.of());
            when(serviceRepository.findByCompany(company)).thenReturn(List.of());
            when(professionalProfileRepository.findByCompany(company)).thenReturn(List.of());
            when(appointmentRepository.countByCompanyAndDateAfter(anyLong(), any())).thenReturn(0L);
            when(appointmentRepository.findLastActivityDateByCompany(anyLong())).thenReturn(null);

            service.suspendCompany(10L, request, admin, "1.2.3.4");

            // saveAll should NOT be called if there are no slots to deactivate
            verify(appointmentRepository, never()).saveAll(anyList());
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // reactivateCompany
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("reactivateCompany")
    class ReactivateCompany {

        @Test
        @DisplayName("reactivateCompany_SetsIsActiveTrueAndLogsAction")
        void reactivateCompany_SetsIsActiveTrueAndLogsAction() {
            company.setIsActive(false);

            when(companyRepository.findById(10L)).thenReturn(Optional.of(company));
            when(branchRepository.findByCompany(company)).thenReturn(List.of());
            when(serviceRepository.findByCompany(company)).thenReturn(List.of());
            when(professionalProfileRepository.findByCompany(company)).thenReturn(List.of());
            when(appointmentRepository.countByCompanyAndDateAfter(anyLong(), any())).thenReturn(0L);
            when(appointmentRepository.findLastActivityDateByCompany(anyLong())).thenReturn(null);

            service.reactivateCompany(10L, admin, "10.0.0.1");

            assertThat(company.getIsActive()).isTrue();
            verify(companyRepository).save(company);
            verify(adminAuditLogService).log(eq(admin), eq("REACTIVATE_COMPANY"), eq("COMPANY"),
                    eq(10L), isNull(), eq("10.0.0.1"));
        }

        @Test
        @DisplayName("reactivateCompany_ThrowsEntityNotFoundException_WhenCompanyNotFound")
        void reactivateCompany_ThrowsEntityNotFoundException_WhenCompanyNotFound() {
            when(companyRepository.findById(404L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.reactivateCompany(404L, admin, "1.1.1.1"))
                    .isInstanceOf(EntityNotFoundException.class);
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // search
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("search")
    class Search {

        @Test
        @DisplayName("search_BlankQuery_ReturnsEmptyLists")
        void search_BlankQuery_ReturnsEmptyLists() {
            AdminSearchResultDTO result = service.search("   ");

            assertThat(result.getUsers()).isEmpty();
            assertThat(result.getCompanies()).isEmpty();
            verifyNoInteractions(userAccountRepository);
            verifyNoInteractions(companyRepository);
        }

        @Test
        @DisplayName("search_NullQuery_ReturnsEmptyLists")
        void search_NullQuery_ReturnsEmptyLists() {
            AdminSearchResultDTO result = service.search(null);

            assertThat(result.getUsers()).isEmpty();
            assertThat(result.getCompanies()).isEmpty();
        }

        @Test
        @DisplayName("search_ValidQuery_QueriesUsersAndCompanies")
        void search_ValidQuery_QueriesUsersAndCompanies() {
            UserAccount user = new UserAccount();
            user.setId(5L);
            user.setEmail("john@example.com");
            user.setFullName("John Doe");

            Company comp = new Company();
            comp.setId(3L);
            comp.setName("John's Barbershop");
            comp.setSubscriptionPlan(SubscriptionPlan.ESENCIAL);
            comp.setIsActive(true);

            when(userAccountRepository.searchForAdmin(eq("john"), any(Pageable.class)))
                    .thenReturn(List.of(user));
            when(companyRepository.searchForAdmin(eq("john"), any(Pageable.class)))
                    .thenReturn(List.of(comp));

            AdminSearchResultDTO result = service.search("john");

            assertThat(result.getUsers()).hasSize(1);
            assertThat(result.getUsers().get(0).getEmail()).isEqualTo("john@example.com");
            assertThat(result.getCompanies()).hasSize(1);
            assertThat(result.getCompanies().get(0).getName()).isEqualTo("John's Barbershop");
        }

        @Test
        @DisplayName("search_NoResults_ReturnsEmptyLists")
        void search_NoResults_ReturnsEmptyLists() {
            when(userAccountRepository.searchForAdmin(eq("xyz"), any(Pageable.class)))
                    .thenReturn(List.of());
            when(companyRepository.searchForAdmin(eq("xyz"), any(Pageable.class)))
                    .thenReturn(List.of());

            AdminSearchResultDTO result = service.search("xyz");

            assertThat(result.getUsers()).isEmpty();
            assertThat(result.getCompanies()).isEmpty();
        }
    }

    // ──────────────────────────────────────────────────────────────────────────
    // toggleActive
    // ──────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("toggleActive")
    class ToggleActive {

        @Test
        @DisplayName("toggleActive_ThrowsIllegalArgumentException_WhenAdminTargetsSelf")
        void toggleActive_ThrowsIllegalArgumentException_WhenAdminTargetsSelf() {
            // Admin (id=1) tries to toggle their own account
            assertThatThrownBy(() -> service.toggleActive(1L, admin, "127.0.0.1"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("propia cuenta");
        }

        @Test
        @DisplayName("toggleActive_TogglesSuccessfully_WhenTargetIsDifferentUser")
        void toggleActive_TogglesSuccessfully_WhenTargetIsDifferentUser() {
            UserAccount targetUser = new UserAccount();
            targetUser.setId(50L);
            targetUser.setEmail("user@test.com");
            targetUser.setFullName("Test User");
            targetUser.setIsActive(true);
            targetUser.setCreatedAt(LocalDateTime.now());

            when(userAccountRepository.findById(50L)).thenReturn(Optional.of(targetUser));
            when(userRoleAssignmentRepository.findByUserAccount(targetUser)).thenReturn(List.of());

            service.toggleActive(50L, admin, "127.0.0.1");

            // Should have toggled from active to inactive
            assertThat(targetUser.getIsActive()).isFalse();
            verify(userAccountRepository).save(targetUser);
            verify(adminAuditLogService).log(eq(admin), eq("TOGGLE_USER_ACTIVE"), eq("USER"),
                    eq(50L), anyString(), eq("127.0.0.1"));
        }
    }
}

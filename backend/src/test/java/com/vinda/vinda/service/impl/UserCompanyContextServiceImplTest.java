package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * Unit tests for UserCompanyContextServiceImpl.
 *
 * Critical: This service is the multi-tenant foundation. Every request uses it to determine
 * which company a user belongs to. A bug here means cross-tenant data leakage (R-04).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserCompanyContextServiceImpl — Multi-Tenant Foundation")
class UserCompanyContextServiceImplTest {

    @Mock
    private UserRoleAssignmentRepository userRoleAssignmentRepository;

    @InjectMocks
    private UserCompanyContextServiceImpl service;

    private UserAccount userA;
    private UserAccount userB;
    private Company companyA;
    private Company companyB;
    private UserRoleAssignment ownerAssignmentA;
    private UserRoleAssignment ownerAssignmentB;

    @BeforeEach
    void setUp() {
        userA = UserAccount.builder().id(1L).email("user-a@test.com").role(com.vinda.vinda.model.enums.AccountRole.USER).build();
        userB = UserAccount.builder().id(2L).email("user-b@test.com").role(com.vinda.vinda.model.enums.AccountRole.USER).build();

        companyA = Company.builder().id(10L).name("Gym A").isActive(true).build();
        companyB = Company.builder().id(20L).name("Gym B").isActive(true).build();

        ownerAssignmentA = UserRoleAssignment.builder()
                .id(100L).userAccount(userA).company(companyA)
                .role(UserRole.OWNER) // refactor 2026-04-27: revert sed mistake — UserRoleAssignment.role is intra-empresa
                .isActive(true).build();

        ownerAssignmentB = UserRoleAssignment.builder()
                .id(200L).userAccount(userB).company(companyB)
                .role(UserRole.OWNER) // refactor 2026-04-27: revert sed mistake — UserRoleAssignment.role is intra-empresa
                .isActive(true).build();
    }

    // ──── getOwnerCompany ──────────────────────────────────────────────────────

    @Nested
    @DisplayName("getOwnerCompany")
    class GetOwnerCompany {

        @Test
        @DisplayName("Returns company when user is owner")
        void returnsCompany_whenUserIsOwner() {
            when(userRoleAssignmentRepository.findByUserAccountAndRole(userA, UserRole.OWNER))
                    .thenReturn(List.of(ownerAssignmentA));

            Optional<Company> result = service.getOwnerCompany(userA);

            assertThat(result).isPresent();
            assertThat(result.get().getId()).isEqualTo(companyA.getId());
        }

        @Test
        @DisplayName("Returns empty when user has no OWNER assignment")
        void returnsEmpty_whenUserIsNotOwner() {
            when(userRoleAssignmentRepository.findByUserAccountAndRole(userA, UserRole.OWNER))
                    .thenReturn(Collections.emptyList());

            Optional<Company> result = service.getOwnerCompany(userA);

            assertThat(result).isEmpty();
        }

        @Test
        @DisplayName("User A does NOT get Company B — tenant isolation")
        void tenantIsolation_userACannotGetCompanyB() {
            when(userRoleAssignmentRepository.findByUserAccountAndRole(userA, UserRole.OWNER))
                    .thenReturn(List.of(ownerAssignmentA)); // only A, not B

            Optional<Company> result = service.getOwnerCompany(userA);

            assertThat(result).isPresent();
            assertThat(result.get().getId()).isNotEqualTo(companyB.getId());
        }
    }

    // ──── hasRole ─────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("hasRole")
    class HasRole {

        @Test
        @DisplayName("Returns true when user has active role in company")
        void returnsTrue_whenActiveAssignmentExists() {
            when(userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(userA, companyA, UserRole.OWNER))
                    .thenReturn(Optional.of(ownerAssignmentA));

            assertThat(service.hasRole(userA, companyA, UserRole.OWNER)).isTrue();
        }

        @Test
        @DisplayName("Returns false when assignment is inactive (deactivated)")
        void returnsFalse_whenAssignmentIsInactive() {
            UserRoleAssignment inactive = UserRoleAssignment.builder()
                    .id(101L).userAccount(userA).company(companyA)
                    .role(UserRole.OWNER) // refactor 2026-04-27: revert sed mistake — UserRoleAssignment.role is intra-empresa
                .isActive(false).build();

            when(userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(userA, companyA, UserRole.PROFESSIONAL))
                    .thenReturn(Optional.of(inactive));

            assertThat(service.hasRole(userA, companyA, UserRole.PROFESSIONAL)).isFalse();
        }

        @Test
        @DisplayName("Returns false when no assignment exists")
        void returnsFalse_whenNoAssignment() {
            when(userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(userA, companyA, UserRole.SUPERVISOR))
                    .thenReturn(Optional.empty());

            assertThat(service.hasRole(userA, companyA, UserRole.SUPERVISOR)).isFalse();
        }

        @Test
        @DisplayName("Cross-tenant: user of Company A does not have role in Company B")
        void returnsFalse_crossTenantCheck() {
            when(userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(userA, companyB, UserRole.OWNER))
                    .thenReturn(Optional.empty());

            assertThat(service.hasRole(userA, companyB, UserRole.OWNER)).isFalse();
        }
    }

    // ──── isOwner / isSupervisor ───────────────────────────────────────────────

    @Nested
    @DisplayName("isOwner and isSupervisor")
    class ConvenienceMethods {

        @Test
        @DisplayName("isOwner returns true for the owner")
        void isOwner_returnsTrue() {
            when(userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(userA, companyA, UserRole.OWNER))
                    .thenReturn(Optional.of(ownerAssignmentA));

            assertThat(service.isOwner(userA, companyA)).isTrue();
        }

        @Test
        @DisplayName("isOwner returns false for non-owner user")
        void isOwner_returnsFalse_forNonOwner() {
            when(userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(userB, companyA, UserRole.OWNER))
                    .thenReturn(Optional.empty());

            assertThat(service.isOwner(userB, companyA)).isFalse();
        }

        @Test
        @DisplayName("isSupervisor returns true for supervisor")
        void isSupervisor_returnsTrue() {
            UserRoleAssignment supervisorAssignment = UserRoleAssignment.builder()
                    .id(300L).userAccount(userB).company(companyA)
                    .role(UserRole.OWNER) // refactor 2026-04-27: revert sed mistake — UserRoleAssignment.role is intra-empresa
                .isActive(true).build();

            when(userRoleAssignmentRepository.findByUserAccountAndCompanyAndRole(userB, companyA, UserRole.SUPERVISOR))
                    .thenReturn(Optional.of(supervisorAssignment));

            assertThat(service.isSupervisor(userB, companyA)).isTrue();
        }
    }

    // ──── getCompaniesByRole ──────────────────────────────────────────────────

    @Nested
    @DisplayName("getCompaniesByRole")
    class GetCompaniesByRole {

        @Test
        @DisplayName("Returns only active assignments")
        void returnsOnlyActiveCompanies() {
            UserRoleAssignment inactiveAssignment = UserRoleAssignment.builder()
                    .id(102L).userAccount(userA).company(companyB)
                    .role(UserRole.OWNER) // refactor 2026-04-27: revert sed mistake — UserRoleAssignment.role is intra-empresa
                .isActive(false).build();
            UserRoleAssignment activeAssignment = UserRoleAssignment.builder()
                    .id(103L).userAccount(userA).company(companyA)
                    .role(UserRole.OWNER) // refactor 2026-04-27: revert sed mistake — UserRoleAssignment.role is intra-empresa
                .isActive(true).build();

            when(userRoleAssignmentRepository.findByUserAccountAndRole(userA, UserRole.PROFESSIONAL))
                    .thenReturn(List.of(activeAssignment, inactiveAssignment));

            List<Company> result = service.getCompaniesByRole(userA, UserRole.PROFESSIONAL);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getId()).isEqualTo(companyA.getId());
        }

        @Test
        @DisplayName("Returns empty list when user has no assignments for that role")
        void returnsEmpty_whenNoAssignments() {
            when(userRoleAssignmentRepository.findByUserAccountAndRole(userA, UserRole.PROFESSIONAL))
                    .thenReturn(Collections.emptyList());

            List<Company> result = service.getCompaniesByRole(userA, UserRole.PROFESSIONAL);

            assertThat(result).isEmpty();
        }
    }
}

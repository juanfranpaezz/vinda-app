package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.validator.UserRoleAssignmentValidator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for UserRoleAssignmentServiceImpl.
 *
 * Critical: Role assignments control who can access what in each company.
 * A bug here means unauthorized access or broken role management.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("UserRoleAssignmentServiceImpl — Role Assignment Management")
class UserRoleAssignmentServiceImplTest {

    @Mock
    private UserRoleAssignmentRepository assignmentRepository;

    @Mock
    private UserRoleAssignmentValidator validator;

    @InjectMocks
    private UserRoleAssignmentServiceImpl service;

    private UserAccount user;
    private Company company;
    private UserRoleAssignment activeAssignment;
    private UserRoleAssignment inactiveAssignment;

    @BeforeEach
    void setUp() {
        user = UserAccount.builder().id(1L).email("user@test.com").role(com.vinda.vinda.model.enums.AccountRole.USER).build();
        company = Company.builder().id(10L).name("Gym").isActive(true).build();

        activeAssignment = UserRoleAssignment.builder()
                .id(100L).userAccount(user).company(company)
                .role(UserRole.OWNER) // refactor 2026-04-27: revert sed mistake — UserRoleAssignment.role is intra-empresa
                .isActive(true).build();

        inactiveAssignment = UserRoleAssignment.builder()
                .id(101L).userAccount(user).company(company)
                .role(UserRole.OWNER) // refactor 2026-04-27: revert sed mistake — UserRoleAssignment.role is intra-empresa
                .isActive(false).build();
    }

    // ──── create ──────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("create")
    class Create {

        @Test
        @DisplayName("Creates assignment with isActive=true")
        void createsActiveAssignment() {
            // Refactor 2026-04-27: mock debe retornar assignment con el rol correcto, no activeAssignment (que tiene OWNER)
            when(assignmentRepository.save(any(UserRoleAssignment.class))).thenAnswer(inv -> inv.getArgument(0));

            UserRoleAssignment result = service.create(user, company, UserRole.PROFESSIONAL);

            assertThat(result).isNotNull();
            assertThat(result.getRole()).isEqualTo(UserRole.PROFESSIONAL);
            verify(validator).validateCreation(user, company, UserRole.PROFESSIONAL);
            verify(assignmentRepository).save(any(UserRoleAssignment.class));
        }

        @Test
        @DisplayName("Delegates validation to UserRoleAssignmentValidator before saving")
        void callsValidatorBeforeSave() {
            when(assignmentRepository.save(any())).thenReturn(activeAssignment);

            service.create(user, company, UserRole.OWNER);

            // Verify validator called before save (in order)
            var inOrder = inOrder(validator, assignmentRepository);
            inOrder.verify(validator).validateCreation(user, company, UserRole.OWNER);
            inOrder.verify(assignmentRepository).save(any());
        }

        @Test
        @DisplayName("Propagates InvalidEntityException from validator (duplicate assignment)")
        void propagatesValidationException() {
            doThrow(new InvalidEntityException("UserRoleAssignment", "User already has this role in this company"))
                    .when(validator).validateCreation(user, company, UserRole.PROFESSIONAL);

            assertThatThrownBy(() -> service.create(user, company, UserRole.PROFESSIONAL))
                    .isInstanceOf(InvalidEntityException.class)
                    .hasMessageContaining("already has this role");

            verify(assignmentRepository, never()).save(any());
        }
    }

    // ──── hasRoleInCompany ────────────────────────────────────────────────────

    @Nested
    @DisplayName("hasRoleInCompany")
    class HasRoleInCompany {

        @Test
        @DisplayName("Returns true when active assignment exists")
        void returnsTrue_whenActiveAssignment() {
            when(assignmentRepository.findByUserAccountAndCompanyAndRole(user, company, UserRole.PROFESSIONAL))
                    .thenReturn(Optional.of(activeAssignment));

            assertThat(service.hasRoleInCompany(user, company, UserRole.PROFESSIONAL)).isTrue();
        }

        @Test
        @DisplayName("Returns false when assignment is inactive")
        void returnsFalse_whenInactiveAssignment() {
            when(assignmentRepository.findByUserAccountAndCompanyAndRole(user, company, UserRole.PROFESSIONAL))
                    .thenReturn(Optional.of(inactiveAssignment));

            assertThat(service.hasRoleInCompany(user, company, UserRole.PROFESSIONAL)).isFalse();
        }

        @Test
        @DisplayName("Returns false when no assignment exists")
        void returnsFalse_whenNoAssignment() {
            when(assignmentRepository.findByUserAccountAndCompanyAndRole(user, company, UserRole.OWNER))
                    .thenReturn(Optional.empty());

            assertThat(service.hasRoleInCompany(user, company, UserRole.OWNER)).isFalse();
        }
    }

    // ──── deactivate ──────────────────────────────────────────────────────────

    @Nested
    @DisplayName("deactivate")
    class Deactivate {

        @Test
        @DisplayName("Deactivating sets isActive=false and saves")
        void setsIsActiveFalse() {
            when(assignmentRepository.findById(100L)).thenReturn(Optional.of(activeAssignment));
            when(assignmentRepository.save(any())).thenReturn(activeAssignment);

            service.deactivate(100L);

            assertThat(activeAssignment.getIsActive()).isFalse();
            verify(assignmentRepository).save(activeAssignment);
        }

        @Test
        @DisplayName("Throws EntityNotFoundException when assignment not found")
        void throwsNotFound_whenMissing() {
            when(assignmentRepository.findById(999L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.deactivate(999L))
                    .isInstanceOf(EntityNotFoundException.class);
        }
    }

    // ──── activate ────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("activate")
    class Activate {

        @Test
        @DisplayName("Activating sets isActive=true and saves")
        void setsIsActiveTrue() {
            when(assignmentRepository.findById(101L)).thenReturn(Optional.of(inactiveAssignment));
            when(assignmentRepository.save(any())).thenReturn(inactiveAssignment);

            service.activate(101L);

            assertThat(inactiveAssignment.getIsActive()).isTrue();
            verify(assignmentRepository).save(inactiveAssignment);
        }

        @Test
        @DisplayName("Throws EntityNotFoundException when assignment not found")
        void throwsNotFound_whenMissing() {
            when(assignmentRepository.findById(999L)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.activate(999L))
                    .isInstanceOf(EntityNotFoundException.class);
        }
    }

    // ──── findActiveByUserAccount ─────────────────────────────────────────────

    @Nested
    @DisplayName("findActiveByUserAccount")
    class FindActiveByUserAccount {

        @Test
        @DisplayName("Returns only active assignments for the user")
        void returnsOnlyActiveAssignments() {
            when(assignmentRepository.findByUserAccountAndIsActiveTrue(user))
                    .thenReturn(List.of(activeAssignment));

            List<UserRoleAssignment> result = service.findActiveByUserAccount(user);

            assertThat(result).hasSize(1);
            assertThat(result.get(0).getIsActive()).isTrue();
        }
    }
}

package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AccessControlService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.*;

/**
 * Unit tests for RoleHierarchyValidatorImpl.
 *
 * Critical: This is the authorization core. A bug here allows privilege escalation.
 * Tests ensure: OWNER can access, CLIENT cannot, cross-tenant access is rejected.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("RoleHierarchyValidatorImpl — Authorization Core")
class RoleHierarchyValidatorImplTest {

    @Mock
    private AccessControlService accessControlService;

    @InjectMocks
    private RoleHierarchyValidatorImpl validator;

    private UserAccount ownerUser;
    private UserAccount clientUser;
    private UserAccount supervisorUser;
    private Company company;
    private Company otherCompany;

    @BeforeEach
    void setUp() {
        ownerUser = UserAccount.builder().id(1L).email("owner@test.com").role(com.vinda.vinda.model.enums.AccountRole.USER).build();
        clientUser = UserAccount.builder().id(2L).email("client@test.com").role(com.vinda.vinda.model.enums.AccountRole.USER).build();
        supervisorUser = UserAccount.builder().id(3L).email("supervisor@test.com").role(com.vinda.vinda.model.enums.AccountRole.USER).build();

        company = Company.builder().id(10L).name("Test Gym").isActive(true).build();
        otherCompany = Company.builder().id(20L).name("Other Gym").isActive(true).build();
    }

    // ──── validateCompanyAccess ────────────────────────────────────────────────

    @Nested
    @DisplayName("validateCompanyAccess")
    class ValidateCompanyAccess {

        @Test
        @DisplayName("OWNER accessing own company — no exception thrown")
        void ownerAccessOwnCompany_passes() {
            when(accessControlService.hasRoleOrHigher(ownerUser, company, UserRole.OWNER))
                    .thenReturn(true);

            assertThatNoException().isThrownBy(() ->
                    validator.validateCompanyAccess(ownerUser, company, UserRole.OWNER));
        }

        @Test
        @DisplayName("CLIENT trying OWNER access — throws UnauthorizedException")
        void clientTriesOwnerAccess_throws() {
            when(accessControlService.hasRoleOrHigher(clientUser, company, UserRole.OWNER))
                    .thenReturn(false);

            assertThatThrownBy(() -> validator.validateCompanyAccess(clientUser, company, UserRole.OWNER))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessageContaining("No tienes permiso");
        }

        @Test
        @DisplayName("CLIENT trying SUPERVISOR access — throws UnauthorizedException")
        void clientTriesSupervisorAccess_throws() {
            when(accessControlService.hasRoleOrHigher(clientUser, company, UserRole.SUPERVISOR))
                    .thenReturn(false);

            assertThatThrownBy(() -> validator.validateCompanyAccess(clientUser, company, UserRole.SUPERVISOR))
                    .isInstanceOf(UnauthorizedException.class);
        }

        @Test
        @DisplayName("SUPERVISOR accessing own company with SUPERVISOR requirement — passes")
        void supervisorMeetsRequirement_passes() {
            when(accessControlService.hasRoleOrHigher(supervisorUser, company, UserRole.SUPERVISOR))
                    .thenReturn(true);

            assertThatNoException().isThrownBy(() ->
                    validator.validateCompanyAccess(supervisorUser, company, UserRole.SUPERVISOR));
        }

        @Test
        @DisplayName("OWNER of Company A trying to access Company B — throws UnauthorizedException")
        void crossTenantAccess_throws() {
            when(accessControlService.hasRoleOrHigher(ownerUser, otherCompany, UserRole.OWNER))
                    .thenReturn(false); // ownerUser has no role in otherCompany

            assertThatThrownBy(() -> validator.validateCompanyAccess(ownerUser, otherCompany, UserRole.OWNER))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessageContaining("No tienes permiso");
        }
    }

    // ──── validateUserOwnership ────────────────────────────────────────────────

    @Nested
    @DisplayName("validateUserOwnership")
    class ValidateUserOwnership {

        @Test
        @DisplayName("User accessing their own resource — passes")
        void ownResource_passes() {
            assertThatNoException().isThrownBy(() ->
                    validator.validateUserOwnership(ownerUser, ownerUser.getId()));
        }

        @Test
        @DisplayName("User accessing another user's resource — throws UnauthorizedException")
        void otherUserResource_throws() {
            assertThatThrownBy(() -> validator.validateUserOwnership(clientUser, ownerUser.getId()))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessageContaining("No tienes permiso para acceder a este recurso");
        }
    }

    // ──── validateProfessionalResourceAccess ──────────────────────────────────

    @Nested
    @DisplayName("validateProfessionalResourceAccess")
    class ValidateProfessionalResourceAccess {

        @Test
        @DisplayName("Professional accessing own resources — passes (self-access shortcut)")
        void professionalSelfAccess_passes() {
            assertThatNoException().isThrownBy(() ->
                    validator.validateProfessionalResourceAccess(ownerUser, company, ownerUser));

            // Should NOT call accessControlService — self access is resolved before that
            verify(accessControlService, never()).hasRoleOrHigher(any(), any(), any());
        }

        @Test
        @DisplayName("SUPERVISOR accessing professional resources — passes")
        void supervisorAccessesProfessional_passes() {
            when(accessControlService.hasRoleOrHigher(supervisorUser, company, UserRole.SUPERVISOR))
                    .thenReturn(true);

            assertThatNoException().isThrownBy(() ->
                    validator.validateProfessionalResourceAccess(supervisorUser, company, ownerUser));
        }

        @Test
        @DisplayName("CLIENT trying to access another professional's resources — throws")
        void clientAccessesProfessionalResources_throws() {
            when(accessControlService.hasRoleOrHigher(clientUser, company, UserRole.SUPERVISOR))
                    .thenReturn(false);

            assertThatThrownBy(() ->
                    validator.validateProfessionalResourceAccess(clientUser, company, ownerUser))
                    .isInstanceOf(UnauthorizedException.class)
                    .hasMessageContaining("No tienes permiso para acceder a los recursos del profesional");
        }
    }
}

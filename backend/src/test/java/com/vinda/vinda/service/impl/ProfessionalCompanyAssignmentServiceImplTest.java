package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.service.EntitlementService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Unit tests para {@link ProfessionalCompanyAssignmentServiceImpl} — gate
 * {@code MAX_PROFESIONALES} via {@link EntitlementService} (Pricing V4 D6.1 — 2026-04-28).
 *
 * <p>Foco: confirmar que se migró de {@code PlanLimitService.validateProfessionalLimit}
 * (deprecado) a {@code EntitlementService.enforce(ADD_PROFESSIONAL)}, y que el deny
 * aborta la transacción antes de cualquier persistencia o creación de UserRoleAssignment.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProfessionalCompanyAssignmentServiceImpl — gate ADD_PROFESSIONAL")
class ProfessionalCompanyAssignmentServiceImplTest {

    @Mock private ProfessionalCompanyAssignmentRepository assignmentRepository;
    @Mock private ProfessionalRoomAssignmentRepository praRepository;
    @Mock private UserRoleAssignmentService userRoleAssignmentService;
    @Mock private EntitlementService entitlementService;

    @InjectMocks private ProfessionalCompanyAssignmentServiceImpl service;

    private Company esencialCompany;
    private ProfessionalProfile professional;
    private Branch branch;

    @BeforeEach
    void setUp() {
        esencialCompany = Company.builder()
                .id(42L)
                .name("Laura Esencial")
                .isActive(true)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .build();
        UserAccount user = UserAccount.builder().id(11L).email("p@example.com").build();
        professional = ProfessionalProfile.builder().id(99L).userAccount(user).build();
        branch = Branch.builder().id(7L).company(esencialCompany).isActive(true).build();
    }

    @Test
    @DisplayName("create: gate ADD_PROFESSIONAL se invoca antes de save + UserRoleAssignment creation")
    void create_callsGateThenPersists() {
        // No existe asignación previa
        when(assignmentRepository.findByProfessionalAndCompany(professional, esencialCompany))
                .thenReturn(Optional.empty());
        // Save echo
        when(assignmentRepository.save(any(ProfessionalCompanyAssignment.class)))
                .thenAnswer(inv -> {
                    ProfessionalCompanyAssignment a = inv.getArgument(0);
                    a.setId(123L);
                    return a;
                });
        // No tiene rol previo
        lenient().when(userRoleAssignmentService.hasRoleInCompany(
                any(UserAccount.class), eq(esencialCompany), eq(UserRole.PROFESSIONAL)))
                .thenReturn(false);

        ProfessionalCompanyAssignment result = service.create(
                professional, esencialCompany, branch, UserRole.PROFESSIONAL);

        assertThat(result.getId()).isEqualTo(123L);
        // Gate llamado UNA vez con el tipo correcto
        verify(entitlementService, times(1))
                .enforce(eq(esencialCompany), eq(EntitlementType.ADD_PROFESSIONAL));
        verify(assignmentRepository, times(1)).save(any(ProfessionalCompanyAssignment.class));
        // UserRoleAssignment creado porque no existía
        verify(userRoleAssignmentService, times(1))
                .create(eq(professional.getUserAccount()), eq(esencialCompany), eq(UserRole.PROFESSIONAL));
    }

    @Test
    @DisplayName("create: gate niega → BadRequestException + no save + no UserRoleAssignment")
    void create_gateDenied_throwsAndNothingPersists() {
        doThrow(new BadRequestException(
                "Tu plan Esencial permite máximo 1 profesional. Actualizá tu plan desde /owner/billing para sumar más."))
                .when(entitlementService).enforce(esencialCompany, EntitlementType.ADD_PROFESSIONAL);

        assertThatThrownBy(() ->
                service.create(professional, esencialCompany, branch, UserRole.PROFESSIONAL))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Tu plan")
                .hasMessageContaining("profesional");

        // Ningún side-effect después del gate denied
        verify(assignmentRepository, never()).save(any(ProfessionalCompanyAssignment.class));
        verify(userRoleAssignmentService, never())
                .create(any(UserAccount.class), any(Company.class), any(UserRole.class));
    }

    @Test
    @DisplayName("create: rol invalido (OWNER) → InvalidEntityException ANTES del gate (validacion de input first)")
    void create_invalidRole_throwsBeforeGate() {
        // OWNER no es valido para ProfessionalCompanyAssignment (solo PROFESSIONAL/SUPERVISOR).
        // CLIENT fue removido del enum UserRole en refactor roles 2026-04-27.
        assertThatThrownBy(() ->
                service.create(professional, esencialCompany, branch, UserRole.OWNER))
                .isInstanceOf(InvalidEntityException.class)
                .hasMessageContaining("PROFESSIONAL or SUPERVISOR");

        // Gate no llamado: input validation falla primero (cheaper)
        verify(entitlementService, never()).enforce(any(Company.class), any(EntitlementType.class));
        verify(assignmentRepository, never()).save(any(ProfessionalCompanyAssignment.class));
    }
}

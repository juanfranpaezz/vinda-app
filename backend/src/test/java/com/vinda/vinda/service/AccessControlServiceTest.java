package com.vinda.vinda.service;

import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.impl.AccessControlServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios para AccessControlService.
 * 
 * Valida la lógica de control de acceso a empresas usando UserRoleAssignment.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AccessControlService Tests")
class AccessControlServiceTest {

    @Mock
    private UserRoleAssignmentService userRoleAssignmentService;

    @InjectMocks
    private AccessControlServiceImpl accessControlService;

    private UserAccount userAccount;
    private Company company;
    private Company inactiveCompany;

    @BeforeEach
    void setUp() {
        userAccount = UserAccount.builder()
                .id(1L)
                .email("test@example.com")
                .role(com.vinda.vinda.model.enums.AccountRole.USER)
                .isActive(true)
                .build();

        company = Company.builder()
                .id(1L)
                .name("Test Company")
                .isActive(true)
                .build();

        inactiveCompany = Company.builder()
                .id(2L)
                .name("Inactive Company")
                .isActive(false)
                .build();
    }

    @Test
    @DisplayName("validateRoleInCompany - Debe pasar cuando usuario tiene el rol activo")
    void validateRoleInCompany_ShouldPass_WhenUserHasActiveRole() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.OWNER))
                .thenReturn(true);

        // Act & Assert
        assertDoesNotThrow(() -> 
                accessControlService.validateRoleInCompany(userAccount, company, UserRole.OWNER));
        
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.OWNER);
    }

    @Test
    @DisplayName("validateRoleInCompany - Debe lanzar excepción cuando usuario no tiene el rol")
    void validateRoleInCompany_ShouldThrow_WhenUserDoesNotHaveRole() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.OWNER))
                .thenReturn(false);

        // Act & Assert
        UnauthorizedException exception = assertThrows(UnauthorizedException.class, () ->
                accessControlService.validateRoleInCompany(userAccount, company, UserRole.OWNER));
        
        assertTrue(exception.getMessage().contains("No tienes permiso"));
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.OWNER);
    }

    @Test
    @DisplayName("validateRoleInCompany - Debe lanzar excepción cuando empresa está inactiva")
    void validateRoleInCompany_ShouldThrow_WhenCompanyIsInactive() {
        // Act & Assert
        UnauthorizedException exception = assertThrows(UnauthorizedException.class, () ->
                accessControlService.validateRoleInCompany(userAccount, inactiveCompany, UserRole.OWNER));
        
        assertTrue(exception.getMessage().contains("no está activa"));
        verify(userRoleAssignmentService, never())
                .hasRoleInCompany(any(), any(), any());
    }

    @Test
    @DisplayName("validateAnyRoleInCompany - Debe pasar cuando usuario tiene al menos uno de los roles")
    void validateAnyRoleInCompany_ShouldPass_WhenUserHasAnyRole() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.OWNER))
                .thenReturn(true);

        // Act & Assert
        assertDoesNotThrow(() ->
                accessControlService.validateAnyRoleInCompany(userAccount, company, 
                        UserRole.OWNER, UserRole.SUPERVISOR));
        
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.OWNER);
        // No debe verificar SUPERVISOR porque ya encontró OWNER
    }

    @Test
    @DisplayName("validateAnyRoleInCompany - Debe lanzar excepción cuando usuario no tiene ninguno de los roles")
    void validateAnyRoleInCompany_ShouldThrow_WhenUserHasNoneOfTheRoles() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.OWNER))
                .thenReturn(false);
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.SUPERVISOR))
                .thenReturn(false);

        // Act & Assert
        UnauthorizedException exception = assertThrows(UnauthorizedException.class, () ->
                accessControlService.validateAnyRoleInCompany(userAccount, company, 
                        UserRole.OWNER, UserRole.SUPERVISOR));
        
        assertTrue(exception.getMessage().contains("No tienes permiso"));
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.OWNER);
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.SUPERVISOR);
    }

    @Test
    @DisplayName("validateOwnership - Debe pasar cuando usuario es OWNER")
    void validateOwnership_ShouldPass_WhenUserIsOwner() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.OWNER))
                .thenReturn(true);

        // Act & Assert
        assertDoesNotThrow(() ->
                accessControlService.validateOwnership(userAccount, company));
        
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.OWNER);
    }

    @Test
    @DisplayName("validateOwnership - Debe lanzar excepción cuando usuario no es OWNER")
    void validateOwnership_ShouldThrow_WhenUserIsNotOwner() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.OWNER))
                .thenReturn(false);

        // Act & Assert
        UnauthorizedException exception = assertThrows(UnauthorizedException.class, () ->
                accessControlService.validateOwnership(userAccount, company));
        
        assertTrue(exception.getMessage().contains("No tienes permiso"));
    }

    @Test
    @DisplayName("hasRoleInCompany - Debe retornar true cuando usuario tiene el rol y empresa está activa")
    void hasRoleInCompany_ShouldReturnTrue_WhenUserHasRoleAndCompanyIsActive() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.PROFESSIONAL))
                .thenReturn(true);

        // Act
        boolean result = accessControlService.hasRoleInCompany(userAccount, company, UserRole.PROFESSIONAL);

        // Assert
        assertTrue(result);
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.PROFESSIONAL);
    }

    @Test
    @DisplayName("hasRoleInCompany - Debe retornar false cuando empresa está inactiva")
    void hasRoleInCompany_ShouldReturnFalse_WhenCompanyIsInactive() {
        // Act
        boolean result = accessControlService.hasRoleInCompany(userAccount, inactiveCompany, UserRole.PROFESSIONAL);

        // Assert
        assertFalse(result);
        verify(userRoleAssignmentService, never())
                .hasRoleInCompany(any(), any(), any());
    }

    @Test
    @DisplayName("hasAnyRoleInCompany - Debe retornar true cuando usuario tiene al menos uno de los roles")
    void hasAnyRoleInCompany_ShouldReturnTrue_WhenUserHasAnyRole() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.OWNER))
                .thenReturn(false);
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.SUPERVISOR))
                .thenReturn(true);

        // Act
        boolean result = accessControlService.hasAnyRoleInCompany(userAccount, company, 
                UserRole.OWNER, UserRole.SUPERVISOR);

        // Assert
        assertTrue(result);
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.OWNER);
        verify(userRoleAssignmentService, times(1))
                .hasRoleInCompany(userAccount, company, UserRole.SUPERVISOR);
    }

    @Test
    @DisplayName("hasAnyRoleInCompany - Debe retornar false cuando empresa está inactiva")
    void hasAnyRoleInCompany_ShouldReturnFalse_WhenCompanyIsInactive() {
        // Act
        boolean result = accessControlService.hasAnyRoleInCompany(userAccount, inactiveCompany, 
                UserRole.OWNER, UserRole.SUPERVISOR);

        // Assert
        assertFalse(result);
        verify(userRoleAssignmentService, never())
                .hasRoleInCompany(any(), any(), any());
    }

    @Test
    @DisplayName("hasAnyRoleInCompany - Debe retornar false cuando usuario no tiene ninguno de los roles")
    void hasAnyRoleInCompany_ShouldReturnFalse_WhenUserHasNoneOfTheRoles() {
        // Arrange
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.OWNER))
                .thenReturn(false);
        when(userRoleAssignmentService.hasRoleInCompany(userAccount, company, UserRole.SUPERVISOR))
                .thenReturn(false);

        // Act
        boolean result = accessControlService.hasAnyRoleInCompany(userAccount, company, 
                UserRole.OWNER, UserRole.SUPERVISOR);

        // Assert
        assertFalse(result);
    }
}


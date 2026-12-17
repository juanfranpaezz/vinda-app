package com.vinda.vinda.service.validator;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import java.util.Optional;

/**
 * Validator for UserRoleAssignment business rules.
 * 
 * Centralizes validation logic for role assignments:
 * - User role constraints
 * - Company requirements
 * - Duplicate assignment checks
 */
@Component
@RequiredArgsConstructor
public class UserRoleAssignmentValidator {

    private final UserRoleAssignmentRepository assignmentRepository;

    /**
     * Validates business rules for creating a role assignment.
     * 
     * @param userAccount User to assign role to
     * @param company Company (can be null for global roles)
     * @param role Role to assign
     * @throws InvalidEntityException if validation fails
     */
    public void validateCreation(UserAccount userAccount, Company company, UserRole role) {
        validateUserRole(userAccount);
        validateCompanyRequirement(company, role);
        validateRoleType(role);
        validateDuplicateAssignment(userAccount, company, role);
    }

    /**
     * Refactor 2026-04-27: el rol global es AccountRole.USER o ADMIN. Los ADMIN no
     * deberían tener UserRoleAssignment (no son owners/profesionales de empresas;
     * si necesitan support ops, en el futuro vía endpoint admin de impersonate).
     */
    private void validateUserRole(UserAccount userAccount) {
        if (userAccount.getRole() == com.vinda.vinda.model.enums.AccountRole.ADMIN) {
            throw new InvalidEntityException("UserRoleAssignment",
                    "ADMIN users cannot have company role assignments.");
        }
    }

    /**
     * Validates that company is provided for company-specific roles.
     */
    private void validateCompanyRequirement(Company company, UserRole role) {
        if (company == null && (role == UserRole.OWNER || role == UserRole.SUPERVISOR || role == UserRole.PROFESSIONAL)) {
            throw new InvalidEntityException("UserRoleAssignment",
                    "Company is required for role assignments. Company roles (OWNER, SUPERVISOR, PROFESSIONAL) must have a company.");
        }
    }

    /**
     * Validates that the role is a company role (not global).
     */
    private void validateRoleType(UserRole role) {
        if (role != UserRole.OWNER && role != UserRole.SUPERVISOR && role != UserRole.PROFESSIONAL) {
            throw new InvalidEntityException("UserRoleAssignment",
                    "Role must be OWNER, SUPERVISOR, or PROFESSIONAL. CLIENT and ADMINISTRATOR are global roles.");
        }
    }

    /**
     * Validates that there's no duplicate active assignment.
     */
    private void validateDuplicateAssignment(UserAccount userAccount, Company company, UserRole role) {
        Optional<com.vinda.vinda.model.entity.UserRoleAssignment> existing = 
                assignmentRepository.findByUserAccountAndCompanyAndRole(userAccount, company, role);
        if (existing.isPresent() && existing.get().getIsActive()) {
            throw new InvalidEntityException("UserRoleAssignment",
                    "User already has this role in this company");
        }
    }
}


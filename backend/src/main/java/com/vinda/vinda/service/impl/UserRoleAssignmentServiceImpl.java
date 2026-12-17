package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.service.validator.UserRoleAssignmentValidator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;

/**
 * Implementación del servicio para gestionar asignaciones de roles de usuarios.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de asignaciones de roles.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserRoleAssignmentServiceImpl implements UserRoleAssignmentService {

    private final UserRoleAssignmentRepository assignmentRepository;
    private final UserRoleAssignmentValidator validator;

    @Override
    @Transactional
    @CacheEvict(value = {"userRoles", "userRoleAssignments"}, key = "#userAccount.id")
    public UserRoleAssignment create(UserAccount userAccount, Company company, UserRole role) {
        log.debug("Creating role assignment for user id: {} with role: {} in company: {}",
                userAccount.getId(), role, company != null ? company.getId() : "global");

        // Delegate validation to centralized validator
        validator.validateCreation(userAccount, company, role);

        UserRoleAssignment assignment = UserRoleAssignment.builder()
                .userAccount(userAccount)
                .company(company)
                .role(role)
                .isActive(true)
                .build();

        assignment = assignmentRepository.save(assignment);
        log.info("Role assignment created with id: {} for user id: {} with role: {} in company id: {}",
                assignment.getId(), userAccount.getId(), role, company.getId());

        return assignment;
    }

    @Override
    @Transactional(readOnly = true)
    public UserRoleAssignment findById(Long id) {
        return assignmentRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("UserRoleAssignment", id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserRoleAssignment> findByUserAccount(UserAccount userAccount) {
        log.debug("Finding role assignments for user id: {}", userAccount.getId());
        return assignmentRepository.findByUserAccount(userAccount);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "userRoles", key = "#userAccount.id")
    public List<UserRoleAssignment> findActiveByUserAccount(UserAccount userAccount) {
        log.debug("Finding active role assignments for user id: {} (cache miss)", userAccount.getId());
        return assignmentRepository.findByUserAccountAndIsActiveTrue(userAccount);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserRoleAssignment> findByUserAccountAndCompany(UserAccount userAccount, Company company) {
        log.debug("Finding role assignments for user id: {} in company id: {}",
                userAccount.getId(), company.getId());
        return assignmentRepository.findByUserAccountAndCompany(userAccount, company);
    }

    @Override
    @Transactional(readOnly = true)
    @Cacheable(value = "userRoleAssignments", key = "#userAccount.id + '_' + #role.name()")
    public List<UserRoleAssignment> findByUserAccountAndRole(UserAccount userAccount, UserRole role) {
        log.debug("Finding role assignments for user id: {} with role: {} (cache miss)",
                userAccount.getId(), role);
        return assignmentRepository.findByUserAccountAndRole(userAccount, role);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<UserRoleAssignment> findByUserAccountAndCompanyAndRole(
            UserAccount userAccount,
            Company company,
            UserRole role) {
        log.debug("Finding role assignment for user id: {} with role: {} in company id: {}",
                userAccount.getId(), role, company.getId());
        return assignmentRepository.findByUserAccountAndCompanyAndRole(userAccount, company, role);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasRoleInCompany(UserAccount userAccount, Company company, UserRole role) {
        log.debug("Checking if user id: {} has role: {} in company id: {}",
                userAccount.getId(), role, company.getId());
        Optional<UserRoleAssignment> assignment = findByUserAccountAndCompanyAndRole(userAccount, company, role);
        return assignment.isPresent() && assignment.get().getIsActive();
    }

    @Override
    @Transactional
    @CacheEvict(value = {"userRoles", "userRoleAssignments"}, allEntries = true)
    public void deactivate(Long assignmentId) {
        log.debug("Deactivating role assignment id: {}", assignmentId);

        UserRoleAssignment assignment = findById(assignmentId);
        assignment.setIsActive(false);
        assignmentRepository.save(assignment);

        log.info("Role assignment deactivated with id: {}", assignmentId);
    }

    @Override
    @Transactional
    @CacheEvict(value = {"userRoles", "userRoleAssignments"}, allEntries = true)
    public void activate(Long assignmentId) {
        log.debug("Activating role assignment id: {}", assignmentId);

        UserRoleAssignment assignment = findById(assignmentId);
        assignment.setIsActive(true);
        assignmentRepository.save(assignment);

        log.info("Role assignment activated with id: {}", assignmentId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UserRoleAssignment> findByCompany(Company company) {
        return assignmentRepository.findByCompany(company);
    }
}


package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.UserCompanyContextService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Implementación del servicio de contexto de company.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserCompanyContextServiceImpl implements UserCompanyContextService {

    private final UserRoleAssignmentRepository userRoleAssignmentRepository;

    @Override
    @Transactional(readOnly = true)
    public Optional<Company> getOwnerCompany(UserAccount user) {
        log.debug("Getting owner company for user {}", user.getId());

        List<UserRoleAssignment> assignments = userRoleAssignmentRepository
                .findByUserAccountAndRole(user, UserRole.OWNER);

        if (assignments.isEmpty()) {
            log.debug("User {} is not owner of any company", user.getId());
            return Optional.empty();
        }

        // Retornar la primera company donde es owner
        Company company = assignments.get(0).getCompany();
        log.debug("User {} is owner of company {}", user.getId(), company.getId());
        return Optional.of(company);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Company> getCompaniesByRole(UserAccount user, UserRole role) {
        List<UserRoleAssignment> assignments = userRoleAssignmentRepository
                .findByUserAccountAndRole(user, role);

        return assignments.stream()
                .filter(a -> a.getIsActive())
                .map(UserRoleAssignment::getCompany)
                .distinct()
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public List<Company> getAllUserCompanies(UserAccount user) {
        List<UserRoleAssignment> assignments = userRoleAssignmentRepository
                .findByUserAccountAndIsActiveTrue(user);

        return assignments.stream()
                .map(UserRoleAssignment::getCompany)
                .distinct()
                .collect(Collectors.toList());
    }

    @Override
    @Transactional(readOnly = true)
    public boolean hasRole(UserAccount user, Company company, UserRole role) {
        Optional<UserRoleAssignment> assignment = userRoleAssignmentRepository
                .findByUserAccountAndCompanyAndRole(user, company, role);

        return assignment.isPresent() && assignment.get().getIsActive();
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isOwner(UserAccount user, Company company) {
        return hasRole(user, company, UserRole.OWNER);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isSupervisor(UserAccount user, Company company) {
        return hasRole(user, company, UserRole.SUPERVISOR);
    }
}


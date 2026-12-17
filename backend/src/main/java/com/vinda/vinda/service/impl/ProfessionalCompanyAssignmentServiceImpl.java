package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalCompanyAssignment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.enums.EntitlementType;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.model.entity.ProfessionalRoomAssignment;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.service.EntitlementService;
import com.vinda.vinda.service.ProfessionalCompanyAssignmentService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Implementación del servicio para gestionar asignaciones de profesionales a empresas.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de asignaciones.
 * 
 * NOTA: Cuando se crea un ProfessionalCompanyAssignment, también se crea automáticamente
 * un UserRoleAssignment correspondiente para mantener la consistencia del sistema de roles.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ProfessionalCompanyAssignmentServiceImpl implements ProfessionalCompanyAssignmentService {

    private final ProfessionalCompanyAssignmentRepository assignmentRepository;
    private final ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    private final UserRoleAssignmentService userRoleAssignmentService;
    // Pricing V4 D6.1 (2026-04-28) — migrado de PlanLimitService.validateProfessionalLimit
    // (deprecado) a EntitlementService.enforce. Single source of truth para gating de plan.
    private final EntitlementService entitlementService;

    @Override
    @Transactional
    public ProfessionalCompanyAssignment create(
            ProfessionalProfile professional,
            Company company,
            Branch branch,
            UserRole role) {
        log.debug("Creating assignment for professional id: {} to company id: {} with role: {}",
                professional.getId(), company.getId(), role);

        // Validar que el rol sea válido para asignación
        if (role != UserRole.PROFESSIONAL && role != UserRole.SUPERVISOR) {
            throw new InvalidEntityException("ProfessionalCompanyAssignment",
                    "Role must be PROFESSIONAL or SUPERVISOR");
        }

        // Pricing V4 D6.1 (2026-04-28): migrado de planLimitService.validateProfessionalLimit
        // (deprecado, queda como bridge para WAB) a EntitlementService como single source of truth.
        // Mensaje de error en español listo-para-UI con sugerencia de upgrade.
        entitlementService.enforce(company, EntitlementType.ADD_PROFESSIONAL);

        // Verificar si ya existe una asignación activa
        Optional<ProfessionalCompanyAssignment> existing = assignmentRepository
                .findByProfessionalAndCompany(professional, company);
        if (existing.isPresent() && Boolean.TRUE.equals(existing.get().getIsActive())) {
            throw new InvalidEntityException("ProfessionalCompanyAssignment",
                    "Professional is already assigned to this company");
        }

        ProfessionalCompanyAssignment assignment = ProfessionalCompanyAssignment.builder()
                .professional(professional)
                .company(company)
                .branch(branch)
                .role(role)
                .isActive(true)
                .hiredAt(TimezoneUtils.nowDateTimeFallback())
                .build();

        assignment = assignmentRepository.save(assignment);
        log.info("Assignment created with id: {} for professional id: {} to company id: {}",
                assignment.getId(), professional.getId(), company.getId());

        // Crear UserRoleAssignment solo si no existe ya, para no envenenar la transacción
        // externa con un InvalidEntityException capturado dentro de @Transactional.
        boolean roleAssignmentExists = userRoleAssignmentService.hasRoleInCompany(
                professional.getUserAccount(), company, role);
        if (!roleAssignmentExists) {
            userRoleAssignmentService.create(professional.getUserAccount(), company, role);
            log.info("UserRoleAssignment created for professional id: {} with role: {} in company id: {}",
                    professional.getId(), role, company.getId());
        } else {
            log.debug("UserRoleAssignment already exists for professional id: {} with role: {} in company id: {}",
                    professional.getId(), role, company.getId());
        }

        return assignment;
    }

    @Override
    @Transactional(readOnly = true)
    public ProfessionalCompanyAssignment findById(Long id) {
        return assignmentRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("ProfessionalCompanyAssignment", id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalCompanyAssignment> findByProfessional(ProfessionalProfile professional) {
        log.debug("Finding assignments for professional id: {}", professional.getId());
        return assignmentRepository.findByProfessional(professional);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalCompanyAssignment> findActiveByProfessional(ProfessionalProfile professional) {
        log.debug("Finding active assignments for professional id: {}", professional.getId());
        return assignmentRepository.findByProfessionalAndIsActiveTrue(professional);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ProfessionalCompanyAssignment> findByCompany(Company company) {
        log.debug("Finding assignments for company id: {}", company.getId());
        return assignmentRepository.findByCompany(company);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<ProfessionalCompanyAssignment> findByProfessionalAndCompany(
            ProfessionalProfile professional,
            Company company) {
        log.debug("Finding assignment for professional id: {} and company id: {}",
                professional.getId(), company.getId());
        return assignmentRepository.findByProfessionalAndCompany(professional, company);
    }

    @Override
    @Transactional
    public void deactivate(Long assignmentId) {
        log.debug("Deactivating assignment id: {}", assignmentId);

        ProfessionalCompanyAssignment assignment = findById(assignmentId);
        Long professionalId = assignment.getProfessional().getId();
        Long companyId = assignment.getCompany().getId();

        assignment.setIsActive(false);
        assignment.setLeftAt(TimezoneUtils.nowDateTimeFallback());
        assignmentRepository.save(assignment);

        List<ProfessionalRoomAssignment> activePRAs = professionalRoomAssignmentRepository
                .findActiveByProfessionalIdAndCompanyId(professionalId, companyId);
        if (!activePRAs.isEmpty()) {
            activePRAs.forEach(pra -> {
                pra.setIsActive(false);
                pra.setStatus(com.vinda.vinda.model.enums.AssignmentStatus.CANCELLED);
            });
            professionalRoomAssignmentRepository.saveAll(activePRAs);
            log.info("Cascade deactivated {} PRA(s) for professional {} in company {}",
                     activePRAs.size(), professionalId, companyId);
        }

        log.info("Assignment deactivated with id: {}", assignmentId);
    }

    @Override
    @Transactional
    public void activate(Long assignmentId) {
        log.debug("Activating assignment id: {}", assignmentId);

        // HOTFIX-NEW-01 (2026-04-25): Use findByIdIncludingInactive — the public findById()
        // helper above delegates to repository.findById() which is filtered by
        // @SQLRestriction("is_active = true") (added in B6 F-10). For reactivation we MUST
        // bypass that filter; otherwise EntityNotFoundException fires before isActive flips.
        ProfessionalCompanyAssignment assignment = assignmentRepository
                .findByIdIncludingInactive(assignmentId)
                .orElseThrow(() -> new EntityNotFoundException(
                        "ProfessionalCompanyAssignment", assignmentId));
        assignment.setIsActive(true);
        assignment.setHiredAt(TimezoneUtils.nowDateTimeFallback());
        assignment.setLeftAt(null);
        assignmentRepository.save(assignment);

        log.info("Assignment activated with id: {}", assignmentId);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isActiveForCompany(com.vinda.vinda.model.entity.ProfessionalProfile professional,
                                      com.vinda.vinda.model.entity.Company company) {
        return assignmentRepository.existsByProfessionalAndCompanyAndIsActiveTrue(professional, company);
    }
}


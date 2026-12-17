package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.onboarding.OnboardingStatusDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalScheduleRepository;
import com.vinda.vinda.repository.ServiceRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Servicio que computa el estado de onboarding de una empresa en tiempo real.
 * No persiste estado: cada flag se calcula consultando las entidades reales.
 *
 * @since MIS-001
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class OnboardingService {

    private final BranchRepository branchRepository;
    private final ServiceRepository serviceRepository;
    private final ProfessionalCompanyAssignmentRepository professionalAssignmentRepository;
    private final ProfessionalScheduleRepository scheduleRepository;
    private final AppointmentRepository appointmentRepository;

    /**
     * Calcula el estado de onboarding para una empresa.
     * Todos los checks filtran por companyId (multi-tenant).
     *
     * @param company la empresa a evaluar
     * @return DTO con flags de cada paso del onboarding
     */
    public OnboardingStatusDTO getStatus(Company company) {
        boolean branchCreated = branchRepository.countByCompany_IdAndIsActiveTrue(company.getId()) > 0;
        boolean serviceCreated = serviceRepository.countByCompanyAndIsActiveTrue(company) > 0;
        boolean professionalAdded = professionalAssignmentRepository
                .countByCompanyIdAndIsActive(company.getId(), true) > 0;
        boolean scheduleConfigured = scheduleRepository
                .existsByCompany_Id(company.getId());
        boolean firstSlotCreated = appointmentRepository
                .existsByCompany_Id(company.getId());

        return OnboardingStatusDTO.builder()
                .companyCreated(true)
                .branchCreated(branchCreated)
                .serviceCreated(serviceCreated)
                .professionalAdded(professionalAdded)
                .scheduleConfigured(scheduleConfigured)
                .firstSlotCreated(firstSlotCreated)
                .build();
    }
}

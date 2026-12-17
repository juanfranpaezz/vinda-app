package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CompanyHolidayConfig;
import com.vinda.vinda.model.entity.NotificationReminderConfig;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.CompanyHolidayConfigRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.NotificationReminderConfigRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.utils.InputSanitizer;
import com.vinda.vinda.utils.LLMInputSanitizer;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;

/**
 * Implementación del servicio para gestionar empresas.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de empresas.
 * Aplica Dependency Inversion Principle - depende de abstracciones (interfaces).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanyServiceImpl implements CompanyService {

    private final CompanyRepository companyRepository;
    private final AccessControlService accessControlService;
    private final NotificationReminderConfigRepository reminderConfigRepository;
    private final CompanyHolidayConfigRepository holidayConfigRepository;
    private final StrikePolicyRepository strikePolicyRepository;

    @Override
    @Transactional
    public Company create(UserAccount owner, String name, String legalName, String taxId, String configurationPreset) {
        // Sanitize free-text fields to prevent Stored XSS
        name = InputSanitizer.sanitize(name);
        legalName = InputSanitizer.sanitize(legalName);
        // 2026-05-14 fix auditoría GAP-3 MEDIA: defensa en profundidad consistente con ServiceServiceImpl.
        // Guard explícito: InputSanitizer.sanitize devuelve null si input era null — preservar semántica.
        if (name != null) name = LLMInputSanitizer.sanitizeForPrompt(name);

        log.debug("Creating company with name: {} for owner: {}", name, PiiMaskUtil.maskEmail(owner.getEmail()));

        // Validar que no exista una empresa con el mismo nombre
        if (companyRepository.existsByName(name)) {
            log.warn("Attempt to create company with duplicate name: {}", name);
            throw new InvalidEntityException("Company", 
                "Ya existe una empresa con el nombre '" + name + "'. Por favor, elige otro nombre.");
        }

        Company company = Company.builder()
                .owner(owner)
                .name(name)
                .legalName(legalName)
                .taxId(taxId)
                .configurationPreset(configurationPreset)
                .isActive(true)
                .build();

        company = companyRepository.save(company);
        log.info("Company created with id: {} and name: {}", company.getId(), company.getName());

        createDefaultReminderConfigs(company);
        createDefaultHolidayConfig(company);
        createDefaultStrikePolicy(company);

        return company;
    }

    @Override
    @Transactional(readOnly = true)
    public Company findById(Long id) {
        return companyRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Company", id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Company> findByOwner(UserAccount owner) {
        log.debug("Finding companies for owner: {}", PiiMaskUtil.maskEmail(owner.getEmail()));
        return companyRepository.findByOwner(owner);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Company> findAllActive() {
        log.debug("Finding all active companies");
        return companyRepository.findByIsActiveTrue();
    }

    @Override
    @Transactional
    public Company update(Long companyId, String name, String legalName, String taxId, String configurationPreset) {
        log.debug("Updating company id: {}", companyId);

        Company company = findById(companyId);

        if (name != null) {
            // 2026-05-14 fix auditoría GAP-3 MEDIA: defensa en profundidad consistente con ServiceServiceImpl.
            company.setName(LLMInputSanitizer.sanitizeForPrompt(InputSanitizer.sanitize(name)));
        }
        if (legalName != null) {
            company.setLegalName(InputSanitizer.sanitize(legalName));
        }
        if (taxId != null) {
            company.setTaxId(taxId);
        }
        if (configurationPreset != null) {
            company.setConfigurationPreset(configurationPreset);
        }

        company = companyRepository.save(company);
        log.info("Company updated with id: {}", company.getId());

        return company;
    }

    @Override
    @Transactional
    public void deactivate(Long companyId) {
        log.debug("Deactivating company id: {}", companyId);

        Company company = findById(companyId);
        company.setIsActive(false);
        companyRepository.save(company);

        log.info("Company deactivated with id: {}", companyId);
    }

    @Override
    @Transactional
    public void activate(Long companyId) {
        log.debug("Activating company id: {}", companyId);

        Company company = findById(companyId);
        company.setIsActive(true);
        companyRepository.save(company);

        log.info("Company activated with id: {}", companyId);
    }

    @Override
    @Transactional(readOnly = true)
    public void validateOwnership(Company company, UserAccount userAccount) {
        // ✅ FIX: Usar AccessControlService en lugar de solo verificar owner directo
        // Esto permite validar UserRoleAssignment, no solo el owner original
        // Mantenemos compatibilidad hacia atrás pero con validación correcta
        accessControlService.validateOwnership(userAccount, company);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean existsByName(String name) {
        log.debug("Checking if company exists with name: {}", name);
        return companyRepository.existsByName(name);
    }

    @Override
    @Transactional
    public Company save(Company company) {
        // Direct passthrough to JPA save — used by callers (e.g. AuthController) that mutate
        // the entity directly after retrieval and need to flush without a domain-specific method.
        return companyRepository.save(company);
    }

    /**
     * B6 F-01 fix (2026-04-25): block accidental Company hard-delete.
     *
     * Multiple ~30 child tables hold NOT NULL FKs to companies.id with default
     * ON DELETE RESTRICT. A direct delete would fail with FK violation 1451 and
     * roll the tx back without removing anything — but worse, an admin running
     * a manual `DELETE FROM companies WHERE id=X` could leave inconsistent state.
     *
     * V1 contract: hard-delete NOT supported. Owners suspend via deactivate().
     * V2 may add a proper cleanup path with explicit FK cascade ordering or a
     * background HardDeleteScheduler.processCompany() equivalent.
     */
    @Override
    @Transactional
    public void delete(Long companyId) {
        log.warn("Attempted Company.delete({}) — blocked per B6 F-01 2026-04-25", companyId);
        throw new UnsupportedOperationException(
                "El borrado definitivo de empresas no está soportado en V1. " +
                "Usá deactivate() (soft-delete) en su lugar. " +
                "Para eliminar todos los datos de una empresa cumpliendo Ley 25.326 Art 16, " +
                "contactar al equipo técnico (proceso manual coordinado).");
    }

    /**
     * Crea los recordatorios por defecto al crear una empresa:
     *  - 24h antes → solo cliente
     *  - 1h  antes → cliente + profesional
     */
    private void createDefaultReminderConfigs(Company company) {
        reminderConfigRepository.save(NotificationReminderConfig.builder()
                .company(company)
                .hoursBefore(24)
                .isEnabled(true)
                .notifyClient(true)
                .notifyProfessional(false)
                .build());

        reminderConfigRepository.save(NotificationReminderConfig.builder()
                .company(company)
                .hoursBefore(1)
                .isEnabled(true)
                .notifyClient(true)
                .notifyProfessional(true)
                .build());

        log.info("Default reminder configs created for company {}", company.getId());
    }

    /**
     * Crea la configuración de feriados por defecto al crear una empresa.
     * Default: considerar feriados = true, país = Argentina (AR).
     */
    private void createDefaultHolidayConfig(Company company) {
        if (holidayConfigRepository.existsByCompanyId(company.getId())) return;
        holidayConfigRepository.save(CompanyHolidayConfig.builder()
                .company(company)
                .considerHolidays(true)
                .countryCode("AR")
                .build());
        log.info("Default holiday config created for company {}", company.getId());
    }

    /**
     * Crea la política de strikes por defecto al crear una empresa.
     * Defaults: 3 strikes, 24h de anticipación para cancelar, aprobación manual al superar el límite.
     * Se crea proactivamente para garantizar consistencia desde el inicio.
     */
    private void createDefaultStrikePolicy(Company company) {
        if (strikePolicyRepository.findByCompany(company).isPresent()) return;
        strikePolicyRepository.save(StrikePolicy.builder()
                .company(company)
                .maxStrikes(3)
                .minHoursBeforeCancel(24)
                .autoPendingApproval(true)
                .resetStrikesAfterDays(null)
                .build());
        log.info("Default strike policy created for company {}", company.getId());
    }
}


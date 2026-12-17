package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.dto.company.CompanyConfigurationDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Room;
import com.vinda.vinda.model.entity.StrikePolicy;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.BranchType;
import com.vinda.vinda.model.enums.ProfessionalsPerAppointment;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.CompanyConfigurationService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.RoomService;
import com.vinda.vinda.service.validator.CompanyConfigurationValidator;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Implementación del servicio para gestionar configuración de empresas.
 * 
 * Aplica Single Responsibility Principle - solo maneja lógica de configuración.
 * Aplica Strategy Pattern - diferentes validaciones según tipo de configuración.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class CompanyConfigurationServiceImpl implements CompanyConfigurationService {

    private final CompanyService companyService;
    private final BranchService branchService;
    private final BranchRepository branchRepository;
    private final RoomService roomService;
    private final ObjectMapper objectMapper;
    private final CompanyConfigurationValidator configurationValidator;
    private final CompanyRepository companyRepository;
    private final StrikePolicyRepository strikePolicyRepository;

    /** Categorías de salud donde ownerCanReadNotes se fuerza a false por Ley 25.326. */
    private static final Set<String> HEALTH_CATEGORIES = Set.of(
            "PSICOLOGIA", "SALUD_GENERAL", "KINESIOLOGIA", "NUTRICION", "ODONTOLOGIA");

    @Override
    public String generateConfigurationPreset(CompanyConfigurationDTO config) {
        log.debug("Generating configuration preset");

        Map<String, Object> preset = new HashMap<>();
        preset.put("ownerType", config.getOwnerType().name());
        preset.put("ownerIsProfessional", config.getOwnerIsProfessional());
        preset.put("hasEmployees", config.getHasEmployees());
        preset.put("branchType", config.getBranchType().name());
        preset.put("hasMultipleRooms", config.getHasMultipleRooms());
        preset.put("professionalsPerAppointment", config.getProfessionalsPerAppointment().name());
        preset.put("clientsPerAppointment", config.getClientsPerAppointment().name());

        // Nuevos campos del wizard mejorado (incluidos en el preset para trazabilidad)
        if (config.getCategory() != null)             preset.put("category", config.getCategory());
        if (config.getAutoApproveBookings() != null)  preset.put("autoApproveBookings", config.getAutoApproveBookings());
        if (config.getHasMultipleBranches() != null)  preset.put("hasMultipleBranches", config.getHasMultipleBranches());
        if (config.getMaxDaysBeforeBooking() != null) preset.put("maxDaysBeforeBooking", config.getMaxDaysBeforeBooking());
        if (config.getAllowEmergencyBooking() != null) preset.put("allowEmergencyBooking", config.getAllowEmergencyBooking());
        if (config.getMinHoursBeforeCancel() != null) preset.put("minHoursBeforeCancel", config.getMinHoursBeforeCancel());
        if (config.getMaxStrikes() != null)           preset.put("maxStrikes", config.getMaxStrikes());

        try {
            String json = objectMapper.writeValueAsString(preset);
            log.info("Configuration preset generated successfully");
            return json;
        } catch (JsonProcessingException e) {
            log.error("Error generating configuration preset JSON", e);
            throw new InvalidEntityException("CompanyConfiguration",
                    "Error generating configuration preset: " + e.getMessage());
        }
    }

    @Override
    public void validateConfiguration(CompanyConfigurationDTO config) {
        log.debug("Validating company configuration");
        // Delegate validation to centralized validator
        configurationValidator.validate(config);
        log.debug("Configuration validation passed");
    }

    @Override
    @Transactional
    public Company createCompanyWithConfiguration(UserAccount owner, String companyName, CompanyConfigurationDTO config) {
        log.info("Creating company with configuration for owner: {}", PiiMaskUtil.maskEmail(owner.getEmail()));

        // Validar configuración
        validateConfiguration(config);

        // Generar preset JSON
        String configurationPreset = generateConfigurationPreset(config);

        // Crear empresa
        Company company = companyService.create(
                owner,
                companyName,
                null, // legalName (opcional, se puede agregar después)
                null, // taxId (opcional, se puede agregar después)
                configurationPreset
        );

        // Aplicar campos enriquecidos del wizard mejorado
        if (config.getCategory() != null && !config.getCategory().isBlank()) {
            company.setCategory(config.getCategory());
        }
        if (config.getDescription() != null && !config.getDescription().isBlank()) {
            company.setDescription(config.getDescription());
        }
        if (config.getMinHoursBeforeBooking() != null) {
            company.setMinHoursBeforeBooking(config.getMinHoursBeforeBooking());
        }
        if (config.getMaxDaysBeforeBooking() != null) {
            company.setMaxDaysBeforeBooking(config.getMaxDaysBeforeBooking());
        }
        if (config.getAllowEmergencyBooking() != null) {
            company.setAllowEmergencyBooking(config.getAllowEmergencyBooking());
        }
        if (Boolean.TRUE.equals(config.getScheduleOnlyCompany())) {
            company.setVisibleInPublicSearch(false);
            log.info("Company {} created as schedule-only (not visible in public search)", company.getName());
        }

        // F2-2: ownerCanReadNotes — forzar false para categorías de salud
        boolean ownerCanRead = Boolean.TRUE.equals(config.getOwnerCanReadNotes());
        if (config.getCategory() != null && HEALTH_CATEGORIES.contains(config.getCategory().toUpperCase())) {
            ownerCanRead = false;
            log.info("Company {} is health category '{}' — ownerCanReadNotes forced to false",
                    company.getName(), config.getCategory());
        }
        company.setOwnerCanReadNotes(ownerCanRead);

        // Derivar y persistir minProfessionalsRequired desde el preset
        int minProf = deriveMinProfessionalsRequired(config.getProfessionalsPerAppointment());
        company.setMinProfessionalsRequired(minProf);
        companyRepository.save(company);

        // Actualizar la política de strikes con los valores elegidos en el wizard.
        // CompanyServiceImpl.create() ya crea la StrikePolicy con defaults (3 strikes, 24h).
        // Siempre actualizamos si el wizard llegó a la sección de preferencias (minHoursBeforeCancel
        // siempre viene con algún valor desde el frontend). maxStrikes=null significa "sin límite".
        if (config.getMinHoursBeforeCancel() != null) {
            strikePolicyRepository.findByCompany(company).ifPresent(policy -> {
                policy.setMinHoursBeforeCancel(config.getMinHoursBeforeCancel());
                // null = sin límite: isStrikeLimitReached() ya maneja null devolviendo false siempre
                policy.setMaxStrikes(config.getMaxStrikes());
                strikePolicyRepository.save(policy);
                log.info("StrikePolicy updated for company {} — minHoursBeforeCancel={}, maxStrikes={}",
                        company.getId(), policy.getMinHoursBeforeCancel(), policy.getMaxStrikes());
            });
        }

        log.info("Company created with id: {} name: {} minProfessionalsRequired: {}",
                company.getId(), company.getName(), minProf);

        // ✅ NUEVO: Crear Branch y Room según configuración
        createInitialBranchAndRooms(company, config);

        return company;
    }

    /**
     * Convierte ProfessionalsPerAppointment al número mínimo de profesionales requeridos.
     * NONE        = 0 (alquiler de espacios sin profesional)
     * ONE         = 1 (turno individual exactamente 1)
     * MULTIPLE    = 2 (mínimo 2 profesionales por turno)
     * ONE_OR_MORE = 1 (al menos 1, sin límite superior — caso más común)
     * ANY         = 0 (sin restricción, cero o más)
     * ZERO_OR_ONE = 0 (0 o 1, profesional opcional)
     */
    private int deriveMinProfessionalsRequired(ProfessionalsPerAppointment ppa) {
        if (ppa == null) return 1;
        return switch (ppa) {
            case NONE, ANY, ZERO_OR_ONE -> 0;
            case ONE, ONE_OR_MORE -> 1;
            case MULTIPLE -> 2;
        };
    }

    /**
     * Crea la sucursal y salas iniciales según la configuración elegida por el usuario.
     * 
     * @param company Empresa recién creada
     * @param config Configuración elegida por el usuario
     */
    private void createInitialBranchAndRooms(Company company, CompanyConfigurationDTO config) {
        BranchType branchType = config.getBranchType();
        
        log.info("Creating initial branch and rooms for company {} with branchType: {}", 
                 company.getId(), branchType);

        // Si es VIRTUAL_ONLY, no crear branch ni rooms
        if (branchType == BranchType.VIRTUAL_ONLY) {
            log.info("Company is VIRTUAL_ONLY, skipping branch and room creation");
            return;
        }

        // Guard de idempotencia: si ya existen sucursales para esta empresa, no crear más.
        // Previene duplicados en caso de re-ejecución por error de infra o reintento.
        if (!branchRepository.findByCompany(company).isEmpty()) {
            log.warn("Branches already exist for company {}, skipping createInitialBranchAndRooms", company.getId());
            return;
        }

        // Crear sucursal principal con la dirección ingresada en el wizard
        String branchAddress = (config.getBranchAddress() != null && !config.getBranchAddress().isBlank())
                ? config.getBranchAddress() : null;

        Branch defaultBranch = branchService.create(
                company,
                company.getName() + " - Sucursal Principal",
                branchAddress, // dirección provista en el wizard (o null si online/domicilio)
                null,
                false,
                "America/Argentina/Buenos_Aires"
        );

        log.info("Default branch created with id: {} and name: {}",
                 defaultBranch.getId(), defaultBranch.getName());

        // BranchService.create() ya creó automáticamente "Sala Principal" (id 1).
        // Aquí solo creamos salas ADICIONALES si el owner eligió múltiples salones.
        if (Boolean.TRUE.equals(config.getHasMultipleRooms())) {
            log.info("Creating additional rooms for branch {} (Sala Principal already exists)",
                    defaultBranch.getId());

            Room room2 = roomService.create(
                    defaultBranch,
                    "Sala 2",
                    "Sala secundaria de atención",
                    1,
                    null
            );
            log.info("Room 2 created with id: {}", room2.getId());

            Room room3 = roomService.create(
                    defaultBranch,
                    "Sala 3",
                    "Sala adicional",
                    1,
                    null
            );
            log.info("Room 3 created with id: {}", room3.getId());
        } else {
            // BranchService ya creó "Sala Principal" — no se necesitan salas adicionales.
            log.info("Single-room setup: using default room created by BranchService for branch {}",
                    defaultBranch.getId());
        }

        // Asignar como sucursal predeterminada para mensajería del muro.
        // Para empresas con una sola sucursal (SINGLE) queda configurado automáticamente;
        // para MULTIPLE el owner puede cambiarlo desde settings.
        company.setDefaultBranch(defaultBranch);
        companyRepository.save(company);
        log.info("Default branch set to id: {} for company {}", defaultBranch.getId(), company.getId());

        log.info("Initial branch and rooms created successfully for company {}", company.getId());
    }
}


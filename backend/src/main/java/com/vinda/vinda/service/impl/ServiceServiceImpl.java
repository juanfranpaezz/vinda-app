package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.service.ServicePriceRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.ServicePrice;
import com.vinda.vinda.model.enums.DepositMode;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.service.ServiceService;
import com.vinda.vinda.utils.InputSanitizer;
import com.vinda.vinda.utils.LLMInputSanitizer;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;

/**
 * Implementación del servicio de gestión de servicios.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class ServiceServiceImpl implements ServiceService {

    private final ServiceRepository serviceRepository;
    
    @PersistenceContext
    private EntityManager entityManager;

    @Override
    @Transactional
    public Service createService(Company company, String name, String description,
                                 int durationMinutes,
                                 int maxCapacity, List<ServicePriceRequestDTO> prices,
                                 Boolean isDefaultForNewProfessionals) {
        log.debug("Creating service '{}' for company {}", name, company.getId());

        // Sanitize free-text fields to prevent Stored XSS (HTML/XSS layer)
        name = InputSanitizer.sanitize(name);
        description = InputSanitizer.sanitize(description);

        // Defense-in-depth: also strip LLM prompt injection markers from fields that reach
        // the Anthropic system prompt via buildSystemPrompt(). Order: HTML first, LLM second
        // (reversed order would leave &lt;system&gt; tags that bypass the LLM pattern). PENTEST-1,2,3.
        name = LLMInputSanitizer.sanitizeForPrompt(name);
        description = LLMInputSanitizer.sanitizeForPrompt(description);

        // ✅ FIX: Normalizar nombre (trim)
        if (name != null) {
            name = name.trim();
        }
        if (name == null || name.isEmpty()) {
            throw new IllegalArgumentException("Service name cannot be empty");
        }

        // Validar nombre único
        validateUniqueName(company, name, null);

        // ✅ FIX S10: Validar duración (> 0 y <= 1440 minutos / 24 horas)
        if (durationMinutes <= 0) {
            throw new IllegalArgumentException("La duración debe ser mayor a 0 minutos");
        }
        if (durationMinutes > 1440) {
            throw new IllegalArgumentException("La duración no puede ser mayor a 1440 minutos (24 horas)");
        }

        // ✅ V17: Eliminado validación de breakAfterMinutes

        // ✅ FIX S11: Validar capacidad (>= 1)
        if (maxCapacity <= 0) {
            throw new IllegalArgumentException("La capacidad debe ser al menos 1");
        }

        // Validar lista de precios (CEO Q8=B, 2026-05-10):
        // Al crear un servicio, debe tener al menos un precio configurado.
        // Sin precios, MP no podría generar una preferencia de pago.
        if (prices == null || prices.isEmpty()) {
            throw new IllegalArgumentException("El servicio debe tener al menos un precio configurado");
        }
        validatePrices(prices);

        // ✅ CAUSA #2: Establecer isActive explícitamente ANTES del builder
        // ✅ CAUSA #18: Usar Boolean.TRUE para evitar autoboxing issues
        Boolean activeStatus = Boolean.TRUE;

        // ✅ V18: Normalizar isDefaultForNewProfessionals
        if (isDefaultForNewProfessionals == null) {
            isDefaultForNewProfessionals = Boolean.FALSE;
        }

        log.debug("[INFO] [ServiceServiceImpl] Building service with isActive={}, isDefaultForNewProfessionals={}",
                activeStatus, isDefaultForNewProfessionals);

        Service service = Service.builder()
                .company(company)
                .name(name)
                .description(description)
                .durationMinutes(durationMinutes)
                // ✅ V17: Eliminado breakAfterMinutes - los servicios no tienen descanso
                .maxCapacity(maxCapacity)
                .isActive(activeStatus) // ✅ CAUSA #3: Variable explícita, no literal
                .isDefaultForNewProfessionals(isDefaultForNewProfessionals) // ✅ V18: Auto-asignación
                // Deposit fields default to false/null on creation (owner configures later)
                .depositRequired(Boolean.FALSE)
                .depositAmount(null)
                .build();

        // Asociar precios al servicio ANTES del primer save.
        // La FK service_id se resuelve después del save, pero CascadeType.ALL persiste los
        // ServicePrice junto con el Service en el mismo flush — correcto con JPA cascade.
        buildPriceEntities(prices, service);

        // ✅ CAUSA #19: Verificar inmediatamente después del build
        log.debug("[INFO] [ServiceServiceImpl] After build - isActive: {}", service.getIsActive());

        // ✅ CAUSA #4: Verificar ANTES de guardar
        if (!Boolean.TRUE.equals(service.getIsActive())) {
            log.error("[ERROR] CRITICAL: Service builder returned isActive=false! Forcing to true before save.");
            service.setIsActive(true);
        }

        log.debug("[INFO] [ServiceServiceImpl] Before save - isActive: {}, name: '{}'",
                service.getIsActive(), service.getName());

        // ✅ CAUSA #5: Guardar y hacer flush inmediato
        service = serviceRepository.save(service);
        entityManager.flush(); // ✅ CAUSA #6: Forzar persistencia inmediata

        log.info("[INFO] [ServiceServiceImpl] Service saved with id: {} and name: '{}' - isActive: {}",
                service.getId(), service.getName(), service.getIsActive());

        // ✅ FIX #16-20: Refrescar desde BD para verificar valor real
        entityManager.refresh(service);

        Boolean isActiveAfterRefresh = service.getIsActive();
        log.info("[INFO] [ServiceServiceImpl] After refresh - isActive: {}", isActiveAfterRefresh);

        // ✅ FIX #16: Validación post-refresh (defensa en profundidad)
        if (isActiveAfterRefresh == null) {
            log.error("[ERROR] CRITICAL: Service {} has NULL isActive after refresh! This is a database issue. Fixing...",
                    service.getId());
            service.setIsActive(Boolean.TRUE);
            service = serviceRepository.save(service);
            entityManager.flush();
            entityManager.refresh(service);
            log.warn("[OK] Service {} corrected to active (was null). Final isActive: {}",
                    service.getId(), service.getIsActive());
        } else if (!Boolean.TRUE.equals(isActiveAfterRefresh)) {
            log.error("[ERROR] CRITICAL: Service {} was persisted as inactive! DB value: {}. Fixing...",
                    service.getId(), isActiveAfterRefresh);
            service.setIsActive(Boolean.TRUE);
            service = serviceRepository.save(service);
            entityManager.flush(); // ✅ FIX #17: Forzar segunda persistencia
            entityManager.refresh(service); // ✅ FIX #18: Verificar corrección
            log.warn("[OK] Service {} corrected to active. Final isActive: {}",
                    service.getId(), service.getIsActive());
        }

        // ✅ FIX #19: Verificación final antes de retornar
        Boolean finalIsActive = service.getIsActive();
        if (finalIsActive == null || !Boolean.TRUE.equals(finalIsActive)) {
            log.error("[ERROR] CRITICAL: Service {} final isActive check failed! Value: {}",
                    service.getId(), finalIsActive);
            throw new IllegalStateException(
                String.format("Service %d was created with invalid isActive (%s) despite all safeguards!",
                        service.getId(), finalIsActive));
        }

        log.info("[OK] [ServiceServiceImpl] Service {} successfully created and verified as ACTIVE", service.getId());

        return service;
    }

    /**
     * Valida la lista de precios antes de persistir.
     * Reglas: monto > 0, currency 3 chars uppercase, no duplicados de moneda.
     */
    private void validatePrices(List<ServicePriceRequestDTO> prices) {
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (ServicePriceRequestDTO p : prices) {
            if (p.getCurrency() == null || p.getCurrency().length() != 3) {
                throw new IllegalArgumentException(
                    "El código de moneda debe tener exactamente 3 caracteres (ej. ARS, USD)");
            }
            String upperCurrency = p.getCurrency().toUpperCase();
            if (!seen.add(upperCurrency)) {
                // Dos precios en la misma moneda: violación del UK uk_service_price_currency.
                // Se valida aquí para dar un error legible antes de que JPA lo detecte en flush.
                throw new IllegalArgumentException(
                    "No puede haber dos precios en la misma moneda: " + upperCurrency);
            }
            if (p.getAmount() == null || p.getAmount().compareTo(BigDecimal.ZERO) <= 0) {
                throw new IllegalArgumentException(
                    "El monto del precio en " + upperCurrency + " debe ser mayor a 0");
            }
        }
    }

    /**
     * Construye las entidades ServicePrice a partir de los DTOs y las agrega al servicio.
     * La relación CascadeType.ALL persiste los precios junto con el servicio en el mismo flush.
     */
    private void buildPriceEntities(List<ServicePriceRequestDTO> priceDTOs, Service service) {
        for (ServicePriceRequestDTO dto : priceDTOs) {
            ServicePrice sp = ServicePrice.builder()
                    .service(service)
                    .currency(dto.getCurrency().toUpperCase())
                    .amount(dto.getAmount())
                    .active(dto.getActive() != null ? dto.getActive() : Boolean.TRUE)
                    .build();
            service.getPrices().add(sp);
        }
    }

    @Override
    @Transactional
    public Service updateService(Long serviceId, String name, String description,
                                Integer durationMinutes,
                                Integer maxCapacity, List<ServicePriceRequestDTO> prices,
                                Boolean isDefaultForNewProfessionals) {
        log.debug("Updating service {}", serviceId);

        Service service = getServiceById(serviceId);

        // Sanitize free-text fields to prevent Stored XSS (HTML/XSS layer)
        if (name != null) name = InputSanitizer.sanitize(name);
        if (description != null) description = InputSanitizer.sanitize(description);

        // Defense-in-depth: strip LLM injection markers. HTML sanitize runs first (see create path).
        // PENTEST-1,2,3 / CWE-1338.
        if (name != null) name = LLMInputSanitizer.sanitizeForPrompt(name);
        if (description != null) description = LLMInputSanitizer.sanitizeForPrompt(description);

        // Validar nombre único si cambió
        if (name != null) {
            // ✅ FIX: Normalizar nombre (trim)
            name = name.trim();
            if (name.isEmpty()) {
                throw new IllegalArgumentException("Service name cannot be empty");
            }
            if (!name.equals(service.getName())) {
                validateUniqueName(service.getCompany(), name, serviceId);
                service.setName(name);
            }
        }

        if (description != null) {
            service.setDescription(description);
        }

        if (durationMinutes != null) {
            // ✅ FIX S10: Validar duración (> 0 y <= 1440 minutos / 24 horas)
            if (durationMinutes <= 0) {
                throw new IllegalArgumentException("La duración debe ser mayor a 0 minutos");
            }
            if (durationMinutes > 1440) {
                throw new IllegalArgumentException("La duración no puede ser mayor a 1440 minutos (24 horas)");
            }
            service.setDurationMinutes(durationMinutes);
        }

        // ✅ V17: Eliminado breakAfterMinutes - los servicios no tienen descanso

        if (maxCapacity != null) {
            // ✅ FIX S11: Validar capacidad (>= 1)
            if (maxCapacity <= 0) {
                throw new IllegalArgumentException("La capacidad debe ser al menos 1");
            }
            service.setMaxCapacity(maxCapacity);
        }

        // Actualizar precios si se enviaron (CEO Q8=B, 2026-05-10).
        // Estrategia: si prices != null, reemplazar TODA la lista (clear + addAll).
        // orphanRemoval=true en la relación se encarga de borrar las filas removidas en el flush.
        // Si prices == null, no se modifica la lista existente (campo omitido = sin cambio).
        if (prices != null) {
            validatePrices(prices);
            service.getPrices().clear();
            // BUG-FIX 2026-05-15: flush explícito DESPUÉS del clear() y ANTES de agregar nuevas
            // filas. Sin este flush, Hibernate puede reordenar los DELETEs y los INSERTs,
            // violando el constraint uk_service_price_currency (service_id, currency) al intentar
            // insertar ARS nuevo antes de borrar el ARS antiguo. El flush fuerza los DELETEs
            // primero, garantizando que los INSERTs posteriores no choquen con el constraint.
            entityManager.flush();
            buildPriceEntities(prices, service);
            log.debug("Prices updated for service {}: {} currencies", serviceId, prices.size());
        }

        // ✅ V18: Actualizar isDefaultForNewProfessionals si se proporciona
        if (isDefaultForNewProfessionals != null) {
            service.setIsDefaultForNewProfessionals(isDefaultForNewProfessionals);
            log.debug("Updated isDefaultForNewProfessionals to {} for service {}", isDefaultForNewProfessionals, serviceId);
        }

        service = serviceRepository.save(service);
        log.info("Service {} updated", serviceId);

        return service;
    }

    /**
     * Updates deposit configuration for a service (MercadoPago D4).
     * Called from ServiceController via updateService — fields are passed through CreateServiceRequestDTO.
     */
    @Override
    @Transactional
    public Service updateDepositConfig(Long serviceId, Boolean depositRequired, java.math.BigDecimal depositAmount) {
        Service service = getServiceById(serviceId);
        if (depositRequired != null) {
            service.setDepositRequired(depositRequired);
        }
        // depositAmount may be null when deposit is disabled
        service.setDepositAmount(depositAmount);
        return serviceRepository.save(service);
    }

    /**
     * Updates deposit mode and percentage for a service (LF-1 2026-04-28).
     * When switching to PERCENT: clears depositAmount to maintain XOR invariant.
     * When switching to FIXED:   clears depositPercent to maintain XOR invariant.
     * Service.@PrePersist/@PreUpdate acts as a second-layer guard for the XOR.
     */
    @Override
    @Transactional
    public Service updateDepositMode(Long serviceId, DepositMode depositMode, BigDecimal depositPercent) {
        Service service = getServiceById(serviceId);
        if (depositMode == DepositMode.PERCENT) {
            if (depositPercent == null) {
                throw new IllegalArgumentException(
                    "El porcentaje de seña es requerido cuando el modo es PORCENTAJE");
            }
            if (depositPercent.compareTo(BigDecimal.ZERO) < 0 || depositPercent.compareTo(new BigDecimal("100.00")) > 0) {
                throw new IllegalArgumentException(
                    "El porcentaje de seña debe estar entre 0 y 100");
            }
            service.setDepositMode(DepositMode.PERCENT);
            service.setDepositPercent(depositPercent);
            // XOR: clear the fixed amount when switching to PERCENT mode
            service.setDepositAmount(null);
        } else if (depositMode == DepositMode.FIXED) {
            service.setDepositMode(DepositMode.FIXED);
            // XOR: clear the percentage when switching to FIXED mode
            service.setDepositPercent(null);
            // depositAmount is managed separately via updateDepositConfig — leave as-is
        } else {
            // null depositMode: clear mode + percent (owner disabled percent mode)
            service.setDepositMode(null);
            service.setDepositPercent(null);
        }
        Service saved = serviceRepository.save(service);
        log.info("depositMode updated for service {}: mode={}, percent={}", serviceId, depositMode, depositPercent);
        return saved;
    }

    /**
     * Actualiza los flags de dynamic slots en el servicio (E-004 Opción B, 2026-04-20).
     * Patrón igual que updateDepositConfig — campo separado, firma de updateService sin cambios.
     * isMostRequested: badge "Más pedido" en ServiceSelector.
     * creditCost: costo en créditos para sistemas de paquetes.
     */
    @Override
    @Transactional
    public Service updateDynamicSlotsFlags(Long serviceId, Boolean isMostRequested, Integer creditCost) {
        Service service = getServiceById(serviceId);
        if (isMostRequested != null) {
            service.setIsMostRequested(isMostRequested);
        }
        if (creditCost != null) {
            if (creditCost < 1) {
                throw new IllegalArgumentException("El costo en créditos debe ser al menos 1");
            }
            service.setCreditCost(creditCost);
        }
        Service saved = serviceRepository.save(service);
        log.info("Dynamic slots flags updated for service {}: isMostRequested={}, creditCost={}", serviceId, isMostRequested, creditCost);
        return saved;
    }

    /**
     * Updates the info block for a service (LF-7 2026-04-28).
     * Pattern: same as updateDepositConfig — separate method avoids changing existing
     * updateService signature (stable contract for callers).
     * HTML sanitization is a double layer: jsoup in Service.@PrePersist/@PreUpdate covers
     * any path that reaches the DB, including direct repo saves not through this method.
     */
    @Override
    @Transactional
    public Service updateInfoBlock(Long serviceId, Boolean infoBlockEnabled, String infoBlockContent) {
        Service service = getServiceById(serviceId);
        if (infoBlockEnabled != null) {
            service.setInfoBlockEnabled(infoBlockEnabled);
        }
        // Null content clears the block (owner disabled or removed it)
        service.setInfoBlockContent(infoBlockContent != null && !infoBlockContent.isBlank() ? infoBlockContent : null);
        Service saved = serviceRepository.save(service);
        log.info("infoBlock updated for service {}: enabled={}, contentLength={}",
                serviceId, infoBlockEnabled, infoBlockContent != null ? infoBlockContent.length() : 0);
        return saved;
    }

    @Override
    @Transactional
    public void deactivateService(Long serviceId) {
        log.debug("Deactivating service {}", serviceId);

        Service service = getServiceById(serviceId);

        // Verificar si está en uso
        if (isServiceInUse(serviceId)) {
            log.warn("Cannot deactivate service {} - in use in active appointments", serviceId);
            throw new IllegalStateException("Service is in use in active appointments. Cannot deactivate.");
        }

        service.setIsActive(false);
        serviceRepository.save(service);

        log.info("Service {} deactivated", serviceId);
    }

    @Override
    @Transactional
    public Service activateService(Long serviceId) {
        log.debug("Activating service {}", serviceId);

        Service service = getServiceById(serviceId);
        service.setIsActive(true);
        Service saved = serviceRepository.save(service);

        log.info("Service {} activated", serviceId);
        return saved;
    }

    @Override
    @Transactional
    public void deleteService(Long serviceId) {
        log.debug("Deleting service {}", serviceId);

        Service service = getServiceById(serviceId);

        // Verificar si está en uso
        if (isServiceInUse(serviceId)) {
            throw new IllegalStateException("Service is in use. Cannot delete.");
        }

        serviceRepository.delete(service);
        log.info("Service {} deleted", serviceId);
    }

    @Override
    @Transactional(readOnly = true)
    public Service getServiceById(Long serviceId) {
        return serviceRepository.findById(serviceId)
                .orElseThrow(() -> new EntityNotFoundException("Service", serviceId));
    }

    @Override
    @Transactional(readOnly = true)
    public List<Service> getActiveServices(Company company) {
        log.info("[INFO] [ServiceService] Getting active services for company: {} (ID: {})",
                company.getName(), company.getId());
        List<Service> services = serviceRepository.findByCompanyAndIsActiveTrueOrderByNameAsc(company);
        log.info("[INFO] [ServiceService] Found {} active services for company {}", services.size(), company.getId());

        if (services.isEmpty()) {
            log.warn("[WARN] [ServiceService] NO ACTIVE SERVICES found for company {} ({})",
                    company.getId(), company.getName());
        } else {
            log.info("[INFO] [ServiceService] Active services:");
            for (Service service : services) {
                log.info("   - ID: {}, Name: '{}', Duration: {}min, Active: {}", 
                        service.getId(), service.getName(), service.getDurationMinutes(), service.getIsActive());
            }
        }
        
        return services;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Service> getAllServices(Company company) {
        log.debug("[INFO] [ServiceService] Getting ALL services (active and inactive) for company: {} (ID: {})",
                company.getName(), company.getId());
        List<Service> services = serviceRepository.findByCompany(company);

        // FIX #11-15: Validar y loggear cada servicio
        log.info("[INFO] [ServiceService] Found {} total services for company {}", services.size(), company.getId());
        for (Service service : services) {
            Boolean isActive = service.getIsActive();
            if (isActive == null) {
                log.warn("[WARN] [ServiceService] Service {} ('{}') has NULL isActive! This should not happen.",
                        service.getId(), service.getName());
            } else {
                log.debug("[INFO] [ServiceService] Service {} ('{}') - isActive: {}",
                        service.getId(), service.getName(), isActive);
            }
        }
        
        return services;
    }

    @Override
    @Transactional(readOnly = true)
    public List<Service> searchByName(Company company, String name) {
        return serviceRepository.searchByName(company, name);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Service> getIndividualServices(Company company) {
        return serviceRepository.findIndividualServices(company);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Service> getGroupServices(Company company) {
        return serviceRepository.findGroupServices(company);
    }
    
    @Override
    @Transactional(readOnly = true)
    public List<Service> getDefaultServicesForNewProfessionals(Company company) {
        log.debug("Getting default services for new professionals in company {}", company.getId());
        return serviceRepository.findByCompanyAndIsActiveAndIsDefaultForNewProfessionals(company, true, true);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isServiceInUse(Long serviceId) {
        return serviceRepository.isServiceInUse(serviceId);
    }

    @Override
    public void validateUniqueName(Company company, String name, Long excludeServiceId) {
        // ✅ FIX: Normalizar nombre antes de validar
        String normalizedName = name != null ? name.trim() : "";
        
        boolean exists;
        if (excludeServiceId != null) {
            exists = serviceRepository.existsByCompanyAndNameExcludingId(company, normalizedName, excludeServiceId);
        } else {
            exists = serviceRepository.existsByCompanyAndName(company, normalizedName);
        }

        if (exists) {
            // ✅ FIX: Mensaje más específico y claro
            throw new IllegalArgumentException("Ya existe un servicio con el nombre '" + normalizedName + "' en esta empresa. Los nombres deben ser únicos.");
        }
    }
}


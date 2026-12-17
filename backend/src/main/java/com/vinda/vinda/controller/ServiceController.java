package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.service.CreateServiceRequestDTO;
import com.vinda.vinda.model.dto.service.ServiceResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ServiceService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.mapper.ServiceMapper;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import org.springframework.transaction.annotation.Transactional;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Controller para gestión de servicios.
 * Solo accesible por OWNER/SUPERVISOR.
 *
 * V14: Agregada validación multi-tenant en operaciones por ID
 *
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Slf4j
@RestController
@RequestMapping("/api/services")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class ServiceController {

    private final ServiceService serviceService;
    private final ServiceMapper serviceMapper;
    private final SecurityUtils securityUtils;
    private final TenantFilterManager tenantFilterManager;

    /**
     * Crea un nuevo servicio.
     * POST /api/services
     *
     * BUG-FIX 2026-05-28 (atomicidad): el método ahora es @Transactional. Antes, createService()
     * tenía su propio @Transactional aislado; si las llamadas siguientes (updateDepositMode /
     * updateDepositConfig / updateInfoBlock) fallaban, el Service quedaba persistido como fila
     * fantasma — el siguiente intento del owner con el mismo nombre fallaba con "Ya existe un
     * servicio con el nombre X" y el frontend solo lo mostraba al refrescar. Al envolver todo en
     * una sola transacción del controller, cualquier exception lanza rollback completo.
     */
    @PostMapping
    @Transactional
    public ResponseEntity<ServiceResponseDTO> createService(
            @Valid @RequestBody CreateServiceRequestDTO request,
            Authentication authentication) {

        log.debug("Creating service: {}", request.getName());

        Company company = securityUtils.getCurrentOwnerCompany();

        com.vinda.vinda.model.entity.Service service = serviceService.createService(
                company,
                request.getName(),
                request.getDescription(),
                request.getDurationMinutes(),
                // ✅ V17: Eliminado breakAfterMinutes
                request.getMaxCapacity(),
                request.getPrices(),
                request.getIsDefaultForNewProfessionals() // ✅ V18: Auto-asignación
        );

        // defaultMeetingUrl ELIMINADO (2026-05-10 CEO Q3). Link de sesión virtual → Branch.meetingUrl.

        // BUG-FIX 2026-05-28 (gate por toggle): SOLO persistir config de seña si el owner activó
        // depositRequired. El frontend mantiene depositMode='PERCENT' como default UI aunque el
        // toggle esté apagado — si no gateamos acá, updateDepositMode tira "El porcentaje de seña
        // es requerido cuando el modo es PORCENTAJE" sobre un servicio que el owner quería sin seña.
        // El path con depositRequired=true sigue funcionando porque entra al if y valida % requerido.
        if (Boolean.TRUE.equals(request.getDepositRequired())) {
            // LF-1 Seña % (2026-04-28): persist depositMode + depositPercent if owner configured them.
            // Must run before updateDepositConfig so the XOR invariant in @PrePersist is consistent.
            if (request.getDepositMode() != null || request.getDepositPercent() != null) {
                service = serviceService.updateDepositMode(service.getId(), request.getDepositMode(), request.getDepositPercent());
            }
            // D4 deposit required + fixed amount (legacy / FIXED mode).
            service = serviceService.updateDepositConfig(service.getId(), Boolean.TRUE, request.getDepositAmount());
        } else if (request.getDepositRequired() != null) {
            // Owner explícitamente apagó la seña: limpiar el flag a false (default ya es FALSE en
            // el builder de createService, pero esto cubre un toggle on→off vía PUT y mantiene
            // coherencia del state).
            service = serviceService.updateDepositConfig(service.getId(), Boolean.FALSE, null);
        }

        // LF-7 Info Block (2026-04-28): persist if owner enabled/configured the info block.
        // Sanitization happens in Service.@PrePersist via jsoup (server-side XSS defense).
        if (request.getInfoBlockEnabled() != null || request.getInfoBlockContent() != null) {
            service = serviceService.updateInfoBlock(service.getId(), request.getInfoBlockEnabled(), request.getInfoBlockContent());
        }

        return ResponseEntity.status(HttpStatus.CREATED).body(serviceMapper.toDTO(service));
    }

    /**
     * Obtiene todos los servicios de la empresa del usuario (activos e inactivos).
     * GET /api/services
     * 
     * ✅ V17: Devuelve todos los servicios para permitir filtrado en frontend
     */
    @GetMapping
    public ResponseEntity<List<ServiceResponseDTO>> getActiveServices(Authentication authentication) {
        Company company = securityUtils.getCurrentOwnerCompany();

        // ✅ V17: Devolver todos los servicios (activos e inactivos) para permitir filtrado
        List<com.vinda.vinda.model.entity.Service> services = serviceService.getAllServices(company);
        
        log.debug("[INFO] [ServiceController] Mapping {} services to DTOs", services.size());
        
        List<ServiceResponseDTO> dtos = services.stream()
                .map(serviceMapper::toDTO)
                .collect(Collectors.toList());
        
        log.info("[INFO] [ServiceController] Returning {} service DTOs (active: {}, inactive: {})",
                dtos.size(),
                dtos.stream().filter(dto -> Boolean.TRUE.equals(dto.getIsActive())).count(),
                dtos.stream().filter(dto -> !Boolean.TRUE.equals(dto.getIsActive())).count());

        return ResponseEntity.ok(dtos);
    }

    /**
     * Obtiene un servicio por ID.
     * GET /api/services/{id}
     * 
     * V14: Valida que el servicio pertenezca a la company del usuario
     */
    @GetMapping("/{id}")
    public ResponseEntity<ServiceResponseDTO> getServiceById(
            @PathVariable Long id,
            Authentication authentication) {
        
        UserAccount user = securityUtils.getCurrentUserAccount();
        com.vinda.vinda.model.entity.Service service = serviceService.getServiceById(id);

        // V14: Validate multi-tenant access
        securityUtils.validateCompanyAccess(user, service.getCompany());
        tenantFilterManager.enableFilter(service.getCompany().getId());
        
        return ResponseEntity.ok(serviceMapper.toDTO(service));
    }

    /**
     * Actualiza un servicio.
     * PUT /api/services/{id}
     * 
     * V14: Valida que el servicio pertenezca a la company del usuario
     * ✅ Valida que el servicio esté activo antes de permitir edición
     */
    @PutMapping("/{id}")
    @Transactional
    public ResponseEntity<ServiceResponseDTO> updateService(
            @PathVariable Long id,
            @Valid @RequestBody CreateServiceRequestDTO request,
            Authentication authentication) {
        
        log.debug("Updating service {}: {}", id, request.getName());

        UserAccount user = securityUtils.getCurrentUserAccount();
        
        // V14: Validar acceso antes de actualizar
        com.vinda.vinda.model.entity.Service existingService = serviceService.getServiceById(id);
        securityUtils.validateCompanyAccess(user, existingService.getCompany());
        tenantFilterManager.enableFilter(existingService.getCompany().getId());
        
        // ✅ Validar que el servicio esté activo
        if (!existingService.getIsActive()) {
            log.warn("[ERROR] Attempt to update archived service {}: {}", id, existingService.getName());
            throw new IllegalStateException("No se puede editar un servicio archivado. Reactívalo primero.");
        }

        com.vinda.vinda.model.entity.Service service = serviceService.updateService(
                id,
                request.getName(),
                request.getDescription(),
                request.getDurationMinutes(),
                // ✅ V17: Eliminado breakAfterMinutes
                request.getMaxCapacity(),
                request.getPrices(),
                request.getIsDefaultForNewProfessionals() // ✅ V18: Auto-asignación
        );

        // MercadoPago deposit configuration (D4 + LF-1 2026-04-28).
        // BUG-FIX 2026-05-28: gate por depositRequired igual que en createService — el frontend
        // mantiene depositMode='PERCENT' como default UI aunque el toggle esté apagado. Sin este
        // gate, updateDepositMode lanza "El porcentaje de seña es requerido..." sobre servicios
        // que el owner quiere sin seña. El path con seña activa (depositRequired=true) sigue
        // exigiendo % > 0 o monto FIXED — invariante preservada.
        if (Boolean.TRUE.equals(request.getDepositRequired())) {
            // updateDepositMode handles depositMode + depositPercent (PERCENT path, LF-1).
            // Order matters: mode first (sets XOR), then required flag + amount.
            if (request.getDepositMode() != null || request.getDepositPercent() != null) {
                service = serviceService.updateDepositMode(id, request.getDepositMode(), request.getDepositPercent());
            }
            service = serviceService.updateDepositConfig(id, Boolean.TRUE, request.getDepositAmount());
        } else if (Boolean.FALSE.equals(request.getDepositRequired())) {
            // Owner desactivó la seña (toggle on→off). Limpiar el flag — los campos depositPercent/
            // depositAmount se dejan en lo que pase porque Service.@PreUpdate validateDepositModeXor()
            // hace early-return cuando depositRequired=false (no se valida XOR ni rangos).
            service = serviceService.updateDepositConfig(id, Boolean.FALSE, null);
        }
        // request.getDepositRequired() == null: el owner no tocó la sección de seña en este PUT;
        // no llamamos a updateDeposit* para no sobreescribir lo que ya estaba en DB.

        // E-004 Opción B (2026-04-20): persist isMostRequested / creditCost if sent by owner admin UI
        if (request.getIsMostRequested() != null || request.getCreditCost() != null) {
            service = serviceService.updateDynamicSlotsFlags(id, request.getIsMostRequested(), request.getCreditCost());
        }

        // defaultMeetingUrl ELIMINADO (2026-05-10 CEO Q3). Link de sesión virtual → Branch.meetingUrl.

        // LF-7 Info Block (2026-04-28): persist if owner sent any info block field.
        // Null content is valid (clears the block). infoBlockEnabled=false + null content = disabled.
        if (request.getInfoBlockEnabled() != null || request.getInfoBlockContent() != null) {
            service = serviceService.updateInfoBlock(id, request.getInfoBlockEnabled(), request.getInfoBlockContent());
        }

        return ResponseEntity.ok(serviceMapper.toDTO(service));
    }

    /**
     * Desactiva un servicio (soft delete).
     * DELETE /api/services/{id}
     * 
     * V14: Valida que el servicio pertenezca a la company del usuario
     */
    @DeleteMapping("/{id}")
    public ResponseEntity<Void> deactivateService(
            @PathVariable Long id,
            Authentication authentication) {
        
        log.debug("Deactivating service {}", id);

        UserAccount user = securityUtils.getCurrentUserAccount();
        
        // V14: Validar acceso antes de desactivar
        com.vinda.vinda.model.entity.Service service = serviceService.getServiceById(id);
        securityUtils.validateCompanyAccess(user, service.getCompany());
        tenantFilterManager.enableFilter(service.getCompany().getId());
        
        serviceService.deactivateService(id);
        return ResponseEntity.noContent().build();
    }

    /**
     * Reactiva un servicio.
     * PATCH /api/services/{id}/activate
     * 
     * V14: Valida que el servicio pertenezca a la company del usuario
     */
    @PatchMapping("/{id}/activate")
    public ResponseEntity<ServiceResponseDTO> activateService(
            @PathVariable Long id,
            Authentication authentication) {
        
        log.debug("Activating service {}", id);

        UserAccount user = securityUtils.getCurrentUserAccount();

        // V14: Validate access before activating
        com.vinda.vinda.model.entity.Service service = serviceService.getServiceById(id);
        securityUtils.validateCompanyAccess(user, service.getCompany());
        tenantFilterManager.enableFilter(service.getCompany().getId());

        com.vinda.vinda.model.entity.Service updatedService = serviceService.activateService(id);
        return ResponseEntity.ok(serviceMapper.toDTO(updatedService));
    }

    /**
     * Busca servicios por nombre.
     * GET /api/services/search?name=...
     */
    @GetMapping("/search")
    public ResponseEntity<List<ServiceResponseDTO>> searchServices(
            @RequestParam String name,
            Authentication authentication) {
        
        Company company = securityUtils.getCurrentOwnerCompany();

        List<com.vinda.vinda.model.entity.Service> services = serviceService.searchByName(company, name);
        List<ServiceResponseDTO> dtos = services.stream()
                .map(serviceMapper::toDTO)
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }
}


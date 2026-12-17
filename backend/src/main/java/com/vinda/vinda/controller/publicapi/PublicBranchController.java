package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.company.BranchPublicDTO;
import com.vinda.vinda.model.dto.company.ServiceWallDTO;
import com.vinda.vinda.model.dto.service.ServicePriceResponseDTO;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.ServiceService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controller público para operaciones con sucursales.
 * Endpoints accesibles sin autenticación para el flujo de booking.
 */
@RestController
@RequestMapping("/api/branches")
@RequiredArgsConstructor
@Slf4j
public class PublicBranchController {

    private final BranchService branchService;
    private final ServiceService serviceService;

    /**
     * Obtiene información de una sucursal específica.
     * 
     * GET /api/branches/{branchId}
     */
    @GetMapping("/{branchId}")
    public ResponseEntity<BranchPublicDTO> getBranchById(@PathVariable Long branchId) {
        log.info("📍 [PUBLIC-BRANCH] Getting branch: {}", branchId);
        
        Branch branch = branchService.findById(branchId);
        
        // Validar que la sucursal esté activa
        if (!branch.getIsActive()) {
            log.warn("📍 [PUBLIC-BRANCH] Branch {} is inactive", branchId);
            return ResponseEntity.notFound().build();
        }
        
        // Convertir a DTO para evitar problemas de serialización con Hibernate proxies
        BranchPublicDTO branchDTO = BranchPublicDTO.builder()
                .id(branch.getId())
                .name(branch.getName())
                .address(branch.getAddress())
                .country(branch.getCountry())
                .state(branch.getState())
                .city(branch.getCity())
                .phone(branch.getPhone())
                .isVirtual(branch.getIsVirtual())
                // BUG FIX 2026-05-29: el endpoint público omitía meetingUrl; el cliente veía
                // el cartel "El profesional todavía no cargó el link" aun con link configurado.
                // OwnerBranchController ya lo expone; PublicBranchController debe igualarlo
                // para que BookingConfirmation.VirtualSessionCard renderice el link real.
                // SECURITY: meetingUrl es público — visible a cualquiera que reserve un turno virtual.
                .meetingUrl(branch.getMeetingUrl())
                .timezone(branch.getTimezone())
                .isActive(branch.getIsActive())
                // FIX-HC-2 (2026-05-22): exponer username + manualConfirmationRequired +
                // bookingWelcomeMessage en CompanyBasicInfo. Necesario para que UnifiedSearchPage
                // → BranchBookingModal pueda bifurcar a flujo Laura. SECURITY R1: coordinator*
                // SE EXCLUYEN (datos privados del owner, no del cliente).
                .company(BranchPublicDTO.CompanyBasicInfo.builder()
                        .id(branch.getCompany().getId())
                        .name(branch.getCompany().getName())
                        .username(branch.getCompany().getUsername())
                        .manualConfirmationRequired(branch.getCompany().isManualConfirmationRequired())
                        .bookingWelcomeMessage(branch.getCompany().getBookingWelcomeMessage())
                        .build())
                .build();
        
        log.info("📍 [PUBLIC-BRANCH] Branch {} from company {} ({})", 
                branchDTO.getName(), branchDTO.getCompany().getName(), branchDTO.getCompany().getId());
        
        return ResponseEntity.ok(branchDTO);
    }

    /**
     * Obtiene los servicios disponibles en una sucursal.
     * 
     * GET /api/branches/{branchId}/services
     */
    @GetMapping("/{branchId}/services")
    public ResponseEntity<List<ServiceWallDTO>> getBranchServices(@PathVariable Long branchId) {
        log.info("[PUBLIC-BRANCH] Getting services for branch: {}", branchId);
        
        Branch branch = branchService.findById(branchId);
        if (!branch.getIsActive()) {
            return ResponseEntity.notFound().build();
        }
        
        List<Service> services = serviceService.getActiveServices(branch.getCompany());

        Long companyId = branch.getCompany().getId();
        List<ServiceWallDTO> dtos = services.stream()
                .map(s -> ServiceWallDTO.builder()
                        .id(s.getId())
                        .name(s.getName())
                        .description(s.getDescription())
                        .durationMinutes(s.getDurationMinutes())
                        .maxCapacity(s.getMaxCapacity())
                        .prices(s.getActivePrices().stream()
                                .map(p -> ServicePriceResponseDTO.builder()
                                        .id(p.getId())
                                        .currency(p.getCurrency())
                                        .amount(p.getAmount())
                                        .active(p.getActive())
                                        .build())
                                .toList())
                        .companyId(companyId)
                        .depositRequired(s.getDepositRequired())
                        .depositAmount(s.getDepositAmount())
                        // E-004 Opción B: campos reales — isMostRequested para badge social proof,
                        // creditCost para sistema de paquetes (default 1 si la entity lo tiene).
                        .isMostRequested(Boolean.TRUE.equals(s.getIsMostRequested()))
                        .creditCost(s.getCreditCost() != null ? s.getCreditCost() : 1)
                        .build())
                .toList();
        
        return ResponseEntity.ok(dtos);
    }
}


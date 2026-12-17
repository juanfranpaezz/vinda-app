package com.vinda.vinda.service.mapper;

import com.vinda.vinda.model.dto.service.ServicePriceResponseDTO;
import com.vinda.vinda.model.dto.service.ServiceResponseDTO;
import com.vinda.vinda.model.entity.Service;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Collections;
import java.util.List;

/**
 * Mapper para Service entity.
 *
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Slf4j
@Component
public class ServiceMapper {

    public ServiceResponseDTO toDTO(Service service) {
        if (service == null) {
            return null;
        }

        // Entity @PrePersist guarantees isActive is never null; default = true.
        boolean isActive = Boolean.TRUE.equals(service.getIsActive());
        boolean isDefaultForNewProfessionals = Boolean.TRUE.equals(service.getIsDefaultForNewProfessionals());

        // Mapear lista de precios — getActivePrices() filtra solo los active=true.
        // La relación es LAZY: si el contexto de persistencia ya está cerrado este acceso
        // lanzaría LazyInitializationException. El controller usa @Transactional así que
        // el contexto está abierto; usar getActivePrices() es seguro en ese path.
        List<ServicePriceResponseDTO> priceDTOs = mapPrices(service);

        return ServiceResponseDTO.builder()
                .id(service.getId())
                .companyId(service.getCompany() != null ? service.getCompany().getId() : null)
                .companyName(service.getCompany() != null ? service.getCompany().getName() : null)
                .name(service.getName())
                .description(service.getDescription())
                .durationMinutes(service.getDurationMinutes())
                // ✅ V17: Eliminado breakAfterMinutes - los servicios no tienen descanso
                .maxCapacity(service.getMaxCapacity())
                .prices(priceDTOs)
                .isActive(isActive) // ✅ FIX: Usar valor validado (nunca null)
                .isDefaultForNewProfessionals(isDefaultForNewProfessionals) // ✅ V18: Auto-asignación
                // MercadoPago deposit fields (D4 + LF-1 2026-04-28)
                .depositRequired(Boolean.TRUE.equals(service.getDepositRequired()))
                .depositMode(service.getDepositMode())
                .depositPercent(service.getDepositPercent())
                .depositAmount(service.getDepositAmount())
                // E-004 Opción B: campos reales para admin UI — owner puede ver y editar desde ServicesManagement
                .isMostRequested(Boolean.TRUE.equals(service.getIsMostRequested()))
                .creditCost(service.getCreditCost() != null ? service.getCreditCost() : 1)
                // defaultMeetingUrl ELIMINADO (2026-05-10 CEO Q3). El link de sesión vive en Branch.meetingUrl.
                // LF-7 Info Block (2026-04-28): exponer al frontend (admin edit + cliente modal)
                .infoBlockEnabled(Boolean.TRUE.equals(service.getInfoBlockEnabled()))
                // infoBlockContent ya está sanitizado por jsoup en @PrePersist/@PreUpdate — safe to return as-is
                .infoBlockContent(service.getInfoBlockContent())
                .createdAt(service.getCreatedAt())
                .updatedAt(service.getUpdatedAt())
                .build();
    }

    /**
     * Convierte los precios activos de la entity a DTOs de respuesta.
     *
     * Retorna lista vacía (no null) si el servicio no tiene precios configurados —
     * evita NullPointerException en el frontend al iterar la lista.
     */
    private List<ServicePriceResponseDTO> mapPrices(Service service) {
        if (service.getPrices() == null || service.getPrices().isEmpty()) {
            return Collections.emptyList();
        }
        return service.getActivePrices().stream()
                .map(p -> ServicePriceResponseDTO.builder()
                        .id(p.getId())
                        .currency(p.getCurrency())
                        .amount(p.getAmount())
                        .active(p.getActive())
                        .build())
                .toList();
    }
}

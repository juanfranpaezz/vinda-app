package com.vinda.vinda.model.dto.company;

import com.vinda.vinda.model.dto.service.ServicePriceResponseDTO;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * Representación pública de un servicio (muro de empresa y endpoints públicos).
 * Excluye campos internos: isDefaultForNewProfessionals, createdAt, updatedAt.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ServiceWallDTO {
    private Long id;
    private String name;
    private String description;
    private Integer durationMinutes;
    private Integer maxCapacity;

    /**
     * Lista de precios activos del servicio en distintas monedas (CEO Q8=B, 2026-05-10).
     * El cliente ve todos los precios disponibles y elige con qué moneda quiere pagar.
     * Reemplaza los campos planos price + currency.
     */
    private List<ServicePriceResponseDTO> prices;

    // D4: MercadoPago deposit fields — needed by client booking flow to show "Pagar seña" button.
    // companyId is required to call POST /api/payments/create-preference.
    private Long companyId;
    private Boolean depositRequired;
    private BigDecimal depositAmount;

    // E-004 Opción B (2026-04-20): campos reales de la entity — NO hardcode.
    // isMostRequested → badge "Más pedido" en ServiceSelector (social proof Cialdini).
    // creditCost → costo en créditos para sistemas de paquetes; fallback 1 en AvailabilityView.
    private Boolean isMostRequested;
    private Integer creditCost;
}

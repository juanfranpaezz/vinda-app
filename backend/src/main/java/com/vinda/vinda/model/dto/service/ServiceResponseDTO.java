package com.vinda.vinda.model.dto.service;

import com.vinda.vinda.model.enums.DepositMode;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

/**
 * DTO para respuesta de servicio.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ServiceResponseDTO {
    
    private Long id;
    private Long companyId;
    private String companyName;
    private String name;
    private String description;
    private int durationMinutes;
    // ✅ V17: Eliminado breakAfterMinutes - los servicios no tienen descanso
    private int maxCapacity;

    /**
     * Lista de precios activos del servicio en distintas monedas (CEO Q8=B, 2026-05-10).
     * Reemplaza los campos planos price + currency. El frontend itera esta lista para mostrar
     * el precio en la moneda que el cliente seleccionó.
     */
    private List<ServicePriceResponseDTO> prices;

    private Boolean isActive; // ✅ FIX: Cambiar a Boolean para manejar null correctamente
    private Boolean isDefaultForNewProfessionals; // ✅ V18: Flag para auto-asignación a nuevos profesionales

    // MercadoPago deposit fields (D4 + LF-1 2026-04-28)
    private Boolean depositRequired;
    private DepositMode depositMode;
    private BigDecimal depositPercent;
    private BigDecimal depositAmount;

    // E-004 Opción B (2026-04-20): campos reales para admin UI del owner
    private Boolean isMostRequested;
    private Integer creditCost;

    // defaultMeetingUrl ELIMINADO (2026-05-10 CEO Q3). Ver Branch.meetingUrl para el nuevo campo.

    // LF-7 Info Block (2026-04-28): contenido HTML informativo configurable por el owner.
    // infoBlockContent está sanitizado server-side con jsoup antes de persistir.
    // El frontend renderiza con DOMPurify como segunda capa de defensa XSS.
    private Boolean infoBlockEnabled;
    private String infoBlockContent;

    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}


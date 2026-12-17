package com.vinda.vinda.model.dto.service;

import com.vinda.vinda.model.enums.DepositMode;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

/**
 * DTO para crear un servicio.
 *
 * Validation annotations prevent corrupted data (negative price, zero duration, blank name).
 *
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateServiceRequestDTO {

    @NotBlank(message = "El nombre del servicio no puede estar vacío")
    private String name;

    private String description;

    @Min(value = 1, message = "La duración debe ser al menos 1 minuto")
    private int durationMinutes;

    // ✅ V17: Eliminado breakAfterMinutes - los servicios no tienen descanso
    @Min(value = 1, message = "La capacidad máxima debe ser al menos 1")
    private int maxCapacity;

    /**
     * Lista de precios del servicio en distintas monedas (CEO Q8=B, 2026-05-10).
     * Al menos un precio requerido al crear. Cada precio tiene moneda + monto.
     * En update: si se envía la lista, reemplaza completamente los precios existentes
     * (orphanRemoval=true en la relación). Si no se envía (null), no se modifica.
     */
    private List<ServicePriceRequestDTO> prices;

    private Boolean isDefaultForNewProfessionals; // ✅ V18: Flag para auto-asignación a nuevos profesionales

    // MercadoPago deposit fields (D4 + LF-1 2026-04-28)
    private Boolean depositRequired;

    /**
     * Modo de cálculo de la seña (LF-1 2026-04-28).
     * PERCENT = usar depositPercent. FIXED = usar depositAmount (legacy D4).
     * NULL = sin seña o heredado del modo anterior.
     */
    private DepositMode depositMode;

    /**
     * Porcentaje de seña al reservar (LF-1 2026-04-28).
     * Solo aplica cuando depositMode = PERCENT. Rango: 0.00–100.00.
     * BigDecimal: precisión monetaria obligatoria (no float/double).
     */
    @DecimalMin(value = "0.00", message = "El porcentaje de seña no puede ser negativo")
    @DecimalMax(value = "100.00", message = "El porcentaje de seña no puede superar 100%")
    private BigDecimal depositPercent;

    @DecimalMin(value = "0.0", message = "El monto de la seña no puede ser negativo")
    private BigDecimal depositAmount;

    // E-004 Opción B (2026-04-20): owner puede marcar servicio como "Más pedido" y configurar créditos
    private Boolean isMostRequested;

    @Min(value = 1, message = "El costo en créditos debe ser al menos 1")
    private Integer creditCost;

    // LF-7 Info Block (2026-04-28): contenido HTML informativo configurable por el owner.
    // El controller persiste via updateInfoBlock() — mismo patrón que updateDepositConfig.
    // HTML es sanitizado server-side en Service.@PrePersist/@PreUpdate con jsoup Safelist.basic().
    private Boolean infoBlockEnabled;

    // Nullable: NULL cuando infoBlockEnabled=false. Max en DB: TEXT (sin límite forzado en DTO).
    private String infoBlockContent;
}


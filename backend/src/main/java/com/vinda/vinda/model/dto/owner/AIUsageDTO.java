package com.vinda.vinda.model.dto.owner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * DTO con el consumo mensual de IA (Anthropic) de la empresa autenticada.
 *
 * Servido por GET /api/owner/ai-usage (OwnerAIUsageController). Permite que el dueño
 * vea cuánto IA consumió en el mes actual y cuánto le falta para el tope.
 *
 * Q5=B (CEO 2026-05-11): cap mensual configurable, default $10 USD/mes per-empresa.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AIUsageDTO {

    /** Empresa para la que se reporta el consumo (siempre la del JWT — no admite IDOR). */
    private Long companyId;

    /** Costo USD acumulado en el ciclo mensual actual. Precisión: 4 decimales. */
    private BigDecimal costUsd;

    /** Tope mensual configurado (USD). En V1.0 mismo para todas las empresas. */
    private BigDecimal capUsd;

    /** Fracción consumida 0–100 (porcentaje, no ratio). Útil para barra de progreso. */
    private BigDecimal percentUsed;

    /**
     * Fecha del primer día del ciclo mensual actual.
     * El reset se hace lazy en la primera llamada IA del mes siguiente, NO en cron.
     */
    private LocalDate periodStart;

    /** Días restantes hasta el reset (primer día del próximo mes). */
    private Integer daysRemaining;

    /** TRUE si el cap fue alcanzado y nuevas llamadas IA están bloqueadas. */
    private boolean blocked;
}

package com.vinda.vinda.exception;

import lombok.Getter;

import java.math.BigDecimal;

/**
 * Lanzada cuando una empresa alcanzó el tope mensual de uso de IA (Anthropic API).
 *
 * Implementa Q5=B (CEO 2026-05-11): contador mensual de costo Anthropic per-empresa
 * persistido en MySQL, con cap configurable (default 10.00 USD/mes) que bloquea nuevas
 * llamadas IA cuando se excede. Mapeada a HTTP 429 por GlobalExceptionHandler.
 *
 * Origen: revisor AI prompt injection 2026-05-10 — "tope mensual Anthropic NO implementado
 * (solo comentario sin enforcement, 200/hora × 5 IPs = quema en menos de 30min)".
 *
 * Diferencia con rate-limits existentes:
 *  - MAX_CALLS_PER_SESSION_PER_HOUR / MAX_CALLS_PER_COMPANY_PER_HOUR (VindaAIService):
 *    in-memory, per-hour, per-session/company. No sobreviven restart.
 *  - Cap mensual (este): persistido en MySQL, per-empresa, basado en costo USD real
 *    (no en cantidad de llamadas). Sobrevive restart.
 *
 * Los 3 layers coexisten: una empresa puede pasar el rate-limit per-hour y aún así
 * golpear el cap mensual si las llamadas son caras (Sonnet con prompts grandes).
 */
@Getter
public class AnthropicMonthlyCapException extends RuntimeException {

    private final Long companyId;
    private final BigDecimal currentCostUsd;
    private final BigDecimal capUsd;

    public AnthropicMonthlyCapException(Long companyId, BigDecimal currentCostUsd, BigDecimal capUsd) {
        super(String.format("Company %d reached monthly Anthropic AI cap: $%s / $%s USD",
                companyId, currentCostUsd, capUsd));
        this.companyId = companyId;
        this.currentCostUsd = currentCostUsd;
        this.capUsd = capUsd;
    }
}

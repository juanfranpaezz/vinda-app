package com.vinda.vinda.model.enums;

/**
 * Estados de una ausencia profesional.
 *
 * Flujo solicitud:  REQUESTED → APPROVED / REJECTED
 * Flujo directo:    (owner crea) → APPROVED
 * Cancelación:      REQUESTED / APPROVED → CANCELLED
 *
 * ACTIVE y FINISHED se derivan de las fechas:
 *   - APPROVED + startDate <= hoy <= endDate → "activa"
 *   - APPROVED + endDate < hoy → "finalizada"
 *
 * @since Sprint 4 — Rediseño #23
 */
public enum AbsenceStatus {

    REQUESTED,
    APPROVED,
    REJECTED,
    CANCELLED;

    public boolean isPending() {
        return this == REQUESTED;
    }

    public boolean isEffective() {
        return this == APPROVED;
    }

    public boolean isFinal() {
        return this == REJECTED || this == CANCELLED;
    }

    public boolean isCancellable() {
        return this == REQUESTED || this == APPROVED;
    }
}

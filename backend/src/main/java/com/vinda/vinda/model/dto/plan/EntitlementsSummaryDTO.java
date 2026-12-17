package com.vinda.vinda.model.dto.plan;

import com.vinda.vinda.model.enums.SubscriptionPlan;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Resumen agregado de límites + uso actual para el panel del owner.
 *
 * <p>Endpoint consumidor: {@code GET /api/owner/entitlements} (Pricing V4 — D6.x).
 * Frontend lo usa para barras de progreso ("3 de 10 profesionales", etc.).
 *
 * <p>Convención: {@code null} en cualquier {@code max*} significa "ilimitado".
 * El frontend debe mostrar "∞" en UI cuando el valor es null.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class EntitlementsSummaryDTO {

    /** Plan activo de la empresa. */
    private SubscriptionPlan plan;

    // ─── Capacidades cuantitativas ──────────────────────────────────────────────

    /** Máximo de sucursales (Branch). {@code null} = ilimitado. */
    private Integer maxBranches;
    /** Sucursales activas actualmente. */
    private int currentBranches;
    /** {@code true} si la empresa puede crear una sucursal más. */
    private boolean canAddBranch;

    /**
     * Máximo de salas por sucursal. Reportado como límite "por sucursal", no global.
     * El frontend valida contra la sucursal activa del flujo. {@code null} = ilimitado.
     */
    private Integer maxRoomsPerBranch;
    /**
     * Salas en la sucursal con MÁS salas (peor caso para gating).
     * Si el negocio tiene 2 sucursales con 2 y 4 salas, este campo es 4.
     */
    private int currentMaxRoomsAcrossBranches;
    /** {@code true} si al menos una sucursal puede recibir una sala más. */
    private boolean canAddRoomToAnyBranch;

    /** Máximo de profesionales activos. {@code null} = ilimitado. */
    private Integer maxProfessionals;
    /** Profesionales activos actualmente. */
    private int currentProfessionals;
    /** {@code true} si la empresa puede asignar un profesional más. */
    private boolean canAddProfessional;

    /** Máximo de turnos por mes calendario. {@code null} = ilimitado. */
    private Integer maxMonthlyAppointments;
    /** Turnos creados en el mes calendario actual. */
    private int currentMonthlyAppointments;
    /** {@code true} si la empresa puede crear un turno más este mes. */
    private boolean canCreateAppointment;

    // ─── Features cualitativas (V1.0: TODAS true — Variante A Bloque B) ─────────

    private boolean featureWhatsappAi;
    private boolean featureRecordatorios;
    private boolean featureMembresias;
    private boolean featureLoyalty;
    private boolean featureReports;
    private boolean featureDynamicSlots;
}

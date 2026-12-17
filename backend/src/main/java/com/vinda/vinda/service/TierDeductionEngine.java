package com.vinda.vinda.service;

import com.vinda.vinda.model.entitlement.PlanCapacityLimits;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * Motor de deducción de tier a partir de capacidad declarada del negocio.
 *
 * <p><b>Single source of truth server-side.</b> Replica exacta del algoritmo
 * {@code computeTierLocally} definido en {@code businessOnboardingAPI.js} (frontend).
 * Cualquier cambio en los umbrales DEBE actualizarse en ambos lugares — anti-patrón
 * crítico a evitar: divergencia silente frontend/backend.
 *
 * <p>Algoritmo: evalúa tiers de menor a mayor (ESENCIAL → ASISTENTE → SECRETARIA → OFICINA).
 * El primer tier que puede CONTENER (sucursales, maxSalas, profesionales) es el elegido.
 * OFICINA tiene límites {@link PlanCapacityLimits#UNLIMITED} → siempre encaja (fallback).
 *
 * <p>Enterprise threshold (Q-D5-5=A): {@code > 30 profesionales OR > 5 sucursales}.
 * El flag isEnterprise se calcula con el conteo ORIGINAL de profesionales
 * (sin planeaCrecer), porque el threshold refleja la realidad actual del negocio.
 *
 * @see PlanCapacityLimits para los caps canónicos por plan.
 * @see <a href="frontend/src/api/businessOnboardingAPI.js">businessOnboardingAPI.js</a>
 */
@Component
public class TierDeductionEngine {

    // Enterprise threshold — Q-D5-5=A (CEO 2026-04-28).
    // Si CEO ajusta: 1-line change aquí + mismo cambio en businessOnboardingAPI.js.
    static final int ENTERPRISE_MAX_BRANCHES = 5;     // > 5 sucursales → Enterprise
    static final int ENTERPRISE_MAX_PROFESSIONALS = 30; // > 30 profesionales → Enterprise

    /**
     * Orden de evaluación: menor a mayor tier. El TIER_ORDER importa — OFICINA siempre
     * encaja (Infinity/MAX_VALUE) y es el fallback si los anteriores no encajan.
     */
    private static final SubscriptionPlan[] TIER_ORDER = {
            SubscriptionPlan.ESENCIAL,
            SubscriptionPlan.ASISTENTE,
            SubscriptionPlan.SECRETARIA,
            SubscriptionPlan.OFICINA
    };

    /**
     * Resultado de la deducción: plan + flag Enterprise.
     *
     * @param plan         plan deducido (nunca null; OFICINA es el fallback)
     * @param isEnterprise true si la capacidad supera el umbral Enterprise
     */
    public record TierResult(SubscriptionPlan plan, boolean isEnterprise) {}

    /**
     * Deduce el tier mínimo que puede contener la capacidad declarada del negocio.
     *
     * @param sucursales      cantidad de sucursales (>= 1; validado por caller)
     * @param salasPorSucursal lista de salas por sucursal (puede ser null/vacía → asumir [1])
     * @param profesionales   cantidad de profesionales (>= 1; validado por caller)
     * @param planeaCrecer    si true, suma 1 al conteo de profesionales para el cálculo (E-16)
     * @return TierResult con plan deducido + flag isEnterprise
     * @throws IllegalArgumentException si sucursales < 1 o profesionales < 1
     */
    public TierResult computeTier(int sucursales, List<Integer> salasPorSucursal,
                                   int profesionales, boolean planeaCrecer) {
        // Defensive: el DTO ya valida, pero el engine es reutilizable y debe ser seguro.
        if (sucursales < 1) {
            throw new IllegalArgumentException("TierDeductionEngine: sucursales inválido (" + sucursales + "). Mínimo 1.");
        }
        if (profesionales < 1) {
            throw new IllegalArgumentException("TierDeductionEngine: profesionales inválido (" + profesionales + "). Mínimo 1.");
        }

        // Usar Math.max de salas por sucursal — el plan debe poder contener la sucursal
        // con más salas (E-10: asimetría salas [4,3] → maxSalas=4, no promedio 3.5).
        // Q-D5-1=A: forzar mínimo 1 sala (sala virtual = sala real para cómputo plan).
        int maxSalas = 1;
        if (salasPorSucursal != null && !salasPorSucursal.isEmpty()) {
            maxSalas = salasPorSucursal.stream()
                    .filter(s -> s != null && s >= 1)
                    .mapToInt(Integer::intValue)
                    .max()
                    .orElse(1); // fallback Q-D5-1=A si todos los valores son null/0
        }

        // E-16: planeaCrecer=true → incrementar profesionales en 1 para el cálculo.
        // Ejemplo: 3 profes + planeaCrecer → evalúa como 4 → empuja de ASISTENTE a SECRETARIA.
        int efectiveProfesionales = planeaCrecer ? profesionales + 1 : profesionales;

        // Enterprise check usa profesionales ORIGINAL (sin planeaCrecer) — el margen de
        // crecimiento no califica al negocio como Enterprise hoy.
        // Q-D5-5=A: > 30 profes OR > 5 sucursales → isEnterprise=true.
        boolean isEnterprise = sucursales > ENTERPRISE_MAX_BRANCHES
                || profesionales > ENTERPRISE_MAX_PROFESSIONALS;

        // Evaluar tiers de menor a mayor — el primero que contiene la capacidad es el elegido.
        for (SubscriptionPlan tierPlan : TIER_ORDER) {
            PlanCapacityLimits caps = PlanCapacityLimits.forPlan(tierPlan);

            // OFICINA tiene UNLIMITED en todos los campos → siempre encaja (fallback).
            boolean fitsBranches = sucursales <= caps.maxBranches();
            boolean fitsRooms    = maxSalas <= caps.maxRoomsPerBranch();
            boolean fitsProfes   = efectiveProfesionales <= caps.maxProfessionals();

            if (fitsBranches && fitsRooms && fitsProfes) {
                return new TierResult(tierPlan, isEnterprise);
            }
        }

        // Nunca debería llegar aquí (OFICINA siempre encaja).
        // Si llega, hay un bug en PlanCapacityLimits — OFICINA como fallback seguro.
        return new TierResult(SubscriptionPlan.OFICINA, isEnterprise);
    }

    /**
     * Convierte un String de plan (frontend) al enum SubscriptionPlan.
     * Defensivo: si el valor es inválido, retorna ESENCIAL (plan mínimo).
     *
     * @param planStr nombre del plan (ESENCIAL | ASISTENTE | SECRETARIA | OFICINA)
     * @return SubscriptionPlan correspondiente, o ESENCIAL si el valor es inválido
     */
    public SubscriptionPlan parsePlan(String planStr) {
        if (planStr == null || planStr.isBlank()) return SubscriptionPlan.ESENCIAL;
        try {
            return SubscriptionPlan.valueOf(planStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            // Anti-tampering: si el frontend manda un plan inválido, usamos ESENCIAL.
            // El servicio loggeará este caso como WARNING.
            return SubscriptionPlan.ESENCIAL;
        }
    }
}

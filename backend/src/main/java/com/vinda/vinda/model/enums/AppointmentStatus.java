package com.vinda.vinda.model.enums;

/**
 * Estados posibles de un turno.
 * 
 * FLUJO NORMAL:
 * AVAILABLE → PENDING → CONFIRMED → COMPLETED
 * 
 * FLUJO CON STRIKES (V1.0):
 * AVAILABLE → PENDING_APPROVAL (cliente tiene strikes) → CONFIRMED (owner aprueba) → COMPLETED
 * 
 * FLUJO DE EMERGENCIA (V1.1):
 * AVAILABLE → EMERGENCY_PENDING (reserva dentro del plazo mínimo) → CONFIRMED (owner aprueba) → COMPLETED
 * AVAILABLE → CONFIRMED directamente (si emergencyAutoApprove=true)
 * 
 * CANCELACIONES:
 * PENDING/CONFIRMED → CANCELLED (puede sumar strike si es fuera de política)
 * 
 * NO SHOW:
 * CONFIRMED → NO_SHOW (suma strike automáticamente)
 * 
 * @author VINDA Team
 * @since V1 (2024), V1.0 (2026-01-13) added PENDING_APPROVAL, V1.1 (2026-02) added EMERGENCY_PENDING
 */
public enum AppointmentStatus {
    /**
     * Turno disponible para reservar.
     * Sin cliente asignado (current_participants = 0).
     */
    AVAILABLE,
    
    /**
     * Pendiente de confirmación.
     * Cliente reservó, esperando confirmación del sistema o profesional.
     */
    PENDING,
    
    /**
     * Pendiente de aprobación manual por strikes (V1.0).
     * Cliente tiene strikes >= max_strikes de la política.
     * Owner/Supervisor debe aprobar o rechazar manualmente.
     */
    PENDING_APPROVAL,
    
    /**
     * Pendiente de aprobación del profesional (V1.0+).
     * Professional tiene allowsFullManagement=false.
     * El appointment se creó pero no está disponible hasta que el profesional apruebe.
     * Al aprobar, cambia a AVAILABLE.
     */
    PENDING_PROFESSIONAL_APPROVAL,

    /**
     * Pendiente de aprobación por ser turno de emergencia (V1.1).
     * La reserva se realizó dentro del plazo mínimo y la empresa tiene emergencyAutoApprove=false.
     * El owner/supervisor debe aprobar o rechazar manualmente.
     * El sobrecosto ya fue aplicado y queda registrado en emergencySurchargeApplied.
     */
    EMERGENCY_PENDING,
    
    /**
     * Confirmado.
     * Turno reservado y confirmado, listo para ser atendido.
     */
    CONFIRMED,
    
    /**
     * Cancelado.
     * Puede ser por cliente, profesional u owner.
     * cancelled_within_policy indica si suma strike.
     */
    CANCELLED,
    
    /**
     * Completado.
     * Turno atendido exitosamente.
     */
    COMPLETED,
    
    /**
     * Paciente no asistió (No Show).
     * Suma strike automáticamente.
     */
    NO_SHOW,

    /**
     * Pago restante (65%) vencido, en espera de decisión del owner (LF-2 2026-04-28).
     * ALERT_OWNER mode: el turno no se cancela automáticamente — el owner decide.
     * El owner puede cancelar manualmente o "perdonar" volviendo el estado a CONFIRMED.
     * Estado NON-FINAL: el turno puede seguir siendo atendido si el owner decide ignorar el vencimiento.
     */
    PAYMENT_OVERDUE_PENDING;

    /**
     * Verifica si el turno está en estado final (no se puede modificar).
     */
    public boolean isFinalState() {
        return this == CANCELLED || this == COMPLETED || this == NO_SHOW;
    }

    /**
     * Verifica si el turno está activo (reservado pero no finalizado).
     */
    public boolean isActive() {
        return this == PENDING || this == PENDING_APPROVAL || this == PENDING_PROFESSIONAL_APPROVAL
                || this == EMERGENCY_PENDING || this == CONFIRMED || this == PAYMENT_OVERDUE_PENDING;
    }
    
    /**
     * Verifica si el turno requiere aprobación manual (strikes o emergencia).
     */
    public boolean requiresApproval() {
        return this == PENDING_APPROVAL || this == PENDING_PROFESSIONAL_APPROVAL || this == EMERGENCY_PENDING;
    }
    
    /**
     * Verifica si el turno puede ser cancelado.
     */
    public boolean isCancellable() {
        // PAYMENT_OVERDUE_PENDING: owner can still cancel if they choose (LF-2)
        return this == PENDING || this == PENDING_APPROVAL || this == PENDING_PROFESSIONAL_APPROVAL
                || this == EMERGENCY_PENDING || this == CONFIRMED || this == PAYMENT_OVERDUE_PENDING;
    }
    
    /**
     * Verifica si el estado suma strike al llegar a él.
     */
    public boolean addsStrike() {
        return this == NO_SHOW; // NO_SHOW siempre suma strike
        // CANCELLED puede sumar strike dependiendo de cancelled_within_policy
    }
}


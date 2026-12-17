package com.vinda.vinda.model.dto.appointment;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.ManualPaymentMethod;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * DTO de respuesta de Appointment.
 * 
 * ACTUALIZADO (V1.0): Incluye service, capacity, clientes múltiples, strikes.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder(toBuilder = true)
public class AppointmentResponseDTO {
    private Long id;
    
    // Profesional (nullable)
    private Long professionalId;
    private String professionalName;
    
    // ✅ V19: Lista de profesionales asignados (para compatibilidad con frontend)
    // Aunque actualmente cada appointment tiene solo 1 profesional (ManyToOne),
    // el frontend espera una lista. Este campo facilita futura migración a múltiples profesionales.
    private java.util.List<String> assignedProfessionalNames;
    
    // Cliente (nullable si status=AVAILABLE)
    // V1.0: Puede ser múltiples clientes, este campo es para compatibilidad
    @Deprecated
    private Long clientId;  // Usar clientIds en V1.0
    @Deprecated
    private String clientName;  // Usar clientNames en V1.0
    
    // V1.0: Clientes múltiples
    private java.util.List<Long> clientIds;
    private java.util.List<String> clientNames;
    /** Emails de cada cliente — mismo índice que clientNames. */
    private java.util.List<String> clientEmails;
    
    // V1.0: Servicio
    private Long serviceId;
    private String serviceName;
    private Integer serviceDuration;  // minutos
    
    // V17: Servicio (reemplaza qualification)
    // serviceId y serviceName ya están definidos arriba
    
    // V1.0: Capacidad
    private Integer maxCapacity;
    private Integer currentParticipants;
    
    // ✅ FIX ERROR #18: Agregar availableSpaces calculado para turnos grupales
    // Esto evita que el frontend tenga que calcular maxCapacity - currentParticipants
    private Integer availableSpaces;
    
    // Tiempo (nuevos campos separados)
    private LocalDate date;
    private LocalTime startTime;
    private LocalTime endTime;
    
    // Timestamps (mantener para compatibilidad)
    private LocalDateTime startAt;
    private LocalDateTime endAt;
    
    // Estado y metadata
    private AppointmentStatus status;
    private AppointmentModality modality;

    /** N-42: URL for virtual sessions (Zoom, Meet, etc). Null for in-person appointments. */
    private String streamingUrl;
    private String cancellationReason;
    private LocalDateTime cancelledAt;
    private Boolean cancelledWithinPolicy;  // V1.0: si se canceló dentro del tiempo permitido
    private String notes;
    /** Refactor 2026-04-27 (Fase 7): UserRole → AppointmentActor (CLIENT/OWNER/PROFESSIONAL/SYSTEM). */
    private AppointmentActor createdByRole;
    
    // Batch (para turnos generados masivamente)
    private String batchId;
    private String batchName;
    
    // Contexto (empresa/sucursal/sala)
    private Long companyId;
    private String companyName;
    private Long branchId;
    private String branchName;
    private Long roomId;
    private String roomName;

    /**
     * IANA timezone of the branch where this appointment takes place
     * (e.g. "America/Argentina/Buenos_Aires"). Frontend uses this to render times in the
     * client's local timezone alongside the business hour (dual-display) when they differ.
     * NULL only for legacy data where branch.timezone was never populated — frontend then
     * falls back to America/Argentina/Buenos_Aires.
     * Required for V1.0 Laura: psicóloga argentina con pacientes USA/España.
     */
    private String branchTimezone;
    
    // Timestamps
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
    
    // ✅ V18: Turno huérfano (sin profesional pero con reservas)
    private Boolean needsReassignment;

    // ✅ Emergencia (V1.1)
    private Boolean isEmergency;
    private BigDecimal emergencySurchargeApplied;

    // ✅ Familiar (#8 Hijos/Familiares)
    /** ID del usuario que realizó la reserva (puede ser distinto del asistente). */
    private Long bookedByUserId;
    private String bookedByUserName;

    /** ID y nombre del familiar para quien se reservó el turno. NULL = turno propio. */
    private Long bookedForFamilyMemberId;
    private String bookedForFamilyMemberName;

    /** Plazo mínimo (horas) para cancelar sin penalización. Para aviso pre-cancelación en frontend (Fase 4A). */
    private Integer minHoursBeforeCancel;

    /** Cantidad de cambios/reagendamientos ya usados en este turno. */
    private Integer changesCount;
    /** Límite de cambios antes de bloqueo (política de la empresa). NULL = ilimitado. */
    private Integer maxChangesBeforeStrike;

    /** NO_SHOW: si la inasistencia fue justificada (sin strike). */
    private Boolean noShowJustified;
    /** NO_SHOW: nota explicativa del profesional/owner. */
    private String noShowNote;

    // POST-05: Walk-in (reserva presencial)
    private java.util.List<Long> walkInClientIds;
    private java.util.List<String> walkInClientNames;
    /** Por cada participante (mismo índice que clientNames), indica si es walk-in. */
    private java.util.List<Boolean> participantIsWalkIn;
    /** true si al menos un participante es walk-in (booking presencial). */
    private Boolean isWalkInBooking;

    // PAGO-01: Registro de pago manual (owner/profesional)
    private Boolean isPaid;
    private ManualPaymentMethod manualPaymentMethod;
    private BigDecimal paidAmount;
    private LocalDateTime paidAt;

    /**
     * Precio capturado al momento de la reserva (billing integrity).
     * Null en turnos legacy. Cuando no es null, es el precio que se debe cobrar
     * en MercadoPago, sin importar cambios posteriores al servicio.
     */
    private BigDecimal priceAtBooking;

    /**
     * Monto de la seña capturado al momento de la reserva (LF-1 2026-04-28).
     * Inmutable post-booking: no cambia si el owner modifica el % después.
     * Null si el servicio no requiere seña o es un turno legacy/AVAILABLE.
     * MercadoPago debe cobrar exactamente este monto como seña.
     */
    private BigDecimal depositAmountAtBooking;

    /** No null si el turno proviene de inscripción a clase fija. */
    private Long fixedClassEnrollmentId;

    /** No null si el turno consumió crédito de membresía. */
    private Long creditTransactionId;

    // Push Step 1: Confirmación de asistencia por parte del cliente
    /** true si el cliente confirmó que asistirá (vía push notification). */
    private Boolean clientAttendanceConfirmed;

    /** Timestamp en que el cliente confirmó asistencia. */
    private LocalDateTime clientAttendanceConfirmedAt;

    /**
     * Phone number of the primary client (from ClientProfile).
     * Null when unavailable. Used by owner/professional UI to generate WhatsApp reminder links.
     * Only populated for privileged viewers (OWNER, PROFESSIONAL) — never for CLIENT role.
     */
    private String clientPhone;

    // ==================== CONFIRMACIÓN MANUAL (V1.0 Laura — 2026-05-21) ====================

    /**
     * true si este turno está en modo confirmación manual (requiere llamado del coordinador).
     *
     * @JsonProperty OBLIGATORIO: Lombok @Builder.Default en boolean genera isManualPendingConfirm()
     * pero sin esta anotación Jackson serializa la clave como "manualPendingConfirm" en some JVM
     * configs y "isManualPendingConfirm" en otras. La anotación fuerza la clave en JSON. (R7 + Jackson/Lombok patrón ya ocurrió 3 veces en el repo)
     */
    @JsonProperty("manualPendingConfirm")
    private Boolean manualPendingConfirm;

    /**
     * Nombre del coordinador que contactará al cliente para confirmar.
     * Solo presente si la empresa tiene manualConfirmationRequired = true.
     * Ej: "Andy". Usado por el cliente para saber quién lo va a llamar.
     */
    private String coordinatorName;

    /**
     * WhatsApp del coordinador (E.164). Visible al CLIENT post-reserva con turno PENDING manual.
     * <p>
     * FIX-B (2026-05-22 Agent C — Sub-D BookingSuccessTentative decisión PO 2026-05-22):
     * Comment previo decía "NUNCA para CLIENT" — eso era el design original (R1 security note
     * Sub-A) pero fue invalidado por la decisión UX Sub-D: el cliente DEBE conocer el WhatsApp
     * del coordinador después de reservar un turno en flujo manual (Laura V1.0) porque es por
     * donde recibirá la confirmación de su sesión. Sin esto, el cliente queda en limbo sin saber
     * quién/cómo lo va a contactar.
     * <p>
     * Endpoints que SÍ exponen este campo:
     * - GET /api/appointments/{id} owner/professional internal (toDTO via AppointmentMapper)
     * - POST /api/public/booking confirmation response (mismo toDTO, cliente lo ve post-reserva)
     * <p>
     * Endpoints que NO exponen este campo:
     * - CompanyPublicDTO (lookup público del perfil empresa — antes de reservar no necesita verlo)
     * - ManualConfirmConfigResponse (owner-settings, owner edita su propio config, no se filtra acá)
     * <p>
     * Null cuando la empresa no tiene manualConfirmationRequired=true (negocios no-Laura).
     */
    private String coordinatorWhatsapp;

    /**
     * Mensaje post-reserva mostrado al cliente cuando queda en estado PENDING.
     * Ej: "Te contactaremos en las próximas 24hs para confirmar tu sesión."
     */
    private String postBookingMessage;

    // ---- Manual payment tracking (owner/coordinator registers deposit + remaining) ----
    // Prefix "manual" avoids collision with LF-2 MP fields (paidAmount, manualPaymentMethod).
    // D1: naming convention agreed in plan P_FLUJO_LAURA_2026-05-18.md §D1.

    /** Monto de seña manual recibida (en cash/transferencia/etc). Null hasta que se registre. */
    private BigDecimal manualDepositAmount;

    /** Timestamp en que se registró la seña manual. */
    private LocalDateTime manualDepositPaidAt;

    /** Monto restante manual recibido (saldo final). Null hasta que se registre. */
    private BigDecimal manualRemainingAmount;

    /** Timestamp en que se registró el pago del saldo final. */
    private LocalDateTime manualRemainingPaidAt;

    /** Método de pago usado para la seña (CASH/TRANSFER/etc). */
    private ManualPaymentMethod manualPaymentMethodDeposit;

    /** Método de pago usado para el saldo final. */
    private ManualPaymentMethod manualPaymentMethodRemaining;

    /**
     * URL click-to-WhatsApp pre-rellena para que el coordinador (Andy) contacte al cliente
     * directamente desde el panel de pending-manual (EJE E15 2026-05-22).
     *
     * Formato: "https://wa.me/{phoneDigits}?text={encodedMessage}"
     * El mensaje incluye nombre del cliente, empresa, fecha, hora, profesional y servicio.
     *
     * Solo para owner/supervisor — NUNCA exponer en API pública o al cliente.
     * Null si el cliente no tiene número de teléfono registrado o si el viewer es un cliente.
     */
    private String prefilledWhatsAppUrl;

    // Helper para compatibilidad
    @Deprecated
    public Long getPatientId() {
        return clientId;
    }

    @Deprecated
    public String getPatientName() {
        return clientName;
    }

    /**
     * FIX PENTEST-OFF-04 (Agent C2 2026-05-22): null-out de campos que NUNCA deben verse en una
     * respuesta destinada a un CLIENT. Llamar SIEMPRE antes de retornar el DTO desde un
     * ClientController. Defensa en profundidad: el mapper popula el campo unconditionally porque
     * no conoce el viewer; los CLIENT endpoints estaban exponiendo prefilledWhatsAppUrl al
     * cliente, una URL prefab "wa.me/<phone>?text=..." que codifica el teléfono del cliente.
     * Owner/supervisor endpoints NO llaman este método y siguen viendo el campo.
     *
     * Nota: coordinatorWhatsapp (texto del WA del coordinador VINDA) SÍ se mantiene populated
     * por decisión PO Sub-D (BookingSuccessTentative) — al cliente se le dice cómo contactarán
     * con él. prefilledWhatsAppUrl es el campo distinto que filtra el teléfono del cliente.
     *
     * @return this (fluent) para encadenar al final de ResponseEntity.ok(...)
     */
    public AppointmentResponseDTO stripPrivilegedFieldsForClient() {
        this.prefilledWhatsAppUrl = null;
        return this;
    }
}


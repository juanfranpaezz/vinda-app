package com.vinda.vinda.model.entity;

import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.model.enums.AppointmentActor;
import com.vinda.vinda.model.enums.AppointmentModality;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.ManualPaymentMethod;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.model.enums.PaymentMethod;
import com.vinda.vinda.model.enums.PaymentProvider;
import jakarta.persistence.*;
import java.math.BigDecimal;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.SQLRestriction;
import org.hibernate.annotations.UpdateTimestamp;

import com.vinda.vinda.utils.TimezoneUtils;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

/**
 * Turno - Arquitectura V3 (V1.0)
 * 
 * Representa TANTO turnos disponibles (status=AVAILABLE) como reservados.
 * 
 * CAMBIOS ARQUITECTÓNICOS (V14 - Refactor 2026-01-14):
 * - ELIMINADO deleted_at + @SQLDelete → reemplazado por isActive boolean
 * - DEPRECADO client_id FK → usar SOLO AppointmentClient (M:N)
 * - Soft delete ahora via isActive=false (consistente con resto del sistema)
 * 
 * CAMBIOS ARQUITECTÓNICOS (V13 - V1.0):
 * - Agregado service_id FK → servicios con duraciones distintas
 * - Agregado max_capacity + current_participants → turnos grupales
 * - Agregado cancelled_at + cancelled_within_policy → auditoría de strikes
 * - client_id DEPRECATED → usar AppointmentClient (M:N) para capacidad múltiple
 * - client_name mantiene compatibilidad para turnos individuales
 * 
 * CAMBIOS ANTERIORES (V12):
 * - Eliminada tabla AppointmentParticipant (redundante)
 * - Campos client_id y client_name directos (no M:N)
 * - Separación date + time para queries optimizadas
 * - Denormalización estratégica (client_name) para performance
 * 
 * CASOS DE USO V1.0:
 * 1. Turno DISPONIBLE: professional_id + service_id + date + time, current_participants=0, status=AVAILABLE
 * 2. Turno INDIVIDUAL: professional_id + service_id + 1 cliente en appointment_clients, max_capacity=1
 * 3. Turno GRUPAL: professional_id + service_id + N clientes en appointment_clients, max_capacity=15
 * 
 * Aplica Single Responsibility Principle - solo representa el turno.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0 Redesign)
 * @since 2026-01-14 (V14 Refactor - isActive)
 */
@Entity
@Table(name = "appointments", indexes = {
    @Index(name = "idx_appointment_company", columnList = "company_id"),
    @Index(name = "idx_appointment_branch", columnList = "branch_id"),
    @Index(name = "idx_appointment_status", columnList = "status"),
    @Index(name = "idx_appointment_company_date", columnList = "company_id,date"),
    @Index(name = "idx_appointment_batch", columnList = "batch_id"),
    // Nuevos índices optimizados
    @Index(name = "idx_appointment_prof_date", columnList = "professional_id,date"),
    @Index(name = "idx_appointment_client_date", columnList = "client_id,date"),
    @Index(name = "idx_appointment_date_status", columnList = "date,status"),
    @Index(name = "idx_appointment_room_date_status", columnList = "room_id,date,status"),
    @Index(name = "idx_appointment_prof_date_status", columnList = "professional_id,date,status"),
    // V1.0: Índices para service_id y capacidad
    @Index(name = "idx_appointment_service", columnList = "service_id"),
    @Index(name = "idx_appointment_capacity", columnList = "max_capacity,current_participants"),
    // Emergencia
    @Index(name = "idx_appointment_emergency", columnList = "is_emergency,status"),
    // PP-T1 2026-05-06: índice para lookup webhook PayPal → appointment (reconciliación asíncrona).
    // Cada webhook PAYMENT.CAPTURE.COMPLETED hace lookup por paypalOrderId — sin índice = full-table scan.
    @Index(name = "idx_appointment_paypal_order", columnList = "paypal_order_id"),
    // V1.0 Laura: PendingManualExpiryScheduler y panel Andy necesitan query directa sin join a Company.
    // Compound con status + created_at para optimizar la query del scheduler.
    @Index(name = "idx_appointment_manual_pending", columnList = "is_manual_pending,status,created_at"),
})
@Filter(name = "tenantFilter", condition = "company_id = :companyId")
@SQLRestriction("is_active = true")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"company", "branch", "room", "professional", "client", "service", "batch", "bookedByUser", "bookedForFamilyMember", "appointmentClients", "recurringBooking"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Appointment {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Campo de versión para optimistic locking.
     * Actúa como safety net secundario al pessimistic lock en joinAppointment.
     * Previene actualizaciones silenciosas sobre datos leídos con otro snapshot.
     */
    @Version
    @Column(name = "version", nullable = false)
    @Builder.Default
    private Long version = 0L;

    /**
     * Empresa a la que pertenece el turno (nullable).
     * Si es null, es turno de profesional independiente.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "company_id")
    private Company company;

    /**
     * Sucursal específica (nullable).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    /**
     * Salón específico (nullable).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "room_id")
    private Room room;

    /**
     * Profesional asignado al turno (NULLABLE desde V18).
     * 
     * ✅ V18: Cambiado de nullable=false a nullable=true para soportar turnos huérfanos.
     * Un turno puede perder su profesional si se remueve el servicio del profesional.
     * En ese caso, el turno queda con reservas pero sin profesional hasta reasignación.
     * 
     * NULL indica que el turno necesita reasignación manual.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "professional_id", nullable = true)
    private ProfessionalProfile professional;

    /**
     * Cliente asignado al turno (NULLABLE).
     * 
     * ⚠️ DEPRECATED en V1.0: Este campo se mantiene temporalmente para retrocompatibilidad.
     * Para turnos con capacidad múltiple, usar AppointmentClient (tabla appointment_clients).
     * 
     * Será eliminado en V14 después de migrar todos los datos.
     * 
     * NULL cuando status=AVAILABLE (turno disponible).
     * NOT NULL cuando status=CONFIRMED/PENDING/etc (turno reservado con 1 cliente).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id")
    @Deprecated(since = "V1.0", forRemoval = true)
    private ClientProfile client;

    /**
     * Nombre del cliente (denormalizado para performance).
     * Evita JOIN con client_profiles + user_accounts en listados.
     * Se actualiza automáticamente al asignar cliente.
     * 
     * Mantiene compatibilidad para turnos individuales incluso después de eliminar client_id.
     */
    @Column(name = "client_name")
    private String clientName;

    /**
     * Clientes participantes del turno (M:N via appointment_clients).
     * Cascade ALL + orphanRemoval: al eliminar un appointment, se eliminan sus registros en appointment_clients.
     */
    @OneToMany(mappedBy = "appointment", cascade = CascadeType.ALL, orphanRemoval = true)
    @Builder.Default
    private java.util.List<AppointmentClient> appointmentClients = new java.util.ArrayList<>();

    /**
     * Servicio asociado al turno (V1.0).
     * Define duración, descanso, capacidad y precio.
     * 
     * Nullable para retrocompatibilidad (turnos creados antes de V1.0).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "service_id")
    private Service service;


    /**
     * Capacidad máxima del turno (V1.0).
     * 1 = turno individual
     * >1 = turno grupal
     * 
     * Default: 1 (individual)
     */
    @Column(name = "max_capacity", nullable = false)
    @Builder.Default
    private Integer maxCapacity = 1;

    /**
     * Cantidad actual de participantes (V1.0).
     * Actualizado automáticamente por trigger al insertar/eliminar en appointment_clients.
     * 
     * Restricción: current_participants <= max_capacity (constraint en BD)
     */
    @Column(name = "current_participants", nullable = false)
    @Builder.Default
    private Integer currentParticipants = 0;

    /**
     * Timestamp de cancelación del turno (V1.0).
     * NULL si no fue cancelado.
     * Usado para auditoría de strikes.
     */
    @Column(name = "cancelled_at")
    private LocalDateTime cancelledAt;

    /**
     * Indica si la cancelación fue dentro del tiempo permitido (V1.0).
     * TRUE = canceló con suficiente anticipación (no suma strike)
     * FALSE = canceló tarde (suma strike)
     * NULL = no cancelado o no aplica
     * 
     * Se calcula comparando cancelled_at vs start_at con min_hours_before_cancel de la política.
     */
    @Column(name = "cancelled_within_policy")
    private Boolean cancelledWithinPolicy;

    /**
     * Fecha del turno (separada para queries optimizadas).
     * Permite índices eficientes y queries por día sin usar DATE(timestamp).
     */
    @Column(nullable = false, name = "date")
    private LocalDate date;

    /**
     * Hora de inicio.
     */
    @Column(nullable = false, name = "start_time")
    private LocalTime startTime;

    /**
     * Hora de fin.
     */
    @Column(nullable = false, name = "end_time")
    private LocalTime endTime;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private AppointmentStatus status = AppointmentStatus.AVAILABLE;

    /**
     * Razón de cancelación del turno.
     * Optimizado: VARCHAR(500) - típicamente son mensajes cortos.
     * OPTIMIZACIÓN NIVEL 1: Cambiado de TEXT a VARCHAR(500)
     */
    @Column(name = "cancellation_reason", length = 500)
    private String cancellationReason;

    /**
     * Refactor 2026-04-27 (Fase 7): migrado de UserRole a AppointmentActor.
     * UserRole.CLIENT/ADMINISTRATOR ya no existen — AppointmentActor preserva la
     * semántica "quién ejecutó la acción" (CLIENT/OWNER/PROFESSIONAL/SYSTEM)
     * desacoplada del modelo de roles intra-empresa.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "created_by_role")
    private AppointmentActor createdByRole;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    @Builder.Default
    private AppointmentModality modality = AppointmentModality.IN_PERSON;

    /**
     * N-42: URL de sesión virtual (Zoom, Google Meet, etc.).
     * Nullable — only set for VIRTUAL modality appointments.
     * Shown as "Join virtual session" link/button in frontend and mobile.
     */
    @Column(name = "streaming_url", length = 500)
    private String streamingUrl;

    /**
     * Notas del turno (observaciones, motivo de consulta, etc).
     * MANTENER TEXT: Este campo puede contener notas extensas.
     */
    @Column(columnDefinition = "TEXT")
    private String notes;

    /**
     * Lote de creación masiva (NIVEL 2: Normalizado).
     * 
     * Antes: batch_id (String) + batch_name (String repetido N veces)
     * Ahora: Relación ManyToOne a Batch (normalización 3FN)
     * 
     * Beneficio: batch_name no se repite, metadata centralizada.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "batch_id")
    private Batch batch;

    /**
     * Indica si el turno está activo (soft delete).
     * FALSE = eliminado lógicamente.
     * 
     * V14 Refactor: Reemplaza deleted_at para consistencia con resto del sistema.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;
    
    // ==================== CAMPOS DE EMERGENCIA ====================

    /**
     * Indica si este turno fue reservado como "emergencia"
     * (dentro del plazo mínimo de cancelación de la empresa).
     */
    @Column(name = "is_emergency", nullable = false)
    @Builder.Default
    private Boolean isEmergency = false;

    /**
     * Sobrecosto aplicado en el momento de la reserva de emergencia.
     * NULL si no es emergencia o si el sobrecosto configurado es 0.
     */
    @Column(name = "emergency_surcharge_applied", precision = 10, scale = 2)
    private BigDecimal emergencySurchargeApplied;

    /**
     * Contador de veces que este turno fue reagendado por el cliente (#21).
     * Se incrementa cada vez que el cliente cambia fecha/hora del turno.
     * Se compara contra StrikePolicy.maxChangesBeforeStrike para aplicar penalización.
     * Default: 0 (nunca modificado).
     */
    @Column(name = "changes_count", nullable = false)
    @Builder.Default
    private Integer changesCount = 0;

    /**
     * ✅ V18: Indica si el turno necesita reasignación de profesional.
     * TRUE = El turno tiene reservas pero perdió su profesional (huérfano).
     * FALSE/NULL = Turno normal.
     * 
     * Se marca cuando se remueve un servicio de un profesional y el turno tiene reservas.
     * El owner debe reasignar manualmente el turno a otro profesional capacitado.
     */
    @Column(name = "needs_reassignment", nullable = false)
    @Builder.Default
    private Boolean needsReassignment = false;

    // ==================== CAMPOS DE NO_SHOW (#27) ====================

    /**
     * Si el no-show fue justificado (emergencia, etc.) → no suma strike.
     * NULL = no aplicable (turno no es NO_SHOW).
     */
    @Column(name = "no_show_justified")
    private Boolean noShowJustified;

    /**
     * Nota del profesional/owner al marcar no-show.
     */
    @Column(name = "no_show_note", length = 500)
    private String noShowNote;

    // ==================== CAMPOS DE MEMBRESÍA / CLASE FIJA ====================

    /**
     * Método de pago usado para esta reserva.
     * NULL = turno legacy o AVAILABLE (sin reserva aún).
     * STANDARD = pago normal por sesión.
     * CREDIT = pagado con créditos de membresía.
     * FIXED_CLASS_MONTHLY = reservado como parte de inscripción a clase fija.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "payment_method", length = 25)
    private PaymentMethod paymentMethod;

    /**
     * ID de la transacción de créditos asociada (para rastrear devoluciones).
     * NULL si no fue pagado con créditos.
     */
    @Column(name = "credit_transaction_id")
    private Long creditTransactionId;

    /**
     * ID de la inscripción a clase fija que generó esta reserva.
     * NULL si no es parte de una clase fija.
     */
    @Column(name = "fixed_class_enrollment_id")
    private Long fixedClassEnrollmentId;

    /**
     * Serie de turnos 1:1 recurrente a la que pertenece este appointment (V1.0 — GAP #9).
     * NULL = appointment individual (no parte de serie).
     * NOT NULL = appointment generado por {@link RecurringBooking}.
     *
     * <p>Cancelar este appointment NO cancela la serie completa — el cliente puede saltarse
     * una semana sin perder el resto. Cancelar la serie sí marca CANCELLED todos los futuros.</p>
     *
     * <p>Cascade NONE: los appointments mantienen su historial aunque la serie se cancele
     * lógicamente (audit trail).</p>
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "recurring_booking_id")
    private RecurringBooking recurringBooking;

    // ==================== REGISTRO DE PAGO MANUAL (PAGO-01) ====================

    /**
     * Si el turno fue marcado como pagado por el owner/profesional.
     */
    @Column(name = "is_paid")
    private Boolean isPaid;

    /**
     * Método de pago registrado (efectivo, tarjeta, transferencia, etc.).
     * Requerido cuando isPaid = true.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "manual_payment_method", length = 25)
    private ManualPaymentMethod manualPaymentMethod;

    /**
     * Monto registrado (opcional). Útil cuando difiere del precio del servicio.
     */
    @Column(name = "paid_amount", precision = 12, scale = 2)
    private BigDecimal paidAmount;

    /**
     * Fecha/hora en que se registró el pago.
     */
    @Column(name = "paid_at")
    private LocalDateTime paidAt;

    // ==================== CAMPOS DE FAMILIAR (#8 Hijos/Familiares) ====================

    /**
     * Usuario que realizó la reserva.
     * Puede ser distinto del asistente cuando se reserva para un familiar.
     * NULL = reserva normal (el propio cliente reservó para sí mismo).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booked_by_user_id")
    private UserAccount bookedByUser;

    /**
     * Familiar para quien se reservó el turno.
     * NULL = el turno es para el propio cliente (client_profile_id).
     * NOT NULL = el turno es para este familiar (bookedByUser hizo la reserva).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "booked_for_family_member_id")
    private FamilyMember bookedForFamilyMember;

    /**
     * Clave de unicidad para slots activos. Previene race conditions en generación
     * y creación concurrente de appointments duplicados (mismo room+prof+date+time).
     *
     * NULL cuando el status es final (CANCELLED, COMPLETED, NO_SHOW) → MySQL permite
     * múltiples NULLs en UNIQUE, así un slot cancelado/completado no bloquea la
     * creación de uno nuevo.
     *
     * Formato: "R{roomId}_P{profId}_{date}_{startTime}" — computado en @PrePersist/@PreUpdate.
     */
    @Column(name = "active_slot_key", length = 80, unique = true)
    private String activeSlotKey;

    // ==================== PAGO ONLINE (MercadoPago Checkout Pro) ====================

    /**
     * Provider del pago online (null si no aplica o pago en efectivo).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "online_payment_provider", length = 20)
    private PaymentProvider onlinePaymentProvider;

    /**
     * Estado del pago online.
     * NULL = sin pago online (pago en local o membresía).
     * PENDING = preferencia creada, cliente no pagó aún.
     * APPROVED = webhook confirmó el pago.
     * EXPIRED = cliente no pagó en 30 min (D7).
     * REFUNDED = reembolsado.
     * REJECTED = rechazado por la pasarela.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "online_payment_status", length = 20)
    private OnlinePaymentStatus onlinePaymentStatus;

    /**
     * ID de la preferencia en MercadoPago (preference_id).
     * Generado al crear el Checkout Pro; usado para correlacionar webhooks.
     */
    @Column(name = "mp_preference_id", length = 100)
    private String mpPreferenceId;

    /**
     * ID del pago en MercadoPago (payment_id).
     * Llegado desde el webhook cuando el pago se aprueba.
     * Útil para auditoría y gestión de reembolsos.
     */
    @Column(name = "mp_payment_id", length = 100)
    private String mpPaymentId;

    /**
     * Monto cobrado como seña online (puede ser la seña o el precio completo, según D4).
     * NULL si no hubo pago online.
     */
    @Column(name = "online_payment_amount", precision = 12, scale = 2)
    private java.math.BigDecimal onlinePaymentAmount;

    /**
     * Timestamp en que se aprobó el pago online (webhook received).
     */
    @Column(name = "online_payment_approved_at")
    private LocalDateTime onlinePaymentApprovedAt;

    /**
     * Precio del servicio al momento de la reserva (billing integrity).
     *
     * Se captura al hacer join/booking para garantizar que MercadoPago
     * cobre exactamente lo que el cliente vio, incluso si el owner cambia
     * el precio del servicio después de la reserva.
     *
     * NULL en turnos legacy (creados antes de este campo). En ese caso,
     * la lógica de pago usa service.getPrice() como fallback.
     *
     * No se actualiza en reschedule — el precio pactado en la reserva
     * original se mantiene sin importar cambios posteriores al servicio.
     */
    @Column(name = "price_at_booking", precision = 10, scale = 2)
    private BigDecimal priceAtBooking;

    /**
     * Monto de la seña calculado al momento de la reserva (LF-1 2026-04-28).
     *
     * Snapshot inmutable capturado al crear la reserva (booking time). Evita race condition
     * "el owner cambió el porcentaje mid-flow": MercadoPago cobra exactamente este monto,
     * no recalcula de (price * depositPercent) al momento del pago.
     *
     * Fórmula al reservar:
     *   - Si depositMode=PERCENT: depositAmountAtBooking = priceAtBooking * depositPercent / 100 (HALF_UP)
     *   - Si depositMode=FIXED:   depositAmountAtBooking = service.depositAmount
     *   - Si !depositRequired:    depositAmountAtBooking = null
     *
     * NULL en turnos legacy, AVAILABLE o sin seña configurada.
     * BigDecimal mandatory (no double) — es valor monetario que va a MercadoPago.
     */
    @Column(name = "deposit_amount_at_booking", precision = 12, scale = 2)
    private BigDecimal depositAmountAtBooking;
    // ==================== SALDO RESTANTE (LF-2 2026-04-28) ====================
    // Campos para el cobro del saldo restante (monto que queda despues de la sena inicial).
    // remainingAmount = priceAtBooking - depositAmountAtBooking (ambos snapshots, no service.price).

    @Column(name = "remaining_amount", precision = 12, scale = 2)
    private BigDecimal remainingAmount;

    @Enumerated(EnumType.STRING)
    @Column(name = "remaining_payment_status", length = 20)
    private OnlinePaymentStatus remainingPaymentStatus;

    @Column(name = "remaining_mp_preference_id", length = 100)
    private String remainingMpPreferenceId;

    @Column(name = "remaining_mp_payment_id", length = 100)
    private String remainingMpPaymentId;

    // Deadline para que el cliente pague el saldo restante (= startAt - preChargeHoursBeforeAppointment).
    @Column(name = "remaining_payment_deadline")
    private java.time.LocalDateTime remainingPaymentDeadline;

    // Timestamp cuando el pago del saldo restante fue confirmado por MP webhook.
    @Column(name = "remaining_payment_approved_at")
    private java.time.LocalDateTime remainingPaymentApprovedAt;

    // ==================== PAGO PAYPAL (PP-T1 2026-05-06) ====================
    // Pass-through Modelo 1: VINDA registra referencias PayPal para reconciliación con webhooks.
    // Campos paralelos a mp_preference_id / mp_payment_id — NO se reusa la misma columna porque
    // PayPal y MP pueden coexistir en el mismo turno (ej: empresa activa ambos gateways).
    // La plata va DIRECTA del cliente a la cuenta PayPal Business del pyme. VINDA no custodia nada.

    /**
     * PayPal order ID del checkout — devuelto por POST /v2/checkout/orders.
     * Se guarda al crear la orden desde el frontend (antes de que el cliente apruebe el pago).
     * Usado para correlacionar el webhook PAYMENT.CAPTURE.COMPLETED con este turno.
     *
     * INDEXED (idx_appointment_paypal_order): cada webhook hace lookup por este campo —
     * performance crítica en reconciliación asíncrona. Sin índice = full-table scan en prod.
     *
     * NULL = turno sin flujo PayPal (pago MP, efectivo, o aún no iniciado).
     */
    @Column(name = "paypal_order_id", length = 100)
    private String paypalOrderId;

    /**
     * PayPal capture ID — devuelto por POST /v2/checkout/orders/{id}/capture.
     * Identifica el cobro efectivo (a diferencia del order ID que es pre-cobro).
     * Usado como idempotency key: si llega webhook con mismo txn_id que este campo → no-op.
     * NULL hasta que el capture se complete.
     */
    @Column(name = "paypal_capture_id", length = 100)
    private String paypalCaptureId;

    /**
     * Email del pagador (payer email obfuscated para audit trail).
     * Llegado desde el webhook PAYMENT.CAPTURE.COMPLETED → payer.email_address.
     * Máximo 254 chars (RFC 5321 email limit).
     * No se muestra al pyme completo por privacidad; solo en audit log interno.
     * NULL hasta que el pago complete.
     */
    @Column(name = "paypal_payer_email", length = 254)
    private String paypalPayerEmail;

    /**
     * Estado del pago PayPal — reutiliza OnlinePaymentStatus (mismos estados que MP).
     * Mapping PayPal → VINDA:
     *   CREATED/SAVED/APPROVED (pre-capture) → PENDING
     *   COMPLETED (post-capture webhook) → APPROVED
     *   VOIDED/EXPIRED → EXPIRED
     *   DECLINED → REJECTED
     *   Refund event (PAYMENT.CAPTURE.REFUNDED) → REFUNDED
     *   Dispute abierta → IN_MEDIATION
     *   Chargeback → CHARGED_BACK
     *
     * NULL = turno sin flujo PayPal activo (NOT_APPLICABLE conceptual — usamos null por YAGNI).
     * Independiente de onlinePaymentStatus (que corresponde a MercadoPago).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "paypal_payment_status", length = 20)
    private OnlinePaymentStatus paypalPaymentStatus;

    /**
     * ID del {@link ProfessionalProfile} cuya cuenta PayPal recibió el split del saldo restante
     * (LF-7 2026-05-16, Q3=B). NULL en los casos en que el cobro fue al owner: seña, split
     * apagado, profesional==owner (Q2=A bypass), profesional sin credenciales válidas.
     *
     * <p>Sirve para auditoría + futuro dashboard "Mis cobros" del profesional (Q4=A, separado).
     * NO es FK estricta (sin {@code @ManyToOne}) para evitar bloquear borrados de profesionales
     * históricos — la auditoría se hace por ID directo. Esto es consistente con el patrón usado
     * en otros campos de payout histórico del repo (paypalCaptureId, mpPaymentId).
     *
     * <p>NULL = cobro fue al owner (default Camino A). Long = cobro fue al profesional con ese ID.
     */
    @Column(name = "paypal_payout_professional_id")
    private Long paypalPayoutProfessionalId;

    // ==================== PAGO MANUAL LAURA (V1.0 2026-05-21) ====================
    // Tracking de seña y saldo cobrados FUERA de VINDA por la coordinadora (Andy).
    // Prefijo manual_ obligatorio para distinguir de campos LF-2 MP:
    //   deposit_amount_at_booking (inmutable snapshot LF-1) y remaining_amount (saldo MP LF-2).
    // (D1 orchestrator 2026-05-21 — colisión evitada con prefijo manual_)

    /**
     * Flag: true cuando este turno fue creado en el flujo manual confirm de Laura.
     * Permite query directa sin JOIN a Company (D2 orchestrator 2026-05-21).
     * Distingue PENDING-manual de PENDING-por-strikes (ambos usan status=PENDING).
     * Default false — todos los turnos existentes no son PENDING manual.
     *
     * Nombre Java: manualPendingConfirm (no isManualPending) — evita getter isIsManualPending de Lombok (R7).
     * Columna DB: is_manual_pending (convención boolean de MySQL).
     */
    @Column(name = "is_manual_pending", nullable = false)
    @Builder.Default
    private boolean manualPendingConfirm = false;

    /**
     * Monto de seña cobrado fuera de VINDA y registrado por Andy.
     * Null hasta que Andy lo registre manualmente.
     * Distinto de depositAmountAtBooking (snapshot LF-1 inmutable para MP).
     */
    @Column(name = "manual_deposit_amount", precision = 12, scale = 2)
    private BigDecimal manualDepositAmount;

    /**
     * Cuándo Andy registró la seña en VINDA (timestam de registro, no de pago real).
     */
    @Column(name = "manual_deposit_paid_at")
    private LocalDateTime manualDepositPaidAt;

    /**
     * Saldo restante cobrado fuera de VINDA y registrado por Andy.
     * Null hasta que Andy lo registre. Distinto de remainingAmount (saldo MP LF-2).
     */
    @Column(name = "manual_remaining_amount", precision = 12, scale = 2)
    private BigDecimal manualRemainingAmount;

    /**
     * FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): timestamp del momento en que Andy clickeó
     * "Confirmar reserva" en el flujo manual confirm (PENDING+manualPendingConfirm → CONFIRMED).
     * Sirve para implementar undo dentro de una ventana corta (5min): si Andy se equivoca,
     * puede revertir el turno a PENDING+manualPendingConfirm=true mientras manualConfirmedAt
     * esté dentro de la ventana. Pasada la ventana, el undo se rechaza con IllegalStateException.
     *
     * Default null para turnos legacy / confirmados por flujos no-manuales (auto-confirm, etc.).
     * Hibernate ddl-auto agrega la columna `manual_confirmed_at` en el próximo boot.
     */
    @Column(name = "manual_confirmed_at")
    private LocalDateTime manualConfirmedAt;

    /**
     * Cuándo Andy registró el saldo en VINDA.
     */
    @Column(name = "manual_remaining_paid_at")
    private LocalDateTime manualRemainingPaidAt;

    /**
     * Método de pago para la seña manual (CASH/TRANSFER/MERCADO_PAGO/PAYPAL/OTHER).
     * Reutiliza ManualPaymentMethod (ahora con PAYPAL agregado para Laura internacional).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "manual_payment_method_deposit", length = 30)
    private ManualPaymentMethod manualPaymentMethodDeposit;

    /**
     * Método de pago para el saldo manual.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "manual_payment_method_remaining", length = 30)
    private ManualPaymentMethod manualPaymentMethodRemaining;

    // ==================== CONFIRMACIÓN DE ASISTENCIA (Push Step 1) ====================

    /**
     * El cliente confirmó que asistirá al turno (vía push notification).
     * NULL = no confirmó / no aplica.
     * TRUE = confirmó que asistirá (tap en botón "Confirmar asistencia" de la push).
     *
     * Solo informativo para el profesional/owner — no cambia el status del turno.
     * Diferente de "mark-attended" (que el profesional marca DESPUÉS del turno).
     */
    @Column(name = "client_attendance_confirmed")
    private Boolean clientAttendanceConfirmed;

    /**
     * Timestamp en que el cliente confirmó asistencia.
     * NULL si no confirmó.
     */
    @Column(name = "client_attendance_confirmed_at")
    private LocalDateTime clientAttendanceConfirmedAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Validación: endTime debe ser mayor que startTime
     */
    @PrePersist
    @PreUpdate
    private void validateAndComputeSlotKey() {
        if (endTime != null && startTime != null && !endTime.isAfter(startTime)) {
            throw new InvalidEntityException(
                "Appointment", "endTime must be greater than startTime"
            );
        }
        
        if (client != null && clientName == null) {
            clientName = client.getFullName();
        }

        computeActiveSlotKey();
    }

    private void computeActiveSlotKey() {
        if (status != null && status.isFinalState()) {
            this.activeSlotKey = null;
            return;
        }
        Long roomId = (room != null) ? room.getId() : null;
        Long profId = (professional != null) ? professional.getId() : null;
        if (roomId == null && profId == null) {
            this.activeSlotKey = null;
            return;
        }
        this.activeSlotKey = "R" + (roomId != null ? roomId : 0)
                + "_P" + (profId != null ? profId : 0)
                + "_" + date
                + "_" + startTime;
    }
    
    /**
     * Helper: Construye LocalDateTime de inicio
     */
    public LocalDateTime getStartAt() {
        return date != null && startTime != null ? LocalDateTime.of(date, startTime) : null;
    }
    
    /**
     * Helper: Construye LocalDateTime de fin
     */
    public LocalDateTime getEndAt() {
        return date != null && endTime != null ? LocalDateTime.of(date, endTime) : null;
    }
    
    /**
     * Helper: Verifica si el turno está disponible (sin cliente asignado).
     * 
     * ✅ FIX BUG CAPACIDAD: Un turno está disponible si tiene capacidad < máxima,
     * independientemente del status (puede ser AVAILABLE o CONFIRMED con espacio).
     */
    public boolean isAvailable() {
        // ✅ ERROR #1 CORREGIDO: Verificar hasAvailableCapacity() en lugar de currentParticipants == 0
        return (status == AppointmentStatus.AVAILABLE || 
                (status == AppointmentStatus.CONFIRMED && hasAvailableCapacity()));
    }
    
    /**
     * Helper: Verifica si el turno está reservado (tiene cliente).
     * 
     * V1.0: Considera currentParticipants > 0.
     */
    public boolean isBooked() {
        return currentParticipants != null && currentParticipants > 0;
    }
    
    // ===== V1.0: MÉTODOS PARA CAPACIDAD MÚLTIPLE =====
    
    /**
     * Verifica si el turno tiene capacidad disponible.
     * 
     * @return TRUE si hay espacio para más participantes
     */
    public boolean hasAvailableCapacity() {
        if (maxCapacity == null || currentParticipants == null) {
            return false;
        }
        return currentParticipants < maxCapacity;
    }
    
    /**
     * Verifica si el turno está lleno (capacidad máxima alcanzada).
     * 
     * @return TRUE si no hay espacio para más participantes
     */
    public boolean isFull() {
        if (maxCapacity == null || currentParticipants == null) {
            return false;
        }
        return currentParticipants >= maxCapacity;
    }
    
    /**
     * Obtiene la cantidad de espacios disponibles.
     * 
     * @return Número de espacios libres
     */
    public int getAvailableSpaces() {
        if (maxCapacity == null || currentParticipants == null) {
            return 0;
        }
        int spaces = maxCapacity - currentParticipants;
        return Math.max(0, spaces);
    }
    
    /**
     * Verifica si el turno es individual (capacidad 1).
     */
    public boolean isIndividual() {
        return maxCapacity != null && maxCapacity == 1;
    }
    
    /**
     * Verifica si el turno es grupal (capacidad > 1).
     */
    public boolean isGroup() {
        return maxCapacity != null && maxCapacity > 1;
    }
    
    /**
     * Obtiene la duración del turno en minutos desde el servicio.
     * Si no hay servicio, calcula desde start_time y end_time.
     * 
     * @return Duración en minutos
     */
    public int getDurationMinutes() {
        if (service != null && service.getDurationMinutes() != null) {
            return service.getDurationMinutes();
        }
        
        if (startTime != null && endTime != null) {
            return (int) java.time.Duration.between(startTime, endTime).toMinutes();
        }
        
        return 0;
    }
    
    /**
     * Marca el turno como cancelado con auditoría de política.
     * 
     * @param reason Razón de la cancelación
     * @param withinPolicy TRUE si canceló dentro del tiempo permitido
     */
    public void cancel(String reason, boolean withinPolicy) {
        this.status = AppointmentStatus.CANCELLED;
        this.cancellationReason = reason;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.cancelledAt = TimezoneUtils.nowDateTimeFallback();
        this.cancelledWithinPolicy = withinPolicy;
    }
    
    /**
     * Verifica si la cancelación fue fuera de política (suma strike).
     * 
     * @return TRUE si debe sumar strike
     */
    public boolean shouldAddStrike() {
        return status == AppointmentStatus.CANCELLED && 
               cancelledWithinPolicy != null && 
               !cancelledWithinPolicy;
    }
    
    /**
     * ✅ V18: Verifica si el turno es huérfano (tiene reservas pero sin profesional).
     * 
     * @return TRUE si necesita reasignación de profesional
     */
    public boolean isOrphaned() {
        return needsReassignment != null && needsReassignment && 
               professional == null && 
               isBooked();
    }
    
    /**
     * ✅ V18: Marca el turno como huérfano (necesita reasignación).
     * Desasigna el profesional pero mantiene las reservas.
     */
    public void markAsOrphaned() {
        this.professional = null;
        this.needsReassignment = true;
    }
    
    /**
     * ✅ V18: Reasigna un profesional a un turno huérfano.
     * 
     * @param newProfessional El nuevo profesional
     */
    public void reassignProfessional(ProfessionalProfile newProfessional) {
        if (newProfessional == null) {
            throw new IllegalArgumentException("Professional cannot be null");
        }
        this.professional = newProfessional;
        this.needsReassignment = false;
    }

    /**
     * Verifica si todos los elementos relacionados del turno están activos.
     * Útil para detectar turnos que quedaron en estado inconsistente por
     * desactivación de servicio, profesional o sucursal.
     * (GRASP: Tell Don't Ask — el servicio pregunta al turno, no a sus partes)
     *
     * @return FALSE si alguno de los elementos asociados está desactivado
     */
    public boolean isFullyActive() {
        if (service != null && !Boolean.TRUE.equals(service.getIsActive())) return false;
        if (professional != null
            && professional.getUserAccount() != null
            && !Boolean.TRUE.equals(professional.getUserAccount().getIsActive())) return false;
        if (room != null
            && room.getBranch() != null
            && !Boolean.TRUE.equals(room.getBranch().getIsActive())) return false;
        return true;
    }
}


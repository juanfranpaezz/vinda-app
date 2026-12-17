package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.BillingCycle;
import com.vinda.vinda.model.enums.CancellationPolicyOnUnpaid;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import jakarta.persistence.*;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;

/**
 * Entidad que representa una empresa en el sistema.
 * 
 * Una empresa tiene:
 * - Un dueño (UserAccount con rol OWNER)
 * - Configuración preset (JSON con respuestas del cuestionario)
 * - Múltiples sucursales (Branch)
 * - Múltiples profesionales asociados (vía ProfessionalCompanyAssignment)
 * 
 * Aplica Single Responsibility Principle - solo representa la entidad empresa.
 * 
 * El campo configurationPreset contiene un JSON con la configuración de la empresa:
 * {
 *   "ownerType": "COMPANY_OWNER" | "INDEPENDENT_ACTOR",
 *   "ownerIsProfessional": true | false,
 *   "hasEmployees": true | false,
 *   "branchType": "MULTIPLE" | "SINGLE" | "VIRTUAL_ONLY" | "MIX",
 *   "hasMultipleRooms": true | false,
 *   "professionalsPerAppointment": "ONE" | "NONE" | "MULTIPLE",
 *   "clientsPerAppointment": "ONE" | "MULTIPLE"
 * }
 */
@Entity
@Table(name = "companies",
       indexes = {
           @Index(name = "idx_company_owner", columnList = "owner_id"),
           @Index(name = "idx_company_name", columnList = "name"),
           @Index(name = "idx_company_active", columnList = "is_active"),
           @Index(name = "idx_company_created_at", columnList = "created_at"),
           // D 2026-04-19: @username public resolver queries (case-insensitive slug lookup)
           @Index(name = "idx_company_username", columnList = "username"),
           // Scheduler queries: TrialExpiryScheduler + TrialReminderScheduler scan TRIAL companies
           // filtered by trialEndsAt — compound index avoids full-table scan at cron time.
           @Index(name = "idx_company_subscription_trial", columnList = "subscription_status, trial_ends_at"),
           // PendingManualExpiryScheduler scans companies with manual confirm mode active.
           // (V1.0 Laura flow — 2026-05-21)
           @Index(name = "idx_company_manual_confirm", columnList = "manual_confirmation_required")
       })
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"owner", "defaultBranch"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Company {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Nombre comercial de la empresa.
     */
    @NotNull
    @Size(min = 1, max = 255)
    @Column(nullable = false)
    private String name;

    /**
     * Razón social (nombre legal).
     * Opcional, puede ser igual al nombre.
     */
    @Column(name = "legal_name")
    private String legalName;

    /**
     * CUIT/CUIL o identificador fiscal.
     * Opcional.
     */
    @Column(name = "tax_id")
    private String taxId;

    /**
     * Dueño de la empresa.
     * Relación 1:1 - cada empresa tiene un único dueño.
     * 
     * NOTA: Esta relación se mantiene para consultas rápidas, pero el rol de OWNER
     * se debe gestionar también mediante UserRoleAssignment. Cuando se crea una empresa,
     * se debe crear automáticamente un UserRoleAssignment con role=OWNER para el usuario
     * que creó la empresa.
     * 
     * El owner debe ser un usuario con role=CLIENT (todos los usuarios excepto administradores).
     */
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "owner_id", nullable = false, unique = true)
    private UserAccount owner;

    /**
     * Preset de configuración en formato JSON.
     * Contiene las respuestas del cuestionario de configuración inicial.
     * Este preset determina qué funcionalidades y vistas se muestran en el frontend.
     */
    @Column(columnDefinition = "TEXT")
    private String configurationPreset;

    /**
     * Indica si la empresa está activa.
     * Permite desactivar empresas sin eliminarlas.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    /**
     * Si la empresa aparece en búsqueda pública (muro, listados).
     * FALSE cuando la empresa se crea como "solo horarios de trabajo" (sin reservas al público).
     */
    @Column(name = "visible_in_public_search", nullable = false)
    @Builder.Default
    private Boolean visibleInPublicSearch = true;

    /**
     * Rubro del negocio (SALUD_GENERAL, ODONTOLOGIA, PSICOLOGIA, etc.).
     * Se usa para filtrado en búsquedas públicas y perfil público.
     */
    @Column(name = "category", length = 50)
    private String category;

    // ==================== CONFIGURACIÓN DE RESERVAS ====================

    /**
     * Horas mínimas de anticipación para que un cliente pueda reservar un turno.
     * Si el turno está dentro de esta ventana → se considera "emergencia".
     * Default: 24 horas.
     */
    @Column(name = "min_hours_before_booking", nullable = false)
    @Builder.Default
    private Integer minHoursBeforeBooking = 24;

    /**
     * Días hacia adelante que el cliente puede ver y reservar turnos.
     * NULL = sin límite (puede reservar cualquier turno futuro disponible).
     * Ejemplo: 30 = solo puede reservar dentro de los próximos 30 días.
     */
    @Column(name = "max_days_before_booking")
    private Integer maxDaysBeforeBooking;

    // ==================== CONFIGURACIÓN DE TURNOS DE EMERGENCIA ====================

    /**
     * Si la empresa permite reservas de emergencia (dentro del plazo mínimo de cancelación).
     * FALSE = No se permiten reservas fuera del plazo mínimo.
     */
    @Column(name = "allow_emergency_booking", nullable = false)
    @Builder.Default
    private Boolean allowEmergencyBooking = false;

    /**
     * Sobrecosto fijo aplicado a turnos de emergencia.
     * 0 = sin sobrecosto (pero sigue siendo considerado emergencia).
     */
    @Column(name = "emergency_surcharge", precision = 10, scale = 2)
    @Builder.Default
    private BigDecimal emergencySurcharge = BigDecimal.ZERO;

    /**
     * Si TRUE, los turnos de emergencia se confirman automáticamente (CONFIRMED).
     * Si FALSE, quedan en EMERGENCY_PENDING hasta aprobación manual del owner.
     */
    @Column(name = "emergency_auto_approve", nullable = false)
    @Builder.Default
    private Boolean emergencyAutoApprove = false;

    // ==================== PERFIL PÚBLICO (MURO - Sprint 2 #10) ====================

    /**
     * Descripción pública de la empresa (visible sin autenticación).
     */
    @Column(name = "description", columnDefinition = "TEXT")
    private String description;

    /**
     * URL de foto de perfil de la empresa.
     */
    @Column(name = "profile_picture_url", length = 500)
    private String profilePictureUrl;

    /**
     * URL de foto de portada de la empresa.
     */
    @Column(name = "cover_picture_url", length = 500)
    private String coverPictureUrl;

    /**
     * Sitio web público de la empresa.
     */
    @Column(name = "website_url", length = 500)
    private String websiteUrl;

    /**
     * Teléfono de contacto público.
     */
    @Column(name = "phone", length = 20)
    private String phone;

    /**
     * Email de contacto público (diferente al de la cuenta del owner).
     */
    @Column(name = "contact_email", length = 255)
    private String contactEmail;

    // ==================== CIERRE TEMPORAL (Sprint 4 #26) ====================

    /**
     * Indica que la empresa está temporalmente cerrada (no acepta nuevas reservas).
     * Diferente de isActive (que representa desactivación permanente).
     * FALSE por defecto = empresa operativa.
     */
    @Column(name = "is_temporarily_closed", nullable = false)
    @Builder.Default
    private Boolean isTemporarilyClosed = false;

    /**
     * Mensaje visible al cliente cuando la empresa está cerrada.
     * Ejemplo: "Volvemos el 15 de enero. ¡Gracias por esperar!"
     */
    @Column(name = "closure_message", length = 500)
    private String closureMessage;

    /**
     * Fecha de reapertura esperada (opcional).
     * Si se configura, el sistema auto-reabre la empresa al llegar esta fecha (cron diario).
     */
    @Column(name = "reopens_at")
    private LocalDate reopensAt;

    // ==================== MENSAJERÍA (Sprint 4 #25) ====================

    /**
     * Sucursal predeterminada para recibir mensajes desde el muro público.
     * Cuando el cliente hace clic en "Contactar" en el perfil de la empresa,
     * el chat se abre directamente contra esta sucursal.
     * Si es null, el cliente debe elegir una sucursal manualmente.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "default_branch_id")
    private Branch defaultBranch;

    // ==================== MODO OPERATIVO (#17 CERO PROFESIONALES) ====================

    /**
     * Mínimo de profesionales requeridos por turno.
     * 0 = empresa de alquiler de espacios (sin profesional asignado)
     * 1 = un profesional por turno (estándar)
     * 2+ = múltiples profesionales por turno (colaboración, cirugías, etc.)
     *
     * Se deriva de {@code configurationPreset.professionalsPerAppointment} al crear la empresa
     * y se persiste aquí para consultas de runtime sin parsear JSON.
     */
    @Column(name = "min_professionals_required", nullable = false, columnDefinition = "INT NOT NULL DEFAULT 1")
    @Builder.Default
    private Integer minProfessionalsRequired = 1;

    // ==================== REDES SOCIALES (Muro) ====================

    /**
     * JSON con URLs de redes sociales de la empresa.
     * Formato: {"instagram":"url","facebook":"url","twitter":"url",...}
     * Plataformas: instagram, facebook, twitter, tiktok, youtube, linkedin, whatsapp, pinterest, threads
     */
    @Column(name = "social_links", columnDefinition = "TEXT")
    private String socialLinks;

    // ==================== ESTADÍSTICAS ====================

    @Column(name = "allow_professional_stats")
    @Builder.Default
    private Boolean allowProfessionalStats = false;

    // ==================== NOTAS DE PROFESIONALES (F2-2) ====================

    /**
     * Si el dueño puede leer el contenido de las notas de sus profesionales sobre clientes.
     *
     * INMUTABLE: se establece al crear la empresa y no puede modificarse después.
     * Cuando TRUE:  si el profesional deja la empresa, sus notas quedan en la empresa.
     * Cuando FALSE: si el profesional deja la empresa, sus notas se van con él.
     */
    @Column(name = "owner_can_read_notes", nullable = false, updatable = false)
    @Builder.Default
    private Boolean ownerCanReadNotes = false;

    // ==================== BRIEFING MATUTINO (F2-4) ====================

    /**
     * Hora a la que se envía el briefing diario a los profesionales.
     * Rango permitido: 5–11. Default: 7 (7:30 AM).
     */
    @Column(name = "briefing_hour", nullable = false)
    @Builder.Default
    private Integer briefingHour = 7;

    /**
     * Minutos de la hora de briefing. Default: 30.
     */
    @Column(name = "briefing_minute", nullable = false)
    @Builder.Default
    private Integer briefingMinute = 30;

    // ==================== RESERVA DUPLICADA ====================

    /**
     * Si TRUE, un cliente puede reservar el mismo turno más de una vez (ej: para traer acompañante sin cuenta).
     * FALSE (default): un cliente = un lugar por turno.
     */
    @Column(name = "allow_duplicate_booking", nullable = false)
    @Builder.Default
    private Boolean allowDuplicateBooking = false;

    // ==================== @USERNAME (D 2026-04-19) ====================

    /**
     * Identificador único público del negocio (slug).
     * Formato: ^[a-z0-9_]{3,30}$ (solo minúsculas, números y guión bajo).
     *
     * Nullable hasta que CompanyUsernameMigrationRunner asigne slugs a todos los negocios.
     * Post-migration: se puede agregar @NotBlank en un deploy posterior.
     *
     * Colisiones en migration: algoritmo suffix incremental _2, _3... (ver CompanyUsernameMigrationRunner).
     * RESERVED_USERNAMES: la lista está en CompanyUsernameMigrationRunner para evitar squatting
     * de rutas del sistema (admin, api, www, vinda, etc.).
     *
     * Cambios de username: máximo 1 cambio cada 30 días (lastUsernameChangeAt enforza el cooldown).
     * Anti-phishing hold (reservar username viejo 14d post-change) = DEFERRED V1.1 (D-6).
     */
    @Pattern(regexp = "^[a-z0-9_]{3,30}$", message = "El username solo puede contener letras minúsculas, números y guión bajo, entre 3 y 30 caracteres")
    @Column(name = "username", length = 30, unique = true)
    private String username;

    /**
     * Fecha del último cambio de username (para enforcar cooldown de 30 días).
     * Null si el username fue asignado por migración (no se considera "cambio voluntario").
     */
    @Column(name = "last_username_change_at")
    private LocalDateTime lastUsernameChangeAt;

    // ==================== WHATSAPP INTEGRATION (WA-AI-04) ====================

    /**
     * WhatsApp Business Account phone number ID from Meta.
     * Format: numeric string, e.g. "123456789012345" (Meta phoneNumberId).
     *
     * Used by WhatsAppRoutingService to route inbound messages to the correct company.
     * Each company that uses the WA Receptionist must have a unique WABA number assigned.
     *
     * SEC: Unique constraint enforces one-to-one mapping; prevents two companies
     * from claiming the same WABA phone number and stealing each other's messages.
     *
     * NULL = company is not using the WA integration.
     */
    @Column(name = "waba_phone_number_id", length = 50, unique = true)
    private String wabaPhoneNumberId;

    // ==================== WAB SESSION LIMITS (D 2026-04-19) ====================

    /**
     * Cantidad de sesiones WAB (WhatsApp AI Booking) consumidas en el mes actual.
     *
     * Incrementado atómicamente via companyRepository.incrementWabSessionsUsed(id)
     * cada vez que el AuthorizationGatewayService ejecuta una acción de booking real.
     * No se cuenta: SHOW_INFO, ASK_CLARIFICATION, ni intentos rechazados (DEEP_LINK_REQUIRED).
     *
     * Reset mensual: WabSessionsResetScheduler corre el día 1 de cada mes a las 00:00.
     */
    @Column(name = "wab_sessions_used_current_month", nullable = false,
            columnDefinition = "INT NOT NULL DEFAULT 0")
    @Builder.Default
    private Integer wabSessionsUsedCurrentMonth = 0;

    /**
     * Override manual del límite mensual WAB por admin (nullable = usar límite del plan).
     *
     * Null = el límite se deriva de subscriptionPlan via PlanLimitService.getMaxWabSessions().
     * Non-null = override manual (ej: admin sube el cupo de un negocio específico).
     * Endpoint admin: PATCH /api/admin/companies/{id}/wab-override (@PreAuthorize ADMINISTRATOR).
     */
    @Column(name = "wab_sessions_limit_current_month")
    private Integer wabSessionsLimitCurrentMonth;

    /**
     * Timestamp del último reset del contador wabSessionsUsedCurrentMonth.
     * Poblado por WabSessionsResetScheduler al ejecutar el reset mensual.
     * Null para empresas creadas antes de D o antes de su primer mes con WAB activo.
     */
    @Column(name = "wab_sessions_reset_at")
    private LocalDateTime wabSessionsResetAt;

    // ==================== PLAN DE SUSCRIPCIÓN ====================

    /**
     * Plan de suscripción activo de la empresa.
     * Determina los límites de profesionales y turnos por mes.
     * Default: ESENCIAL (piso de Pricing V3, $9.900/mes con 30d trial gratuito).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "subscription_plan", nullable = false, length = 20)
    @Builder.Default
    private SubscriptionPlan subscriptionPlan = SubscriptionPlan.ESENCIAL;

    /**
     * Estado de la suscripción.
     * Toda empresa nueva arranca en TRIAL (D3 2026-04-19).
     * Transición TRIAL → SUSPENDED el día 31 si no hay pago (TrialExpiryScheduler).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "subscription_status", nullable = false, length = 20)
    @Builder.Default
    private SubscriptionStatus subscriptionStatus = SubscriptionStatus.TRIAL;

    /**
     * Timestamp de cuándo el owner completó el setup (subscriptionStartedAt).
     * Punto de referencia para calcular el estado del trial y ciclos de facturación.
     * NULL para empresas creadas antes de Fase A (2026-04-19), se interpreta como trial no iniciado.
     */
    @Column(name = "subscription_started_at")
    private LocalDateTime subscriptionStartedAt;

    /**
     * Fecha de fin del período de prueba (trial).
     * Se establece en complete-setup como subscriptionStartedAt + 30 días.
     * El día 31 el scheduler pone subscriptionStatus=SUSPENDED si no hay pago.
     * NULL = empresa pre-Fase A (sin trial configurado).
     */
    @Column(name = "trial_ends_at")
    private LocalDateTime trialEndsAt;

    /**
     * Flag: reminder email sent at 7 days before trial expiry (day 23).
     * PENTEST-B10 fix: exact-day matching (daysUntilExpiry == 7) creates silent skip window
     * when scheduler misses a day (downtime, restart). Now uses <= 7 && !sent7d.
     */
    @Column(name = "trial_reminder_sent_7d", nullable = false)
    @Builder.Default
    private Boolean trialReminderSent7d = false;

    /**
     * Flag: reminder email sent at 3 days before trial expiry (day 28).
     * PENTEST-B10 fix: ensures reminder is sent even if exact day 28 is missed.
     */
    @Column(name = "trial_reminder_sent_3d", nullable = false)
    @Builder.Default
    private Boolean trialReminderSent3d = false;

    /**
     * Flag: reminder email sent at 1 day before trial expiry (day 30).
     * PENTEST-B10 fix: last-call reminder guaranteed via <= 1 && !sent1d logic.
     */
    @Column(name = "trial_reminder_sent_1d", nullable = false)
    @Builder.Default
    private Boolean trialReminderSent1d = false;

    /**
     * Fecha de fin del período pagado cuando el owner cancela voluntariamente (ACTIVE → CANCELLED).
     *
     * Set al momento de la cancelación voluntaria como subscriptionStartedAt + 30 días del ciclo actual.
     * CancelledExpiryScheduler evalúa este campo a las 3 AM diariamente: si now > subscriptionPeriodEnd
     * transiciona a SUSPENDED (acceso se agota al terminar el período pagado).
     *
     * NULL para empresas que nunca tuvieron un plan ACTIVE, o legado pre-Fase F5.
     * Scheduler salta graciosamente si es null (R-04: no suspender por datos faltantes).
     */
    @Column(name = "subscription_period_end")
    private LocalDateTime subscriptionPeriodEnd;

    /**
     * Token de tarjeta MP para cobro automático (preapproval).
     * Opcional: el owner puede no guardar tarjeta en el wizard (D2 2026-04-19).
     * Si está presente y vinda.billing.auto-charge.enabled=true, se usa para cobro recurrente.
     */
    @Column(name = "payment_method_token", length = 255)
    private String paymentMethodToken;

    /**
     * ID de suscripción recurrente en MercadoPago (preapproval_id).
     * Poblado cuando el feature flag vinda.billing.auto-charge.enabled se activa
     * y se crea el preapproval con el token guardado.
     * NULL hasta que el CEO active el flag post-monotributo (D2 2026-04-19).
     */
    @Column(name = "mp_preapproval_id", length = 100)
    private String mpPreapprovalId;

    /**
     * Marca de la tarjeta guardada (ej. "visa", "master", "amex").
     * Usado en UI: "Visa •••• 4242". Null si el owner no guardó tarjeta.
     */
    @Column(name = "payment_method_brand", length = 20)
    private String paymentMethodBrand;

    /**
     * Últimos 4 dígitos de la tarjeta guardada para mostrar en UI.
     * Ej. "4242". Null si el owner no guardó tarjeta.
     */
    @Column(name = "payment_method_last_four", length = 4)
    private String paymentMethodLastFour;

    /**
     * B04 (2026-04-21): timestamp en que se inició la reactivación payment-first.
     * Marcador exclusivo del estado transicional PENDING_PAYMENT — set cuando reactivate
     * crea un MP preapproval y clear cuando el webhook confirma (authorized) o cancela
     * (rejected/cancelled). El PendingReactivationTimeoutScheduler usa este campo para
     * detectar empresas stuck >24h sin webhook confirmación y revertirlas a CANCELLED.
     *
     * NULL salvo durante la ventana PENDING_PAYMENT → ACTIVE.
     */
    @Column(name = "pending_reactivation_at")
    private LocalDateTime pendingReactivationAt;

    // ==================== PRICING V4 — BILLING + WIZARD METADATA (D6.1 2026-04-28) ====

    /**
     * Ciclo de facturación seleccionado por el owner.
     *
     * <p>{@link BillingCycle#MONTHLY} = cobro recurrente mensual (default).
     * {@link BillingCycle#ANNUAL} = cobro al inicio del año con 20% off (Bloque I-A 2026-04-27).
     *
     * <p>Cambios mid-cycle (mensual ↔ anual) requieren self-service flow Fase G + recálculo
     * de proración.
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "billing_cycle", nullable = false, length = 20)
    @Builder.Default
    private BillingCycle billingCycle = BillingCycle.MONTHLY;

    /**
     * Timestamp del momento exacto en que se eligió o cambió el plan actual.
     * Distinto de {@link #subscriptionStartedAt} y {@link #createdAt}: este campo se
     * actualiza también al hacer changePlan (upgrade/downgrade), por lo que es la base
     * correcta para calcular proración (días restantes en ciclo actual).
     *
     * <p>Set inicial: durante el wizard al confirmar plan.
     * Update: en {@code BillingService.changePlan} cada vez que cambia
     * {@link #subscriptionPlan} o {@link #billingCycle}.
     *
     * <p>NULL para empresas pre-Pricing V4 (drop DB autorizado V1.0 elimina el caso).
     */
    @Column(name = "plan_selected_at")
    private LocalDateTime planSelectedAt;

    /**
     * Cantidad de sucursales DECLARED por el owner en el wizard de onboarding.
     *
     * <p>Distinto del count actual de sucursales activas (que puede ser 0 al momento de
     * registro o variar después). Sirve para análisis post-launch: "¿la gente declaró
     * lo que realmente usa?".
     *
     * <p>Privacy: campo interno, no expuesto a otros tenants.
     * NULL = empresa pre-Pricing V4 o creada vía admin manual (no wizard).
     */
    @Column(name = "sucursal_count_at_signup")
    private Integer sucursalCountAtSignup;

    /**
     * Salas peor-caso (max sucursal) DECLARED por el owner en el wizard.
     * Mismas semánticas que {@link #sucursalCountAtSignup}.
     */
    @Column(name = "salas_count_at_signup")
    private Integer salasCountAtSignup;

    /**
     * Profesionales totales DECLARED por el owner en el wizard.
     * Mismas semánticas que {@link #sucursalCountAtSignup}.
     */
    @Column(name = "profes_count_at_signup")
    private Integer profesCountAtSignup;

    /**
     * Metadata libre del onboarding wizard (JSON), captura raw answers + plan deducido vs elegido.
     *
     * <p>Schema (todos los campos opcionales):
     * <pre>
     * {
     *   "deducedPlan": "ASISTENTE",
     *   "selectedPlan": "OFICINA",
     *   "wizardAnswers": { "sucursales": 1, "salasPorSucursal": [1], "profesionales": 1 },
     *   "wizardCompletedAt": "2026-04-28T15:30:00",
     *   "enterpriseRecommended": false
     * }
     * </pre>
     *
     * <p>Útil para análisis post-launch (override rate, sobre/sub-estimación). NO se
     * referencia desde código de business logic (las decisiones se basan en
     * {@link #subscriptionPlan} canónico).
     */
    @Column(name = "onboarding_metadata_json", columnDefinition = "TEXT")
    private String onboardingMetadataJson;

    // ==================== ENTITLEMENT OVERRIDE (Pricing V4 — D6.1 2026-04-28) ====

    /**
     * Override admin de los límites de capacidad por defecto del plan.
     *
     * <p>Formato JSON (todos los campos opcionales — los ausentes usan default del plan):
     * <pre>
     * { "maxBranches": 5, "maxRoomsPerBranch": 10,
     *   "maxProfessionals": 25, "maxMonthlyAppointments": 9999 }
     * </pre>
     *
     * <p>{@code NULL} = usar límites del plan default ({@code PlanCapacityLimits.forPlan}).
     *
     * <p>Casos de uso (V1.5+ formal, infra preparada en V1.0):
     * <ul>
     *   <li>Cliente Enterprise pre-V1.5 (>30 profes Oficina) — admin sube cap manualmente.</li>
     *   <li>Negociación comercial con cliente legacy.</li>
     *   <li>Hot-fix temporal sin redeploy (flag a un cliente puntual).</li>
     * </ul>
     *
     * <p>Solo modificable vía panel admin VINDA, no por owner. Endpoint admin pendiente V1.5.
     * Parsing defensivo en {@code EntitlementServiceImpl#applyOverride}: JSON corrupto fallback
     * a defaults del plan + log WARN.
     */
    @Column(name = "capacity_limits_override_json", columnDefinition = "TEXT")
    private String capacityLimitsOverrideJson;

    // ==================== PAYMENT DEPOSIT CONFIG (LF-2 2026-04-28) ====================
    // Configurable per-business: never hardcoded (anti-pattern R-HARDCODE, CEO rule 2026-04-24).
    // NULL = empresa no tiene cobro de saldo restante habilitado.

    /**
     * Horas antes del turno para generar el link de pago del saldo restante.
     * Ej: 48 = generar el link 48 horas antes del turno.
     * NULL = empresa no usa cobro de saldo restante (LF-2 feature off).
     */
    @Column(name = "pre_charge_hours_before_appointment")
    private Integer preChargeHoursBeforeAppointment;

    /**
     * Politica de cancelacion cuando el cliente no paga el saldo restante dentro del plazo.
     * NULL = usar default AUTO_CANCEL (scheduler aplica fallback).
     */
    @Enumerated(EnumType.STRING)
    @Column(name = "cancellation_policy_on_unpaid", length = 30)
    private CancellationPolicyOnUnpaid cancellationPolicyOnUnpaid;

    /**
     * Porcentaje de seña por defecto a nivel empresa (gap LF-2 — CEO directive 2026-05-08).
     *
     * <p>Cuando se crea un servicio nuevo SIN depositPercent explícito, el frontend
     * puede sugerir este valor como pre-relleno. El owner confirma por servicio.
     *
     * <p>Rango válido: 0.00 – 100.00 (BigDecimal; 0 = sin seña, 100 = cobro total como seña).
     * NULL = empresa no tiene default global (owner configura % por servicio individualmente).
     *
     * <p>Priority override: {@code Service.depositPercent} siempre tiene precedencia.
     * Este campo es SOLO un default de sugerencia/conveniencia, no se evalúa en runtime
     * de cálculo de seña (el snapshot se toma de Service directamente).
     */
    @jakarta.validation.constraints.DecimalMin(value = "0.00")
    @jakarta.validation.constraints.DecimalMax(value = "100.00")
    @Column(name = "deposit_percent_default", precision = 5, scale = 2)
    private BigDecimal depositPercentDefault;

    // ==================== PAYPAL STANDARD CHECKOUT (PP-T1 2026-05-06) ====================
    // Modelo 1 pass-through: cada pyme conecta su propia cuenta PayPal Business.
    // La plata va DIRECTA del cliente final al PayPal del pyme — VINDA nunca toca el dinero.
    // NO confundir con paymentMethodToken (línea ~494) que es token MP para suscripción VINDA-al-pyme.
    // NO se reusa PaymentIntegration (acoplada a OAuth; Modelo 1 no usa OAuth).

    /**
     * PayPal Business client_id público del pyme.
     * Pegado manualmente por el owner desde su panel PayPal Developer → My Apps & Credentials.
     * NULL = pyme no configuró PayPal aún (default).
     *
     * NO es un secreto: el client_id es público (distinto al Secret). Por eso no se encripta.
     * Formato esperado: alfanumérico ~80 chars (sandbox prefix "ATest", live sin prefix especial).
     */
    @Column(name = "paypal_client_id", length = 200)
    private String paypalClientId;

    /**
     * PayPal Business client_secret del pyme — encriptado AES-256-GCM.
     *
     * PP-T3 2026-05-06 — fix arquitectónico: Modelo 1 pass-through requiere que VINDA
     * obtenga un access_token OAuth 2.0 per-pyme via POST /v1/oauth2/token con
     * client_id:client_secret (client_credentials grant). Sin este campo, el backend no
     * puede hacer createOrder ni captureOrder server-side.
     *
     * Distinción de responsabilidades:
     *   - client_id (paypalClientId): PÚBLICO — lo copia el owner desde su panel PayPal Developer.
     *   - client_secret (este campo): SECRETO — NUNCA va al frontend. Solo VINDA backend lo lee
     *     para generar el access_token. Encriptado at-rest con EncryptedStringConverter (AES-256-GCM).
     *
     * Onboarding UI: sección PayPal en CompanySettings pide AMBOS fields (paso 3 del tutorial §7).
     * UX: mostrar el campo como password (ocultar en UI). Owner lo obtiene del mismo panel PayPal
     * Developer donde ve el client_id.
     *
     * Anti-pattern: NUNCA loguear este valor. PaypalPaymentServiceImpl usa PiiMaskUtil o
     * simplemente nunca referencia la variable en logs.
     *
     * Riesgo: si el owner regenera su client_secret en PayPal, debe actualizar este campo.
     * VINDA detecta el fallo (401 de PayPal) y muestra alerta al owner en settings.
     */
    @Column(name = "paypal_client_secret_encrypted", length = 500)
    @Convert(converter = com.vinda.vinda.util.EncryptedStringConverter.class)
    private String paypalClientSecretEncrypted;

    /**
     * PayPal merchant_id (Payer ID) del pyme.
     * Derivado del primer webhook recibido: PayPal incluye purchase_units[0].payee.merchant_id.
     * VINDA lo captura y lo usa para validar webhooks subsiguientes (anti-IDOR: previene que
     * un atacante mande webhook de otra cuenta y afecte turnos de este pyme).
     * NULL hasta que llegue el primer webhook exitoso.
     *
     * Anti-IDOR (R-04): step 4c de cada webhook valida receiver_id == paypalMerchantId.
     * Trust-on-first-use: el primer webhook setea el valor; riesgo bajo porque paypalEnabled
     * debe estar en TRUE (que requiere setup manual del tutorial) para que lleguen webhooks.
     */
    @Column(name = "paypal_merchant_id", length = 50)
    private String paypalMerchantId;

    /**
     * Toggle por empresa del cobro PayPal.
     * FALSE (default) = no se renderiza Smart Button aunque haya paypalClientId.
     * TRUE = renderiza Smart Button en booking si el servicio acepta PayPal.
     * Solo activable si paypalClientId fue validado (backend valida al guardar).
     */
    @Column(name = "paypal_enabled", nullable = false)
    @Builder.Default
    private Boolean paypalEnabled = false;

    /**
     * Modo PayPal: LIVE (producción real) o SANDBOX (testing).
     * Default LIVE: en VPS producción, el owner activa con sus credenciales reales.
     * SANDBOX: útil para que el owner testee su integración antes de activar en producción.
     * UI owner: toggle "Modo Sandbox (testing)" con advertencia "en Sandbox no se cobra plata real".
     *
     * Determina qué API base URL usa el backend:
     *   LIVE → https://api-m.paypal.com
     *   SANDBOX → https://api-m.sandbox.paypal.com
     */
    @Column(name = "paypal_mode", length = 10)
    @Builder.Default
    private String paypalMode = "LIVE";

    /**
     * PayPal Webhook ID del pyme — identificador único del webhook registrado en la app PayPal Developer.
     *
     * PP-T4 2026-05-06: requerido para verificar firmas de webhooks via PayPal
     * POST /v1/notifications/verify-webhook-signature. PayPal valida la firma RSA
     * server-side usando este ID para localizar el cert y la clave pública correctas.
     *
     * El owner obtiene este valor en: PayPal Developer → My Apps → <su app> → Webhooks tab
     * → el webhook que creó con URL VINDA → copiar "Webhook ID".
     *
     * Formato: alfanumérico ~20 chars (ej. "5YU60989W1234567X").
     * NULL = pyme aún no configuró webhook (verificación fallará → webhooks rechazados fail-closed).
     *
     * Anti-pattern: no confundir con paypalMerchantId (Payer ID del pyme).
     * PaypalWebhookId = ID del WEBHOOK (entidad de notificación). paypalMerchantId = ID de la CUENTA.
     *
     * R-04: NO es secreto — webhook_id es público según PayPal docs (el secreto es la clave RSA
     * que PayPal nunca expone a VINDA; la validación RSA ocurre server-side en PayPal).
     */
    @Column(name = "paypal_webhook_id", length = 120)
    private String paypalWebhookId;

    // ==================== ANTHROPIC AI COST CAP (Q5=B 2026-05-11) ===================
    // Contador mensual de costo Anthropic per-empresa con cap configurable (default $10/mes).
    // Implementa decisión CEO Q5=B 2026-05-11 — origen: revisor AI prompt injection 2026-05-10.
    // Lógica completa en AnthropicCostTracker; ver `service/AnthropicCostTracker.java`.

    /**
     * Costo USD acumulado de llamadas Anthropic API en el ciclo mensual actual.
     *
     * Incrementado atómicamente via {@code companyRepository.incrementMonthlyAiCost(id, delta)}
     * DESPUÉS de cada llamada exitosa a Claude (VindaAIService + OnboardingAIService).
     *
     * Reset LAZY (Q5=B): la próxima llamada IA del mes siguiente dispara
     * {@code resetAiCostIfPeriodOutdated} antes del cap check, set 0 + aiCostPeriodStart
     * al primer día del mes actual. NO hay scheduler de cron — más simple, sin dependencia.
     *
     * Precisión: DECIMAL(10,4) → permite hasta $999,999.9999. El cap default es $10.00 USD,
     * con margen amplio. Default 0.
     */
    @Column(name = "monthly_ai_cost_usd", nullable = false, precision = 10, scale = 4,
            columnDefinition = "DECIMAL(10,4) NOT NULL DEFAULT 0")
    @Builder.Default
    private BigDecimal monthlyAiCostUsd = BigDecimal.ZERO;

    /**
     * Primer día del ciclo mensual actual del contador {@link #monthlyAiCostUsd}.
     *
     * Setteado a la fecha del primer día del mes en que ocurrió la primera llamada IA
     * (o reset lazy). Permite detectar "el contador es de un mes pasado, hay que resetear"
     * sin tener que persistir la fecha de cada incremento.
     *
     * NULL para empresas creadas antes de Q5=B (2026-05-11) — el primer assertWithinMonthlyCap
     * lo settea al mes corriente y empieza a contar.
     */
    @Column(name = "ai_cost_period_start")
    private LocalDate aiCostPeriodStart;

    // ==================== MARKETPLACE SPLIT (LF-6 2026-04-28) ====================

    /**
     * Override por empresa para activar/desactivar el split MP Marketplace (Camino B).
     * NULL = usar flag global vinda.marketplace.split.enabled.
     * TRUE = split activo para esta empresa (aunque el flag global sea false).
     * FALSE = split forzado a off (aunque el flag global sea true).
     * Anti-patrón: NO usar este campo para hardcodear comportamiento — siempre configurable.
     */
    @Column(name = "marketplace_split_enabled")
    private Boolean marketplaceSplitEnabled;

    // ==================== CONFIRMACIÓN MANUAL DE RESERVAS (V1.0 Laura flow — 2026-05-21) ====================
    // Permite que empresas como Laura (psicóloga internacional) operen con un flujo de 2 pasos:
    // 1. La clienta reserva → queda en PENDING.
    // 2. La coordinadora (Andy) confirma manualmente via WhatsApp y registra el pago.
    // Default false: empresas existentes no se ven afectadas.
    // TODO: V1.1 — requires_client_account=false habilita flujo sin cuenta (cuenta ghost + OTP).

    /**
     * Feature flag: si true, las reservas nuevas crean un Appointment en status=PENDING
     * en lugar de CONFIRMED. La coordinadora confirma manualmente (Ver manualPendingConfirm en Appointment).
     * Default false: empresas existentes siguen con CONFIRMED automático.
     */
    @Column(name = "manual_confirmation_required", nullable = false)
    @Builder.Default
    private boolean manualConfirmationRequired = false;

    /**
     * V1.0: siempre true. V1.1: false habilita reserva sin cuenta (flujo cuenta ghost + OTP).
     * Se incluye ahora para que el campo exista en schema y evitar migration futura.
     */
    @Column(name = "requires_client_account", nullable = false)
    @Builder.Default
    private boolean requiresClientAccount = true;

    /**
     * Speech configurable post-reserva mostrado al cliente cuando la reserva queda en PENDING.
     * Laura escribe: "Andy te contacta en las próximas 24 horas hábiles...".
     * Null → frontend usa texto genérico de VINDA.
     * @Size(max=2000) valida en Jakarta (la columnDefinition TEXT ignora el DDL de @Size pero
     * la validación Bean Validation sigue activa antes de persistir).
     */
    @Column(name = "post_booking_message", columnDefinition = "TEXT")
    @Size(max = 2000)
    private String postBookingMessage;

    /**
     * Mensaje de bienvenida en la sección inicial del flujo de reserva.
     * Null → fallback a company.description.
     */
    @Column(name = "booking_welcome_message", columnDefinition = "TEXT")
    @Size(max = 1000)
    private String bookingWelcomeMessage;

    /**
     * Nombre de la coordinadora (ej: "Andy"). Mostrado en speech post-reserva y panel SUPERVISOR.
     * Null → no se muestra nombre de coordinadora.
     *
     * FIX F-06 (Agent C2 2026-05-22): Bean Validation @Size + @Pattern. Sin esto, la @Column length=100
     * solo es restricción DDL — un payload con coordinatorName de 5000 chars pasa a la JPA persist y
     * se trunca silenciosamente en MySQL strict mode O explota en lax mode. @Pattern excluye CR/LF
     * para mitigar header injection cuando coordinatorName se renderiza en subject de email
     * (PENTEST-OFF-07 parcial).
     */
    @Column(name = "coordinator_name", length = 100)
    @Size(max = 100, message = "El nombre del coordinador no puede tener más de 100 caracteres")
    @Pattern(regexp = "[^\\r\\n]*", message = "El nombre del coordinador no puede contener saltos de línea")
    private String coordinatorName;

    /**
     * WhatsApp de la coordinadora en formato E.164 (ej: "+5491112345678").
     * NUNCA expuesto en APIs públicas (R1 seguridad — evitar scraping).
     * Solo visible en AppointmentResponseDTO de una reserva exitosa (cliente autenticado)
     * y en el panel autenticado del SUPERVISOR/OWNER.
     * Validado en @PrePersist/@PreUpdate: si no es null, debe ser formato E.164.
     */
    @Column(name = "coordinator_whatsapp", length = 20)
    private String coordinatorWhatsapp;

    /**
     * userId del coordinador seleccionado (debe ser OWNER o SUPERVISOR de esta empresa).
     *
     * Persisted as Long plain (NO @ManyToOne) deliberadamente:
     *   - Evita circular fetches Company → UserAccount → UserRoleAssignment → Company.
     *   - Evita cascada accidental al borrar User (no queremos que un delete de User
     *     dispare cleanup de Company).
     *   - El service hace findById manual con validación explícita de role + companyId.
     *
     * NULL = empresa todavía no asignó coordinador (modo legacy text-libre, retrocompat).
     * NON-NULL = el verify exitoso lo seteó junto con coordinatorName + coordinatorWhatsapp.
     *
     * INVARIANTE: si non-null → debe existir UserRoleAssignment(userId=this,
     * companyId=this.id, role IN (OWNER, SUPERVISOR), isActive=true). El service
     * lo valida en updateCoordinator + en verify-code.
     */
    @Column(name = "coordinator_user_id")
    private Long coordinatorUserId;

    /**
     * Flag de verificación del WhatsApp del coordinador.
     * FALSE (default) = el número NO fue verificado vía OTP por Meta Cloud API.
     * TRUE = el coordinador recibió un OTP en su WhatsApp y lo confirmó.
     *
     * Reset a FALSE cada vez que cambia coordinatorWhatsapp (en service layer).
     *
     * GATE: si TRUE → owner puede activar manualConfirmationRequired.
     *        si FALSE → backend devuelve 400 en PUT /manual-confirm si intentás activar
     *        el toggle. Frontend deshabilita el toggle con tooltip.
     *
     * Por qué no se pone "isVerified" sino "Verified": consistency con feedback
     * jackson-lombok-boolean-is-serializacion — evitamos prefijo "is" en boolean wrapper
     * para que Jackson NO strip el prefijo a "verified" silenciosamente. El DTO
     * ManualConfirmConfigResponse usa @JsonProperty defensivo igual.
     */
    @Column(name = "coordinator_whatsapp_verified", nullable = false)
    @Builder.Default
    private Boolean coordinatorWhatsappVerified = false;

    /**
     * Horas hasta expiración automática del turno PENDING manual.
     * CEO Q4=B default 48h. PendingManualExpiryScheduler usa este valor per empresa.
     * Mínimo recomendado: 1h. Máximo práctico: 720h (30 días).
     * <p>
     * CM2 (CEO 2026-05-23 voto B): NULL = "sin expiración automática". Owner Laura puede
     * pausar el scheduler cuando hay reservas mid-flight que no quiere perder por timeout.
     * PendingManualExpiryScheduler.processCompany() debe SKIPEAR si este campo es null.
     * Cambio de int primitivo → Integer wrapper + nullable=true: requiere migration ALTER
     * COLUMN (Hibernate ddl-auto=update lo aplica auto en dev; producción puede necesitar
     * ALTER manual si la columna ya tenía data NOT NULL — los valores existentes se conservan).
     * Default sigue siendo 48 vía @Builder.Default para empresas nuevas.
     */
    @Column(name = "pending_manual_expiry_hours", nullable = true)
    @Builder.Default
    private Integer pendingManualExpiryHours = 48;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    // ==================== COMPORTAMIENTO DE DOMINIO (GRASP: Information Expert) ====================

    /**
     * Indica si la empresa está aceptando reservas nuevas.
     * Una empresa no acepta reservas si está desactivada o temporalmente cerrada.
     */
    public boolean isAcceptingBookings() {
        return Boolean.TRUE.equals(isActive) && !Boolean.TRUE.equals(isTemporarilyClosed);
    }

    /**
     * Indica si una reserva realizada ahora para la fecha/hora dada se considera emergencia.
     * Una reserva es emergencia cuando la anticipación es menor a minHoursBeforeBooking.
     *
     * @param appointmentStart datetime del turno a reservar
     */
    public boolean isEmergencyBooking(LocalDateTime appointmentStart) {
        if (appointmentStart == null || minHoursBeforeBooking == null) return false;
        long hoursUntilAppointment = ChronoUnit.HOURS.between(
                com.vinda.vinda.utils.TimezoneUtils.nowDateTimeFallback(), appointmentStart);
        return hoursUntilAppointment < minHoursBeforeBooking;
    }

    /**
     * Indica si la empresa requiere al menos un profesional por turno.
     */
    public boolean requiresProfessional() {
        return minProfessionalsRequired != null && minProfessionalsRequired > 0;
    }

    /**
     * Indica si la empresa aplica sobrecosto a turnos de emergencia.
     */
    public boolean hasEmergencySurcharge() {
        return emergencySurcharge != null && emergencySurcharge.compareTo(BigDecimal.ZERO) > 0;
    }

    /**
     * Indica si los turnos de emergencia se aprueban automáticamente.
     */
    public boolean autoApprovesEmergencies() {
        return Boolean.TRUE.equals(emergencyAutoApprove);
    }

    /**
     * Indica si el negocio tiene un username asignado (puede ser resuelto por @username lookup).
     */
    public boolean hasUsername() {
        return username != null && !username.isBlank();
    }

    /**
     * Retorna el límite efectivo de sesiones WAB para el mes actual.
     * Usa el override manual si está seteado; de lo contrario usa el límite del plan.
     * Este método es informativo — la validación real está en PlanLimitService.validateWabSessionAvailable().
     *
     * @param planLimit límite derivado del plan (obtenido de PlanLimitService.getMaxWabSessions)
     * @return límite efectivo (el override tiene prioridad)
     */
    public int effectiveWabLimit(int planLimit) {
        return wabSessionsLimitCurrentMonth != null ? wabSessionsLimitCurrentMonth : planLimit;
    }

    /**
     * Valida consistencia de la ventana de reserva antes de persistir.
     * maxDaysBeforeBooking debe representar al menos tantas horas como minHoursBeforeBooking.
     */
    @PrePersist
    @PreUpdate
    void validateBookingWindow() {
        if (minHoursBeforeBooking != null && maxDaysBeforeBooking != null) {
            int minDaysEquivalent = (int) Math.ceil(minHoursBeforeBooking / 24.0);
            if (maxDaysBeforeBooking < minDaysEquivalent) {
                throw new IllegalArgumentException(
                    "maxDaysBeforeBooking (" + maxDaysBeforeBooking + ") must be >= " +
                    minDaysEquivalent + " days (derived from minHoursBeforeBooking=" + minHoursBeforeBooking + ")"
                );
            }
        }
        // Validar formato E.164 del WhatsApp de la coordinadora (R1 — previene datos corruptos).
        // Formato obligatorio: + seguido de 7-15 dígitos.
        if (coordinatorWhatsapp != null && !coordinatorWhatsapp.isBlank()) {
            if (!coordinatorWhatsapp.matches("\\+[0-9]{7,15}")) {
                throw new IllegalArgumentException(
                    "coordinator_whatsapp debe ser formato E.164 (ej: +5491112345678)"
                );
            }
        }
    }
}


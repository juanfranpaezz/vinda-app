package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

/**
 * Repositorio para Company.
 * Permite consultar empresas del sistema.
 * 
 * Aplica Repository Pattern para encapsular acceso a datos.
 */
@Repository
public interface CompanyRepository extends JpaRepository<Company, Long> {

    @Query("SELECT c FROM Company c LEFT JOIN FETCH c.owner LEFT JOIN FETCH c.defaultBranch WHERE c.id = :id")
    Optional<Company> findByIdWithOwnerAndDefaultBranch(@Param("id") Long id);

    /**
     * Obtiene todas las empresas de un dueño.
     * 
     * @param owner Dueño de la empresa
     * @return Lista de empresas del dueño
     */
    List<Company> findByOwner(UserAccount owner);

    /**
     * Obtiene la primera empresa de un dueño.
     * 
     * @param owner Dueño de la empresa
     * @return Primera empresa del dueño si existe
     */
    Optional<Company> findFirstByOwner(UserAccount owner);

    /**
     * Verifica si existe una empresa con el nombre dado.
     * 
     * @param name Nombre de la empresa
     * @return true si existe
     */
    boolean existsByName(String name);

    Optional<Company> findByName(String name);

    /**
     * Obtiene todas las empresas activas.
     * 
     * @return Lista de empresas activas
     */
    List<Company> findByIsActiveTrue();

    /**
     * Paginado de empresas activas — used in UnifiedSearch to cap at 500 (prevents OOM).
     */
    @Query("SELECT c FROM Company c WHERE c.isActive = true")
    List<Company> findByIsActiveTrue(Pageable pageable);

    /**
     * Obtiene empresas activas por estado.
     * 
     * @param isActive Estado activo
     * @return Lista de empresas
     */
    List<Company> findByIsActive(Boolean isActive);

    /**
     * Busca empresas por nombre (case insensitive) y estado.
     * 
     * @param name Nombre a buscar
     * @param isActive Estado activo
     * @return Lista de empresas que coinciden
     */
    List<Company> findByNameContainingIgnoreCaseAndIsActive(String name, Boolean isActive);

    /**
     * Auto-reabre empresas cuya fecha de reapertura ya llegó.
     * Llamado por el cron diario de CompanyClosureAutoReopenService.
     */
    @Modifying
    @Query("UPDATE Company c SET c.isTemporarilyClosed = false, c.reopensAt = null " +
           "WHERE c.isTemporarilyClosed = true AND c.reopensAt IS NOT NULL AND c.reopensAt <= :today")
    int reopenCompaniesWhoseReopenDateHasPassed(@Param("today") LocalDate today);

    // ── Admin-only queries ────────────────────────────────────────────────────

    /**
     * Paginated company list with optional filters for admin panel.
     */
    @Query("SELECT c FROM Company c " +
           "WHERE (:plan IS NULL OR c.subscriptionPlan = :plan) " +
           "AND (:isActive IS NULL OR c.isActive = :isActive) " +
           "AND (:search IS NULL OR LOWER(c.name) LIKE LOWER(CONCAT('%', :search, '%')))")
    Page<Company> findAllForAdmin(
            @Param("plan") SubscriptionPlan plan,
            @Param("isActive") Boolean isActive,
            @Param("search") String search,
            Pageable pageable);

    /**
     * Count new companies created after a given date.
     */
    @Query("SELECT COUNT(c) FROM Company c WHERE c.createdAt >= :since")
    long countCreatedSince(@Param("since") LocalDateTime since);

    /**
     * Count all active companies.
     */
    long countByIsActiveTrue();

    /**
     * Count companies with an active (non-null) subscription plan.
     */
    long countBySubscriptionPlanNotNull();

    /**
     * Search companies by name (for admin global search, max 5).
     */
    @Query("SELECT c FROM Company c WHERE LOWER(c.name) LIKE LOWER(CONCAT('%', :q, '%'))")
    List<Company> searchForAdmin(@Param("q") String q, Pageable pageable);

    /**
     * Companies with no appointments after cutoff date (inactive detection).
     * Returns companies where the last appointment date is before the cutoff or no appointments exist.
     */
    @Query("SELECT c FROM Company c WHERE c.isActive = true AND c.id NOT IN " +
           "(SELECT DISTINCT a.company.id FROM Appointment a WHERE a.date >= :cutoffDate AND a.status <> 'AVAILABLE')")
    List<Company> findInactiveCompanies(@Param("cutoffDate") LocalDate cutoffDate);

    /**
     * Finds an active company by its WhatsApp Business Account phone number ID.
     * Used by WhatsAppRoutingService to route inbound WA messages to the correct tenant.
     *
     * @param wabaPhoneNumberId the Meta phoneNumberId from the webhook metadata
     * @return the matching company if found and active
     */
    Optional<Company> findByWabaPhoneNumberIdAndIsActiveTrue(String wabaPhoneNumberId);

    /**
     * Counts active companies that have a wabaPhoneNumberId configured.
     *
     * Used by WhatsAppStartupValidator (P0-3) to report WABA mapping coverage at boot.
     * A fast COUNT query — does not load entities.
     *
     * @return count of active companies with a non-null wabaPhoneNumberId
     */
    @Query("SELECT COUNT(c) FROM Company c WHERE c.isActive = true AND c.wabaPhoneNumberId IS NOT NULL")
    long countActiveWithWabaPhoneNumberId();

    /**
     * Returns all companies with the given subscription status.
     * Used by TrialExpiryScheduler to fetch TRIAL companies for daily expiry processing.
     *
     * Note: intentionally no companyId filter — this is a system-level cross-tenant query
     * used only by the scheduler (no user request context). R-04 multi-tenant filter
     * applies to user-facing queries, not internal scheduler operations.
     *
     * @param status SubscriptionStatus to filter by (e.g. TRIAL)
     * @return list of companies with the given status
     */
    List<Company> findBySubscriptionStatus(SubscriptionStatus status);

    // ==================== @USERNAME (D 2026-04-19) ====================

    /**
     * Busca una empresa activa por username (case-insensitive).
     * Usado por el endpoint público GET /api/public/businesses/@{username} (C.4).
     *
     * Case-insensitive: "PalermoFit" y "palermofit" resuelven al mismo negocio.
     * El slug se almacena siempre en lowercase (CompanyUsernameMigrationRunner y validación de update),
     * pero la lookup es case-insensitive para tolerar URLs manualmente tipadas.
     *
     * @param username slug del negocio
     * @return empresa activa si existe
     */
    Optional<Company> findByUsernameIgnoreCaseAndIsActiveTrue(String username);

    /**
     * Verifica si el username ya está tomado por otra empresa (para validación en update).
     *
     * @param username slug candidato
     * @return true si ya existe
     */
    boolean existsByUsernameIgnoreCase(String username);

    /**
     * Lista empresas sin username asignado (para CompanyUsernameMigrationRunner).
     * Solo carga campos mínimos para no inflar la sesión.
     *
     * @return lista de empresas que aún no tienen username
     */
    @Query("SELECT c FROM Company c WHERE c.username IS NULL")
    List<Company> findCompaniesWithoutUsername();

    // ==================== WAB SESSION MANAGEMENT (D 2026-04-19) ====================

    /**
     * Incremento atómico del contador wabSessionsUsedCurrentMonth.
     * Llamado por PlanLimitService.incrementWabSessionsUsed() tras una acción WAB exitosa.
     *
     * Operación atómica vía UPDATE directo para evitar race condition cuando múltiples
     * mensajes WA llegan en paralelo para el mismo negocio (alta concurrencia posible en peak hours).
     *
     * @param companyId ID de la empresa
     */
    @Modifying
    @Query(value = "UPDATE companies SET wab_sessions_used_current_month = wab_sessions_used_current_month + 1 " +
                   "WHERE id = :companyId", nativeQuery = true)
    void incrementWabSessionsUsed(@Param("companyId") Long companyId);

    /**
     * Reset mensual masivo de contadores WAB.
     * Llamado por WabSessionsResetScheduler el día 1 de cada mes a las 00:00.
     *
     * Bulk update para eficiencia — puede haber N negocios con WAB activo.
     */
    @Modifying
    @Query(value = "UPDATE companies SET wab_sessions_used_current_month = 0, wab_sessions_reset_at = NOW() " +
                   "WHERE subscription_plan IN ('ASISTENTE', 'SECRETARIA', 'OFICINA')", nativeQuery = true)
    int resetAllWabSessionCounters();

    // ==================== B04 BILLING RACE-CONDITION GUARDS (2026-04-21) ====================

    /**
     * B04 adjustment #3 (benchmark §D.2 item 3, risk R6/G6): pessimistic row-level lock.
     *
     * Used by OwnerBillingController.reactivate() AND MpPreapprovalServiceImpl webhook handlers.
     * Serialises concurrent mutations to the same company's subscription state:
     *   - Two near-simultaneous /reactivate clicks (double-click race) — second blocks on first.
     *   - /reactivate + MP webhook arriving mid-flight — whichever reaches the lock first runs
     *     to completion; the other reads the post-commit state and early-returns if the
     *     transition already happened.
     *
     * Without this lock the race window is ~10-50ms between read of subscriptionStatus
     * and save() — large enough at human click cadence to produce duplicate MP preapprovals
     * or state regression (PENDING_PAYMENT overwritten back to SUSPENDED).
     *
     * Must be called inside a transaction — @Transactional on the caller controls lock scope.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT c FROM Company c WHERE c.id = :id")
    Optional<Company> findByIdForUpdate(@Param("id") Long id);

    /**
     * B04 (2026-04-21): reverse-lookup by MP preapproval id — used by the webhook handler to
     * locate the company whose preapproval just changed state. The preapproval id is supplied
     * by MP in {@code data.id} of the webhook payload and is NOT user-controllable (cannot
     * be spoofed to target a different tenant), so no R-04 company filter applies here.
     */
    Optional<Company> findByMpPreapprovalId(String mpPreapprovalId);

    // ==================== PAYMENT RECONCILIATION (OR-10, 2026-04-24) ====================

    /**
     * Returns active companies that have a non-null mpPreapprovalId — i.e., companies with
     * an MP recurring subscription that can be reconciled against the MP API.
     *
     * Used exclusively by PaymentReconciliationScheduler (cross-tenant, system-level query).
     * No R-04 companyId filter applies here: this is not a user-facing query — the scheduler
     * needs ALL companies with subscriptions, not a single tenant's data.
     *
     * Pageable: caps batch size per run to respect MP rate limits. Page 0 is always used;
     * stateful cursor pagination is deferred to V1.1 when subscriber count exceeds 200.
     *
     * isActive = true guard: inactive companies are suspended/cancelled — no need to reconcile.
     */
    @Query("SELECT c FROM Company c WHERE c.mpPreapprovalId IS NOT NULL AND c.isActive = true")
    List<Company> findAllWithMpPreapprovalId(Pageable pageable);

    // ==================== REMAINING PAYMENT SCHEDULER (LF-2, 2026-04-28) ====================

    /**
     * Returns active companies with remaining payment charge configured.
     * preChargeHoursBeforeAppointment IS NOT NULL = company opted into the LF-2 remaining charge flow.
     * Cross-tenant: scheduler processes ALL companies. R-04 exclusion applies (system-level).
     */
    @Query("SELECT c FROM Company c WHERE c.preChargeHoursBeforeAppointment IS NOT NULL AND c.isActive = true")
    List<Company> findAllWithRemainingPaymentConfig();

    // ==================== ANTHROPIC AI COST TRACKING (Q5=B 2026-05-11) ===============

    /**
     * Reset LAZY del contador mensual de costo Anthropic cuando el ciclo almacenado
     * pertenece a un mes anterior al actual.
     *
     * Llamado por AnthropicCostTracker.assertWithinMonthlyCap() al inicio de cada llamada
     * Claude. UPDATE idempotente: si dos requests pisan a la vez tras el cambio de mes, el
     * segundo no-opea (WHERE excluye filas con ai_cost_period_start ya actualizado).
     *
     * R-46: nativeQuery para garantizar UPDATE atómico a nivel BD (no read-modify-save).
     * Sin esto, el reset sufriría race condition al cambio de mes con tráfico paralelo.
     *
     * @param companyId         empresa cuya cuenta resetear.
     * @param currentMonthStart primer día del mes corriente (ej: 2026-05-01).
     * @return cantidad de filas actualizadas (0 si ya estaba al día, 1 si se reseteó).
     */
    @Modifying
    @Query(value = "UPDATE companies SET monthly_ai_cost_usd = 0, ai_cost_period_start = :currentMonthStart " +
                   "WHERE id = :companyId AND (ai_cost_period_start IS NULL OR ai_cost_period_start < :currentMonthStart)",
           nativeQuery = true)
    int resetAiCostIfPeriodOutdated(@Param("companyId") Long companyId,
                                    @Param("currentMonthStart") LocalDate currentMonthStart);

    /**
     * Incremento atómico del contador monthlyAiCostUsd.
     *
     * Llamado por AnthropicCostTracker.recordUsage() DESPUÉS de cada llamada exitosa Claude
     * con el costo USD calculado del response usage.
     *
     * R-46: UPDATE nativo evita la race condition de read-modify-save cuando varios mensajes
     * WA paralelos contra la misma empresa sumarían al mismo contador (5 incrementos paralelos
     * con save() perderían 4 de los 5; con este UPDATE, los 5 se aplican).
     *
     * @param companyId empresa cuya cuenta incrementar.
     * @param delta     costo USD de la llamada actual (escala 4 decimales).
     * @return cantidad de filas actualizadas (1 si OK, 0 si la empresa no existe).
     */
    @Modifying
    @Query(value = "UPDATE companies SET monthly_ai_cost_usd = monthly_ai_cost_usd + :delta " +
                   "WHERE id = :companyId",
           nativeQuery = true)
    int incrementMonthlyAiCost(@Param("companyId") Long companyId,
                               @Param("delta") java.math.BigDecimal delta);

    // ==================== PAYPAL INTEGRATION (PP-T2 2026-05-06) ====================

    /**
     * Lookup company by PayPal merchant_id — usado por el webhook handler para
     * identificar qué empresa corresponde a un pago entrante.
     *
     * Anti-IDOR (R-04): el merchant_id es capturado del primer webhook real (PayPal lo incluye
     * en purchase_units[0].payee.merchant_id). VINDA lo setea — el atacante no puede controlarlo.
     * Un webhook con receiver_id = X solo modifica la empresa cuyo paypalMerchantId == X.
     *
     * Cross-tenant: un webhook de PayPal puede pertenecer a cualquier empresa con PayPal activo.
     * R-04 exclusión aplica: esta es una query de sistema para routing de webhooks, no user-facing.
     *
     * @param merchantId el merchant_id / Payer ID de PayPal (ej: "ME4CVFEMSXU66")
     * @return empresa activa con ese merchant_id, o empty si no existe
     */
    Optional<Company> findByPaypalMerchantIdAndIsActiveTrue(String merchantId);

    /**
     * Lista empresas con PayPal habilitado — para batch jobs futuros (ej: auditoría de
     * configuración, reportes de uso, migración a Modelo 3 Partner cuando se apruebe Plan D).
     *
     * Cross-tenant: batch/scheduler. R-04 exclusión aplica (no user-facing).
     *
     * @return lista de empresas con paypalEnabled = true
     */
    List<Company> findByPaypalEnabledTrue();

    /**
     * Lista empresas con confirmación manual activa (Flujo Laura V1.0).
     * Usada por PendingManualExpiryScheduler para saber qué empresas procesar.
     *
     * Cross-tenant: batch/scheduler. R-04 exclusión aplicada internamente en el scheduler
     * (procesa company by company, cada query filtra por company).
     *
     * @return lista de empresas con manualConfirmationRequired = true
     */
    List<Company> findByManualConfirmationRequiredTrue();
}


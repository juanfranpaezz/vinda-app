package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EmailNotVerifiedException;
import com.vinda.vinda.exception.OwnerAlreadyExistsException;
import com.vinda.vinda.model.dto.onboarding.TierPreviewRequestDTO;
import com.vinda.vinda.model.dto.onboarding.TierPreviewResponseDTO;
import com.vinda.vinda.model.dto.onboarding.WizardSubmitRequestDTO;
import com.vinda.vinda.model.dto.onboarding.WizardSubmitResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.BillingCycle;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.BusinessOnboardingService;
import com.vinda.vinda.service.DiscountCodeService;
import com.vinda.vinda.service.TierDeductionEngine;
import com.vinda.vinda.utils.InputSanitizer;
import com.vinda.vinda.utils.TimezoneUtils;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementación de {@link BusinessOnboardingService}.
 *
 * <p><b>Refactor 2026-05-06 (flujo único de registro, Q1=A):</b> el service ya NO crea
 * {@code UserAccount} — recibe el {@code currentUser} del SecurityContext (controller).
 * Eliminados: PasswordEncoder, UserAccountRepository, handleExistingUser().
 *
 * <p>Crea Company + UserRoleAssignment(OWNER) en una única transacción para el user
 * logueado. Validaciones nuevas pre-creación:
 * <ul>
 *   <li>Q5=A: si {@code !currentUser.isEmailVerified()} → 412 EmailNotVerifiedException.</li>
 *   <li>Q6=A V1.0: si {@code companyRepository.findFirstByOwner(currentUser).isPresent()}
 *       → 409 OwnerAlreadyExistsException (BRK-004).</li>
 * </ul>
 *
 * <p>Anti-tampering (E-12): el precio snapshot que manda el frontend se valida contra
 * el precio actual del plan (±5%). Hard-reject activo desde 2026-05-06.
 *
 * <p>R-04 multi-tenant: el método {@code submitWizard} crea la empresa — por definición
 * no puede filtrar por companyId de antemano. La empresa se convierte en el nuevo tenant
 * al momento de su creación. El owner debe autenticarse para todas las operaciones
 * post-wizard (endpoints /api/owner/** que sí filtran por companyId).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class BusinessOnboardingServiceImpl implements BusinessOnboardingService {

    private final CompanyRepository companyRepository;
    private final UserRoleAssignmentRepository userRoleAssignmentRepository;
    private final TierDeductionEngine tierDeductionEngine;
    private final ObjectMapper objectMapper;
    // Discount code application during wizard submit — applyCode() must run inside
    // the same @Transactional as Company creation so both roll back together on error.
    // If the discount code is invalid, the wizard submit is rejected and Company is NOT created.
    private final DiscountCodeService discountCodeService;
    // Cache eviction post-wizard (2026-05-09 root-cause fix AI chat 403):
    // Bypass via repository.save() no dispara @CacheEvict del UserRoleAssignmentService —
    // el refresh subsiguiente serviría companies[] cacheado desde el login original (vacío).
    // CacheManager permite limpiar "userRoles" + "userRoleAssignments" manualmente justo
    // después del save, garantizando que el próximo /auth/refresh vea el OWNER recién creado.
    private final CacheManager cacheManager;

    // Precios canónicos V1.0 (ARS) — reflejo de PLAN_CAPS en businessOnboardingAPI.js.
    // E-12: si el snapshot del frontend difiere en > 5%, hard-reject (SEC-WIZARD-PRICE 2026-05-06).
    private static final Map<SubscriptionPlan, int[]> PLAN_PRICES_ARS = Map.of(
            SubscriptionPlan.ESENCIAL,   new int[]{9900,  8250},
            SubscriptionPlan.ASISTENTE,  new int[]{29900, 24900},
            SubscriptionPlan.SECRETARIA, new int[]{59900, 49900},
            SubscriptionPlan.OFICINA,    new int[]{99900, 83200}
    );
    // Índice 0 = mensual, índice 1 = anual (en PLAN_PRICES_ARS).
    private static final int PRICE_IDX_MONTHLY = 0;
    private static final int PRICE_IDX_ANNUAL  = 1;

    // Trial: 30 días exactos desde subscriptionStartedAt (D3 2026-04-19).
    private static final int TRIAL_DAYS = 30;

    // E-12 tolerancia precio snapshot frontend vs precio canónico actual (5%).
    private static final double PRICE_TOLERANCE = 0.05;

    @Override
    @Transactional
    public WizardSubmitResponseDTO submitWizard(WizardSubmitRequestDTO req, UserAccount currentUser) {
        // Refactor 2026-05-06: currentUser proviene del JWT (controller via SecurityUtils).
        // NUNCA null aquí — Spring Security garantiza autenticación antes de invocar este método.
        String maskedEmail = PiiMaskUtil.maskEmail(currentUser.getEmail());
        log.info("[BizOnboarding] submitWizard userId={} email={} plan={} cycle={}",
                currentUser.getId(), maskedEmail, req.getSelectedPlan(), req.getBillingCycle());

        // ── 1. Q5=A: email verified gate (412) ─────────────────────────────────
        // Pre-requisito de negocio: no aceptamos crear empresas con email sin verificar.
        // Razón: el email es canal de billing/notificaciones; si es inválido, llega data sucia.
        if (!Boolean.TRUE.equals(currentUser.getEmailVerified())) {
            log.warn("[BizOnboarding] EMAIL_NOT_VERIFIED userId={} email={} — blocking wizard",
                    currentUser.getId(), maskedEmail);
            throw new EmailNotVerifiedException(
                    "Tenés que verificar tu email antes de crear una empresa. " +
                    "Revisá tu correo o reenviá el link de verificación.");
        }

        // ── 2. Q6=A V1.0: 1 user = 1 empresa OWNER (409, BRK-004) ──────────────
        // Si el usuario ya tiene una Company donde es owner, rechazamos. El frontend
        // tiene los IDs de la company en el JWT (companies[]) y redirige al panel.
        // BP-03: NO retornamos los IDs de la company existente — mensaje genérico.
        if (companyRepository.findFirstByOwner(currentUser).isPresent()) {
            log.warn("[BizOnboarding] OWNER_ALREADY_EXISTS userId={} — blocking duplicate company",
                    currentUser.getId());
            throw new OwnerAlreadyExistsException(
                    "Ya tenés una empresa creada. Andá al panel de tu negocio para gestionarla.");
        }

        // ── 3. Parsear + validar plan y ciclo ───────────────────────────────────
        SubscriptionPlan selectedPlan = parsePlanOrDefault(req.getSelectedPlan(), maskedEmail);
        BillingCycle billingCycle     = parseBillingCycleOrDefault(req.getBillingCycle(), maskedEmail);

        // ── 4. Deducción server-side del tier (cross-check del frontend) ─────────
        List<Integer> salas = req.getSalasPorSucursal();
        boolean planeaCrecer = Boolean.TRUE.equals(req.getPlaneaCrecer());
        TierDeductionEngine.TierResult deducedResult = tierDeductionEngine.computeTier(
                req.getSucursales(), salas, req.getProfesionales(), planeaCrecer);

        // Log divergencia deducedPlan frontend vs backend (analytics — no rechaza).
        String frontendDeduced = req.getDeducedPlan();
        if (frontendDeduced != null && !frontendDeduced.isBlank()
                && !frontendDeduced.equalsIgnoreCase(deducedResult.plan().name())) {
            log.warn("[BizOnboarding] TIER_MISMATCH email={} frontendDeduced={} backendDeduced={}",
                    maskedEmail, frontendDeduced, deducedResult.plan());
        }

        // ── 4b. Validar plan upgrade bypass (SEC-WIZARD-PLAN 2026-05-06) ──────────
        // Un owner puede registrarse con datos de ESENCIAL (1 suc, 1 prof) y selectedPlan=OFICINA
        // para obtener 30 días de trial con capacidades OFICINA sin justificación real.
        // SubscriptionPlan.ordinal() refleja la jerarquía: ESENCIAL(0) < ASISTENTE(1) < SECRETARIA(2) < OFICINA(3).
        // enterpriseRecommended=true = flag explícito del frontend indicando que el backend sugirió Enterprise
        // y el owner eligió OFICINA de todas formas → es un caso válido (no bypass).
        boolean selectedIsHigherThanDeduced = selectedPlan.ordinal() > deducedResult.plan().ordinal();
        boolean enterpriseOverride = Boolean.TRUE.equals(req.getEnterpriseRecommended())
                && deducedResult.isEnterprise();
        if (selectedIsHigherThanDeduced && !enterpriseOverride) {
            log.warn("[BizOnboarding] PLAN_UPGRADE_BYPASS email={} selectedPlan={} deducedPlan={} — rejected",
                    maskedEmail, selectedPlan, deducedResult.plan());
            throw new BadRequestException(
                "Tu negocio no califica para el plan " + selectedPlan.name() +
                ". El plan sugerido según tu capacidad declarada es " + deducedResult.plan().name() +
                ". Modificá tu selección o completá más datos de tu negocio.");
        }

        // ── 5. Validar snapshot precio E-12 ─────────────────────────────────────
        validatePriceSnapshot(req, selectedPlan, billingCycle, maskedEmail);

        // ── 6. Sanitizar nombre del negocio ─────────────────────────────────────
        String sanitizedName = InputSanitizer.sanitize(req.getBusinessName());

        // ── 7. Crear Company ─────────────────────────────────────────────────────
        // Refactor 2026-05-06: el owner ya existe (currentUser del JWT), saltamos la creación
        // de UserAccount + bcrypt. La transacción atómica ahora cubre Company + RoleAssignment.
        LocalDateTime now = TimezoneUtils.nowDateTimeFallback();
        LocalDateTime trialEndsAt = now.plusDays(TRIAL_DAYS);

        // Construir onboardingMetadataJson (analytics — ver Company Javadoc).
        String onboardingJson = buildOnboardingMetadataJson(req, deducedResult, now);

        Company company = Company.builder()
                .name(sanitizedName)
                .owner(currentUser)
                .subscriptionPlan(selectedPlan)
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .billingCycle(billingCycle)
                // planSelectedAt = momento del confirm del wizard (base para proración futura).
                .planSelectedAt(now)
                .subscriptionStartedAt(now)
                .trialEndsAt(trialEndsAt)
                // Counts declarados (analytics post-launch).
                .sucursalCountAtSignup(req.getSucursales())
                .salasCountAtSignup(salas != null && !salas.isEmpty()
                        ? salas.stream().mapToInt(Integer::intValue).max().orElse(1) : 1)
                .profesCountAtSignup(req.getProfesionales())
                .onboardingMetadataJson(onboardingJson)
                // Wizard onboarding crea Company sin profesionales aún — AI generará slots sin asignar;
                // minProfessionalsRequired=0 evita InvalidEntityException en AppointmentGenerationServiceImpl:124
                // (isSpaceRentalMode=true cuando minProfessionalsRequired==0, permite slots sin professional).
                .minProfessionalsRequired(0)
                .build();
        company = companyRepository.save(company);
        log.info("[BizOnboarding] Company created companyId={} ownerUserId={} plan={} cycle={}",
                company.getId(), currentUser.getId(), selectedPlan, billingCycle);

        // ── 8. Crear UserRoleAssignment OWNER (atómico en la misma transacción) ──
        // R-04: la asignación de OWNER es lo que habilita el acceso multi-tenant.
        UserRoleAssignment ownerRole = UserRoleAssignment.builder()
                .userAccount(currentUser)
                .company(company)
                .role(UserRole.OWNER)
                .isActive(true)
                .build();
        userRoleAssignmentRepository.save(ownerRole);
        log.info("[BizOnboarding] UserRoleAssignment OWNER created userId={} companyId={}",
                currentUser.getId(), company.getId());

        // ── 9. Aplicar código de descuento si fue provisto (opcional) ─────────────
        // applyCode() DEBE correr dentro de esta @Transactional — si lanza, Company +
        // UserRoleAssignment se revierten. Garantiza que el owner nunca quede con una
        // Company al precio full cuando esperaba descuento (fail-fast, sin pérdida silenciosa).
        // El frontend previamente validó el código con validate() (sin write); aquí el applyCode()
        // escribe el DiscountUsage row y es la única operación persistente del descuento.
        if (req.getDiscountCode() != null && !req.getDiscountCode().isBlank()) {
            int[] prices = PLAN_PRICES_ARS.get(selectedPlan);
            boolean isAnnual = billingCycle == BillingCycle.ANNUAL;
            BigDecimal baseAmount = new BigDecimal(isAnnual ? prices[PRICE_IDX_ANNUAL] : prices[PRICE_IDX_MONTHLY]);
            // applyCode() lanza IllegalArgumentException si el código falló la validación —
            // la excepción propaga al @Transactional y revierte toda la creación de Company.
            discountCodeService.applyCode(req.getDiscountCode(), baseAmount, company);
            log.info("[BizOnboarding] Discount code '{}' applied for companyId={}",
                    req.getDiscountCode(), company.getId());
        }

        // Cache eviction (2026-05-09): bypass via repository.save() arriba NO dispara
        // el @CacheEvict declarativo del UserRoleAssignmentService. Si no limpiamos manual,
        // el próximo /auth/refresh devuelve companies[] cacheado desde el login original (vacío)
        // → JWT post-refresh sin OWNER → /api/ai/onboarding-chat responde 403 → frontend muestra
        // "El asistente no está disponible en este momento". Mantener este invalidate apareado
        // con cualquier modificación futura del cache key en UserRoleAssignmentServiceImpl.
        evictUserRoleCaches(currentUser.getId());

        return WizardSubmitResponseDTO.builder()
                .companyId(company.getId())
                .ownerId(currentUser.getId())
                .plan(selectedPlan.name())
                .billingCycle(billingCycle.name())
                .trialEndsAt(trialEndsAt)
                .alreadyExisted(false)
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public TierPreviewResponseDTO previewTier(TierPreviewRequestDTO req) {
        boolean planeaCrecer = Boolean.TRUE.equals(req.getPlaneaCrecer());
        TierDeductionEngine.TierResult result = tierDeductionEngine.computeTier(
                req.getSucursales(),
                req.getSalasPorSucursal(),
                req.getProfesionales(),
                planeaCrecer);
        return TierPreviewResponseDTO.builder()
                .tier(result.plan().name())
                .enterprise(result.isEnterprise())
                .build();
    }

    // ==================== HELPERS PRIVADOS ====================================
    // Refactor 2026-05-06: handleExistingUser ELIMINADO — ya no aplica (todos los users
    // que llegan al service están autenticados, la idempotencia "email-existe" desaparece).

    /**
     * Parsea el plan seleccionado con fallback a ESENCIAL si el valor es inválido.
     * Anti-tampering: si el frontend manda un plan inválido, no crasheamos — loggeamos.
     */
    private SubscriptionPlan parsePlanOrDefault(String planStr, String maskedEmail) {
        SubscriptionPlan plan = tierDeductionEngine.parsePlan(planStr);
        if (planStr != null && !planStr.equalsIgnoreCase(plan.name())) {
            log.warn("[BizOnboarding] Invalid plan '{}' for email={} — defaulting to {}",
                    planStr, maskedEmail, plan);
        }
        return plan;
    }

    /**
     * Parsea el ciclo de facturación con fallback a MONTHLY si el valor es inválido.
     */
    private BillingCycle parseBillingCycleOrDefault(String cycleStr, String maskedEmail) {
        if (cycleStr == null || cycleStr.isBlank()) return BillingCycle.MONTHLY;
        try {
            return BillingCycle.valueOf(cycleStr.toUpperCase());
        } catch (IllegalArgumentException e) {
            log.warn("[BizOnboarding] Invalid billingCycle '{}' for email={} — defaulting to MONTHLY",
                    cycleStr, maskedEmail);
            return BillingCycle.MONTHLY;
        }
    }

    /**
     * E-12 anti-tampering: valida que el snapshot de precio del frontend esté dentro del
     * ±5% del precio canónico actual.
     *
     * SEC-WIZARD-PRICE (2026-05-06): hard-reject activo. Precios en V1.0 son constantes —
     * si el snapshot difiere en más del 5% es un intento de tampering o un bug del frontend
     * que no debe resultar en un registro. El dato persiste en onboardingMetadataJson y
     * podría usarse en billing automático futuro con el precio manipulado.
     */
    private void validatePriceSnapshot(WizardSubmitRequestDTO req,
                                        SubscriptionPlan plan,
                                        BillingCycle cycle,
                                        String maskedEmail) {
        Integer snapshot = req.getSelectedPlanPriceArs();
        if (snapshot == null) return; // frontend no mandó snapshot — ok, no validar

        int[] prices = PLAN_PRICES_ARS.get(plan);
        if (prices == null) return; // plan inválido ya loggeado en parsePlan

        int canonicalPrice = cycle == BillingCycle.ANNUAL ? prices[PRICE_IDX_ANNUAL] : prices[PRICE_IDX_MONTHLY];
        double diff = Math.abs(snapshot - canonicalPrice) / (double) canonicalPrice;
        if (diff > PRICE_TOLERANCE) {
            log.warn("[BizOnboarding] E-12 PRICE_MISMATCH email={} plan={} cycle={} " +
                            "snapshot={} canonical={} diff={}%",
                    maskedEmail, plan, cycle, snapshot, canonicalPrice,
                    String.format("%.1f", diff * 100));
            throw new BadRequestException("El precio seleccionado ya no es válido. Por favor, recargá la página e intentá de nuevo.");
        }
    }

    /**
     * Construye el JSON de metadata de onboarding para análisis post-launch.
     * Schema: { deducedPlan, selectedPlan, wizardAnswers: {...}, wizardCompletedAt, enterpriseRecommended }
     *
     * Defensivo: si falla la serialización (raro pero posible), loggea y retorna null
     * en lugar de abortar la transacción.
     */
    private String buildOnboardingMetadataJson(WizardSubmitRequestDTO req,
                                                TierDeductionEngine.TierResult deduced,
                                                LocalDateTime completedAt) {
        try {
            Map<String, Object> metadata = new HashMap<>();
            metadata.put("deducedPlan", deduced.plan().name());
            metadata.put("selectedPlan", req.getSelectedPlan());
            metadata.put("enterpriseRecommended", Boolean.TRUE.equals(req.getEnterpriseRecommended()));
            metadata.put("wizardCompletedAt", completedAt.toString());

            Map<String, Object> answers = new HashMap<>();
            answers.put("sucursales", req.getSucursales());
            answers.put("salasPorSucursal", req.getSalasPorSucursal());
            answers.put("profesionales", req.getProfesionales());
            answers.put("planeaCrecer", Boolean.TRUE.equals(req.getPlaneaCrecer()));
            metadata.put("wizardAnswers", answers);

            return objectMapper.writeValueAsString(metadata);
        } catch (JsonProcessingException e) {
            log.warn("[BizOnboarding] Failed to serialize onboardingMetadataJson: {}", e.getMessage());
            return null;
        }
    }

    /**
     * Limpia las cache entries de UserRoleAssignmentService asociadas al user dado.
     *
     * Necesario porque {@code userRoleAssignmentRepository.save()} (usado arriba para crear
     * el OWNER role en la misma transacción que la Company) NO dispara los {@code @CacheEvict}
     * declarativos de {@link com.vinda.vinda.service.impl.UserRoleAssignmentServiceImpl#create}.
     * Sin este invalidate, el próximo {@code /auth/refresh} sirve {@code companies[]} cacheado
     * desde el login original (vacío) → JWT post-refresh sin OWNER → endpoints
     * {@code /api/owner/**} y {@code /api/ai/onboarding-chat} responden 403.
     *
     * Cache names + key shape acoplados a UserRoleAssignmentServiceImpl:
     * - "userRoles": key = userAccount.id (Long)
     * - "userRoleAssignments": entries con key = "userId_RoleName" — limpiamos todo el cache
     *   porque no sabemos qué Role enums fueron consultados previamente.
     */
    private void evictUserRoleCaches(Long userId) {
        // Null-safe: tests construyen el service manualmente sin Spring (no inyectan CacheManager).
        // En runtime Spring siempre lo inyecta — no debería ser null en producción.
        if (cacheManager == null) {
            return;
        }
        Cache userRolesCache = cacheManager.getCache("userRoles");
        if (userRolesCache != null) {
            userRolesCache.evict(userId);
        }
        Cache userRoleAssignmentsCache = cacheManager.getCache("userRoleAssignments");
        if (userRoleAssignmentsCache != null) {
            // Las keys son "userId_RoleName" — limpieza completa es la opción simple y segura.
            userRoleAssignmentsCache.clear();
        }
        log.debug("[BizOnboarding] Caches userRoles/userRoleAssignments evicted for userId={}", userId);
    }
}

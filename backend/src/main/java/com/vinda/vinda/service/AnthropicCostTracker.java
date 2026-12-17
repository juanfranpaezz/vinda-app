package com.vinda.vinda.service;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Caffeine;
import com.vinda.vinda.exception.AnthropicMonthlyCapException;
import com.vinda.vinda.model.dto.owner.AIUsageDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

/**
 * Anthropic API cost tracking per-company with monthly cap enforcement (Q5=B).
 *
 * Implementa CEO Q5=B (2026-05-11): contador persistente MySQL per-empresa, cap configurable
 * (default $10.00 USD/mes), reset LAZY al primer día del mes (no scheduled).
 *
 * Origen: revisor AI prompt injection 2026-05-10 — "tope mensual Anthropic NO implementado
 * (solo comentario sin enforcement, 200/hora × 5 IPs = quema en menos de 30min)".
 *
 * Flujo de cada llamada Claude API:
 *   1. {@link #assertWithinMonthlyCap(Long)} ANTES del POST a Anthropic →
 *      lazy reset si cambió el mes + cap check + throw {@link AnthropicMonthlyCapException}.
 *   2. POST a Anthropic.
 *   3. {@link #recordUsage(Long, long, long, String)} DESPUÉS, con los tokens del response.
 *
 * Pricing (constantes hardcoded V1.0):
 *  - claude-sonnet-4-6: $3 / $15 por 1M tokens (input / output).
 *  - claude-haiku-4-5:  $0.25 / $1.25 por 1M tokens (input / output).
 *    Wave 8-AICost (2026-05-27): corrige MAS-31 — Haiku ya usa su pricing real en vez del
 *    pricing Sonnet que sobre-estimaba ~10x. Cap mensual refleja costos fieles.
 *
 * Thread-safety: el incremento del costo usa un UPDATE atómico via JPQL nativo en
 * CompanyRepository (no PESSIMISTIC_WRITE) — evita lock contention en peak hours WA donde
 * múltiples mensajes paralelos a la misma empresa son comunes. El lazy-reset también es
 * idempotente (UPDATE ... WHERE aiCostPeriodStart != currentMonthStart).
 *
 * @since 2026-05-11 (Q5=B)
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AnthropicCostTracker {

    /**
     * Pricing Sonnet 4.6 input: $3.00 por 1M tokens.
     * Constante porque Anthropic no expone el pricing en el API response — debe codificarse.
     * Si Anthropic cambia precios → update aquí + alertar al CEO.
     */
    private static final BigDecimal SONNET_INPUT_PRICE_PER_MILLION = new BigDecimal("3.00");

    /** Pricing Sonnet 4.6 output: $15.00 por 1M tokens. */
    private static final BigDecimal SONNET_OUTPUT_PRICE_PER_MILLION = new BigDecimal("15.00");

    /**
     * Pricing Haiku 4.5 input: $0.25 por 1M tokens (12x más barato que Sonnet).
     * Wave 8-AICost (2026-05-27): corrige MAS-31 donde Haiku usaba pricing Sonnet (~10x sobre-estima).
     * Con pricing real, el panel de uso AI refleja costos fieles; el monthly cap no bloquea
     * artificialmente a empresas WA-heavy que en realidad gastan mucho menos.
     */
    private static final BigDecimal HAIKU_INPUT_PRICE_PER_MILLION = new BigDecimal("0.25");

    /**
     * Pricing Haiku 4.5 output: $1.25 por 1M tokens (12x más barato que Sonnet).
     * Wave 8-AICost (2026-05-27): corrige MAS-31.
     */
    private static final BigDecimal HAIKU_OUTPUT_PRICE_PER_MILLION = new BigDecimal("1.25");

    /**
     * Divisor para convertir tokens a millones (pricing es por 1M).
     * Usar BigDecimal puro evita precision drift acumulado en muchas llamadas pequeñas.
     */
    private static final BigDecimal ONE_MILLION = new BigDecimal("1000000");

    /** Escala mínima para almacenar costo (4 decimales = $0.0001 = 1 / 10000 USD). */
    private static final int COST_SCALE = 4;

    private final CompanyRepository companyRepository;

    /**
     * Cap mensual de costo Anthropic en USD por empresa. Default $10.00.
     *
     * Configurable via env APP_ANTHROPIC_MONTHLY_CAP_USD. NO se agrega al
     * application-prod.properties acá (FIX-MINI-BATCH-3 edita ese archivo en paralelo).
     * El default literal en el @Value cubre el path en que la env no está seteada en VPS.
     */
    @Value("${app.anthropic.monthly-cap-usd:10.00}")
    private BigDecimal monthlyCapUsd;

    // ─── Wave 9-SecLLM (LLM10, 2026-05-27): per-company daily token budget ────
    //
    // DESIGN: daily token budget tracked IN-MEMORY (Caffeine, 24h rolling TTL).
    // Rationale: avoids DB schema change for V1.0 (no new column on Company required).
    // Tradeoff: counter resets on process restart — acceptable because (a) the monthly
    // DB cap is the hard financial limit; (b) daily cap is an anti-DoS fast-feedback
    // circuit, not a billing control; (c) Laura V1.0 single-server deployment.
    //
    // Anti-DoS purpose: prevents a burst attack (crafted long prompts, 200+/hour from
    // many phone numbers against one company) from draining the monthly cap in a single day.
    // Without a daily limit, an attacker can drain $10 in ~2h at 200 calls/hour × ~$0.0075/call.
    //
    // Degradation strategy: when daily token budget is ≥ DAILY_BUDGET_DEGRADE_THRESHOLD
    // (80% of daily limit), downgrade the model to Haiku for the rest of the day instead
    // of blocking. This preserves UX for Laura's clients while slashing cost ~12x per call.
    // Monthly hard cap still BLOCKS when reached (same as before).
    //
    // Feature flag: vinda.ai.token-cap.enabled (default true).
    // Daily limit: vinda.ai.token-cap.daily-limit-tokens (default 200_000 tokens/day/company).
    //   ~200K tokens = ~133 Haiku calls (1500 tok avg) or ~40 Sonnet calls.
    //   At Haiku pricing: ~200K × $0.25/1M = $0.05/day ≈ $1.50/month (well under $10 cap).
    //   At Sonnet pricing: ~200K × $3/1M = $0.60/day (aggressive but 1-day burst only).

    /**
     * Feature flag — enables daily token budget enforcement per company.
     * Set vinda.ai.token-cap.enabled=false to disable entirely (bypass to monthly cap only).
     */
    @Value("${vinda.ai.token-cap.enabled:true}")
    private boolean dailyTokenCapEnabled;

    /**
     * Daily token limit per company (input + output combined).
     * Default 200,000 tokens = ~133 avg Haiku calls or ~40 avg Sonnet calls.
     * When this threshold is reached, model is degraded to Haiku for the rest of the day.
     */
    @Value("${vinda.ai.token-cap.daily-limit-tokens:200000}")
    private long dailyTokenLimitPerCompany;

    /**
     * Fraction of daily limit at which model degrades to Haiku (default 0.80 = 80%).
     * Below this threshold: use the caller's preferred model.
     * At or above: degrade to Haiku to slow cost accumulation for the day.
     * Above 100% (limit exceeded): same degradation applies — Haiku still serves the request.
     * Monthly hard cap still BLOCKS entirely when reached.
     */
    private static final double DAILY_BUDGET_DEGRADE_THRESHOLD = 0.80;

    /**
     * Haiku model constant — the degradation target (Wave 9-SecLLM).
     * Same as VindaAIService.WA_MODEL — intentionally separate constant to avoid cross-service
     * coupling. If Anthropic releases a newer Haiku, update both to the same version.
     */
    private static final String HAIKU_MODEL_FOR_DEGRADATION = "claude-haiku-4-5-20251001";

    /**
     * In-memory per-company daily token counter.
     * Key: companyId (Long). Value: AtomicLong (total tokens in the rolling 24h window).
     * TTL: 24 hours — bucket resets naturally (no explicit cleanup needed).
     * Bounded at 10,000 companies (well above any realistic multi-tenant deployment).
     *
     * Thread-safety: Caffeine.get(key, mappingFunction) is single-initializer per key.
     * AtomicLong.addAndGet() is lock-free atomic — safe for concurrent WA webhook processing.
     */
    private final Cache<Long, AtomicLong> dailyTokenCount =
            Caffeine.newBuilder()
                    .maximumSize(10_000)
                    .expireAfterWrite(24, TimeUnit.HOURS)
                    .build();

    // ─── Wave 9-SecLLM (LLM10): daily budget enforcement ─────────────────────

    /**
     * Determines the model to use for a call, applying the daily token budget circuit breaker.
     *
     * Called BEFORE each Anthropic API call in VindaAIService and OnboardingAIService.
     *
     * Logic:
     *  1. Feature flag OFF → return preferredModel unchanged (no degradation).
     *  2. companyId null → return preferredModel (dev/test path, no enforcement).
     *  3. Daily token usage < 80% of limit → return preferredModel.
     *  4. Daily token usage ≥ 80% of limit → degrade to Haiku.
     *     Reason: slow cost accumulation for the rest of the day without breaking UX.
     *     Laura's clients still get responses; they are just handled by Haiku (still high quality
     *     for structured booking conversations per D-WA2 decision).
     *  5. Monthly cap reached → NOT handled here — caller must call assertWithinMonthlyCap()
     *     first, which throws AnthropicMonthlyCapException before we get here.
     *
     * Wave 9-SecLLM (LLM10, 2026-05-27): Circuit breaker anti-DoS. Prevents attacker with
     * 100+ WA phone numbers from draining monthly budget in a single day (~$0.60/day Sonnet
     * at 200 calls/h with avg 1500 tok). Once degraded to Haiku, cost drops ~12x.
     *
     * @param companyId      the company making the call (may be null → no enforcement)
     * @param preferredModel the model the caller wanted to use (Sonnet or WA_MODEL Haiku)
     * @return the model to actually use (may be downgraded to Haiku)
     */
    public String resolveModelWithBudget(Long companyId, String preferredModel) {
        if (!dailyTokenCapEnabled || companyId == null) {
            // Feature flag off or no tenant context → no degradation
            return preferredModel;
        }

        AtomicLong counter = dailyTokenCount.get(companyId, k -> new AtomicLong(0L));
        long currentTokens = counter.get();

        double usageFraction = dailyTokenLimitPerCompany > 0
                ? (double) currentTokens / dailyTokenLimitPerCompany
                : 0.0;

        if (usageFraction >= DAILY_BUDGET_DEGRADE_THRESHOLD) {
            // Already at or above 80% of daily limit → degrade to Haiku
            log.warn("[AnthropicCostTracker][LLM10] Daily token budget ≥{}% for company={} " +
                     "(tokens={}/{}) — degrading model {} → {}",
                    (int)(DAILY_BUDGET_DEGRADE_THRESHOLD * 100),
                    companyId, currentTokens, dailyTokenLimitPerCompany,
                    preferredModel, HAIKU_MODEL_FOR_DEGRADATION);
            return HAIKU_MODEL_FOR_DEGRADATION;
        }

        return preferredModel;
    }

    /**
     * Increments the daily in-memory token counter for a company.
     *
     * Called from recordUsage() after each successful Anthropic API call.
     * Intentionally separate from the DB monthly counter — the daily counter is ephemeral
     * anti-DoS state, while the DB counter is the financial ledger.
     *
     * @param companyId    company whose daily counter to increment
     * @param inputTokens  input tokens consumed in this call
     * @param outputTokens output tokens generated in this call
     */
    private void incrementDailyTokenCount(Long companyId, long inputTokens, long outputTokens) {
        if (!dailyTokenCapEnabled || companyId == null) return;
        AtomicLong counter = dailyTokenCount.get(companyId, k -> new AtomicLong(0L));
        long total = counter.addAndGet(inputTokens + outputTokens);
        if (total > dailyTokenLimitPerCompany) {
            // Log only on first breach to avoid log flood (subsequent calls still degrade via resolveModelWithBudget)
            if (total - (inputTokens + outputTokens) <= dailyTokenLimitPerCompany) {
                log.warn("[AnthropicCostTracker][LLM10] Daily token limit EXCEEDED for company={} " +
                         "(tokens={}/{}) — model will degrade to Haiku for rest of day",
                        companyId, total, dailyTokenLimitPerCompany);
            }
        }
    }

    /**
     * Returns the current daily token count for a company (for testing and monitoring).
     *
     * @param companyId company to query
     * @return current daily token count (0 if no calls today or flag off)
     */
    public long getDailyTokenCount(Long companyId) {
        if (companyId == null) return 0L;
        AtomicLong counter = dailyTokenCount.getIfPresent(companyId);
        return counter != null ? counter.get() : 0L;
    }

    /**
     * Verifica que la empresa esté dentro del cap mensual ANTES de hacer la llamada Anthropic.
     *
     * Effects:
     *  - Si el mes calendario actual difiere del aiCostPeriodStart almacenado → RESET LAZY
     *    (set monthlyAiCostUsd=0 + aiCostPeriodStart=primer-día-mes-actual). Esto reemplaza
     *    un scheduler de reset mensual: la primera llamada del mes paga el costo del reset
     *    en lugar de un cron a las 00:00 (más simple, sin dependencia adicional).
     *  - Si monthlyAiCostUsd >= cap → throw AnthropicMonthlyCapException (mapeado 429).
     *
     * Multi-tenant: la query es by-id; el companyId viene del flujo autenticado o de la
     * sesión WA (que ya pasó por WhatsAppRoutingService). NO hay path donde un usuario
     * arbitrario pueda elegir un companyId distinto al suyo aquí.
     *
     * @param companyId empresa que va a hacer la llamada Claude.
     * @throws AnthropicMonthlyCapException si la empresa alcanzó el cap.
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void assertWithinMonthlyCap(Long companyId) {
        if (companyId == null) {
            // Fallback: si por alguna razón no hay companyId (test, dev path) → no enforcear,
            // pero loguear WARN para detectar paths que perdieron el tenant.
            log.warn("[AnthropicCostTracker] assertWithinMonthlyCap called with null companyId — skipping enforcement");
            return;
        }

        Company company = companyRepository.findById(companyId).orElse(null);
        if (company == null) {
            log.warn("[AnthropicCostTracker] Company {} not found — skipping enforcement", companyId);
            return;
        }

        LocalDate currentMonthStart = YearMonth.now().atDay(1);
        LocalDate storedPeriodStart = company.getAiCostPeriodStart();

        // LAZY RESET: si el ciclo almacenado pertenece a un mes anterior (o es null en
        // empresas pre-Q5=B), reseteamos el contador a 0 y avanzamos el aiCostPeriodStart
        // al primer día del mes actual. Idempotente: si dos requests pisan a la vez, el
        // segundo UPDATE no-opea (el WHERE excluye filas ya actualizadas).
        if (storedPeriodStart == null || storedPeriodStart.isBefore(currentMonthStart)) {
            int reset = companyRepository.resetAiCostIfPeriodOutdated(companyId, currentMonthStart);
            if (reset > 0) {
                log.info("[AnthropicCostTracker] Reset monthly AI cost for company={} (oldPeriod={}, newPeriod={})",
                        companyId, storedPeriodStart, currentMonthStart);
                // Re-leer la entidad post-reset para que el chequeo de abajo vea el valor 0
                company = companyRepository.findById(companyId).orElse(company);
            }
        }

        BigDecimal currentCost = company.getMonthlyAiCostUsd() != null
                ? company.getMonthlyAiCostUsd()
                : BigDecimal.ZERO;

        // R-46: cap check usa >= en lugar de > porque el costo de la próxima llamada
        // empujaría sobre el cap. Permitir == sería estricto pero impreciso (un usuario
        // exactamente en cap podría hacer 1 llamada más sin enforcement).
        if (currentCost.compareTo(monthlyCapUsd) >= 0) {
            log.warn("[AnthropicCostTracker] Company {} BLOCKED — monthly AI cost ${} >= cap ${}",
                    companyId, currentCost, monthlyCapUsd);
            throw new AnthropicMonthlyCapException(companyId, currentCost, monthlyCapUsd);
        }
    }

    /**
     * Registra el costo de una llamada Claude API completa (input + output tokens).
     *
     * Llamado DESPUÉS de un POST exitoso a Anthropic (status 200) con los valores de
     * usage.input_tokens y usage.output_tokens del response JSON. Si Anthropic no devolvió
     * un bloque usage (raro pero posible en errores parciales), el caller pasa 0/0 y este
     * método no-opea.
     *
     * Atomic update: usa el UPDATE nativo en CompanyRepository en vez de read-modify-save.
     * Evita race condition cuando 5 mensajes WA paralelos contra la misma empresa intentan
     * sumar al mismo monthlyAiCostUsd — sin atomic, podríamos perder uno de los 5 incrementos.
     *
     * Pricing: diferenciado per-model desde Wave 8-AICost (2026-05-27). Haiku usa pricing
     * real ($0.25/$1.25 per 1M); Sonnet usa $3/$15 per 1M. Ver calculateCostUsd().
     *
     * @param companyId    empresa que hizo la llamada.
     * @param inputTokens  tokens de input (incluye system prompt + cached + history).
     * @param outputTokens tokens de output generados por Claude.
     * @param model        modelo usado (para logs; pricing diferenciado en V1.1).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void recordUsage(Long companyId, long inputTokens, long outputTokens, String model) {
        if (companyId == null) {
            log.warn("[AnthropicCostTracker] recordUsage called with null companyId — skipping");
            return;
        }
        if (inputTokens <= 0 && outputTokens <= 0) {
            log.debug("[AnthropicCostTracker] recordUsage no-op: zero tokens for company={}", companyId);
            return;
        }

        BigDecimal cost = calculateCostUsd(inputTokens, outputTokens, model);
        if (cost.compareTo(BigDecimal.ZERO) <= 0) {
            return;
        }

        // R-46: el WHERE de resetAiCostIfPeriodOutdated (en assertWithinMonthlyCap) ya
        // garantizó que aiCostPeriodStart esté al día. Acá solo sumamos al contador actual.
        int updated = companyRepository.incrementMonthlyAiCost(companyId, cost);
        if (updated == 0) {
            log.warn("[AnthropicCostTracker] incrementMonthlyAiCost matched 0 rows for company={} — entity missing?",
                    companyId);
        } else {
            log.info("[AnthropicCostTracker] company={} model={} in={} out={} cost=${}",
                    companyId, model, inputTokens, outputTokens, cost);
        }

        // Wave 9-SecLLM (LLM10): also increment in-memory daily token counter.
        // Done AFTER the DB write to keep the in-memory state consistent with real usage.
        incrementDailyTokenCount(companyId, inputTokens, outputTokens);
    }

    /**
     * Calcula el costo USD de una llamada Claude dado el tokens de input/output.
     *
     * Wave 8-AICost (2026-05-27): pricing diferenciado per-model.
     * Haiku usa constantes HAIKU_*; el resto (Sonnet, Opus, unknown) usa SONNET_* como fallback
     * conservador. Si Anthropic agrega nuevos modelos → agregar sus constantes aquí.
     *
     * Anterior a Wave 8: todos los modelos usaban Sonnet pricing → sobre-estimaba Haiku ~10x
     * (MAS-31). Corregido: el panel de uso AI y el monthly cap ahora reflejan costos reales.
     *
     * @return BigDecimal escalado a {@link #COST_SCALE} decimales con RoundingMode.HALF_UP.
     */
    private BigDecimal calculateCostUsd(long inputTokens, long outputTokens, String model) {
        // R-46: usar BigDecimal puro (no double) — acumular costos en USD donde miles de
        // llamadas suman pueden generar drift visible si usás double. La precision penalty
        // es despreciable acá (1 cálculo por API call).

        // Detectar si es modelo Haiku por prefijo. Claude naming: claude-haiku-X-Y-YYYYMMDD.
        // No usar equals exacto — versiones futuras de Haiku deben ser captadas automáticamente.
        boolean isHaiku = model != null && model.toLowerCase().contains("haiku");

        BigDecimal inputPrice = isHaiku ? HAIKU_INPUT_PRICE_PER_MILLION : SONNET_INPUT_PRICE_PER_MILLION;
        BigDecimal outputPrice = isHaiku ? HAIKU_OUTPUT_PRICE_PER_MILLION : SONNET_OUTPUT_PRICE_PER_MILLION;

        BigDecimal inputCost = new BigDecimal(inputTokens)
                .multiply(inputPrice)
                .divide(ONE_MILLION, COST_SCALE, RoundingMode.HALF_UP);

        BigDecimal outputCost = new BigDecimal(outputTokens)
                .multiply(outputPrice)
                .divide(ONE_MILLION, COST_SCALE, RoundingMode.HALF_UP);

        return inputCost.add(outputCost).setScale(COST_SCALE, RoundingMode.HALF_UP);
    }

    /**
     * Retorna el consumo IA actual de la empresa para mostrar en el panel del dueño.
     *
     * Multi-tenant: el caller (OwnerAIUsageController) resolvió la empresa desde el JWT.
     * Acá solo leemos. NO se aplica filtro tenant adicional porque la empresa ya viene
     * autenticada y es by-id.
     *
     * @param companyId empresa del dueño autenticado.
     * @return DTO con costo USD, cap, porcentaje, días restantes, blocked flag.
     */
    @Transactional(readOnly = true)
    public AIUsageDTO getUsageForCompany(Long companyId) {
        Company company = companyRepository.findById(companyId).orElseThrow();

        BigDecimal currentCost = company.getMonthlyAiCostUsd() != null
                ? company.getMonthlyAiCostUsd()
                : BigDecimal.ZERO;

        LocalDate periodStart = company.getAiCostPeriodStart();
        LocalDate currentMonthStart = YearMonth.now().atDay(1);

        // Si el ciclo almacenado quedó en un mes anterior → el costo "real" ya es 0
        // (el reset ocurrirá en la próxima llamada IA). Reportamos 0 para que el UI no
        // muestre un valor stale del mes pasado.
        if (periodStart == null || periodStart.isBefore(currentMonthStart)) {
            currentCost = BigDecimal.ZERO;
            periodStart = currentMonthStart;
        }

        BigDecimal percentUsed = monthlyCapUsd.compareTo(BigDecimal.ZERO) > 0
                ? currentCost.multiply(new BigDecimal("100"))
                        .divide(monthlyCapUsd, 2, RoundingMode.HALF_UP)
                : BigDecimal.ZERO;

        LocalDate nextPeriodStart = periodStart.plusMonths(1);
        int daysRemaining = (int) ChronoUnit.DAYS.between(LocalDate.now(), nextPeriodStart);
        daysRemaining = Math.max(0, daysRemaining);

        boolean blocked = currentCost.compareTo(monthlyCapUsd) >= 0;

        return AIUsageDTO.builder()
                .companyId(companyId)
                .costUsd(currentCost.setScale(COST_SCALE, RoundingMode.HALF_UP))
                .capUsd(monthlyCapUsd.setScale(2, RoundingMode.HALF_UP))
                .percentUsed(percentUsed)
                .periodStart(periodStart)
                .daysRemaining(daysRemaining)
                .blocked(blocked)
                .build();
    }

    /** Exposed para tests: cap configurado en runtime. */
    BigDecimal getMonthlyCapUsd() {
        return monthlyCapUsd;
    }

    /** Exposed para tests: permite inyectar el cap en unit tests sin Spring context. */
    void setMonthlyCapUsd(BigDecimal cap) {
        this.monthlyCapUsd = cap;
    }

    // Wave 9-SecLLM (LLM10): test helpers for daily token budget circuit breaker.
    // Package-private — only accessible from tests in the same package.

    /** Exposed para tests: permite simular límite diario bajo sin requerir Spring @Value. */
    void setDailyTokenLimitPerCompany(long limit) {
        this.dailyTokenLimitPerCompany = limit;
    }

    /** Exposed para tests: permite habilitar/deshabilitar el feature flag sin Spring @Value. */
    void setDailyTokenCapEnabled(boolean enabled) {
        this.dailyTokenCapEnabled = enabled;
    }
}

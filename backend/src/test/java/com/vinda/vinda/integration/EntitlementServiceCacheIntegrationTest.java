package com.vinda.vinda.integration;

import com.vinda.vinda.model.entitlement.PlanCapacityLimits;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.service.EntitlementService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.test.context.ActiveProfiles;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Integration test para verificar que el cache @Cacheable en
 * {@link com.vinda.vinda.service.impl.EntitlementServiceImpl#capacityLimitsForPlan}
 * funciona correctamente a través del Spring AOP proxy.
 *
 * <p>Contexto: D6 HIGH-4.21 (2026-04-28) detectó que la implementación tenía
 * self-invocation silenciosa. La llamada interna {@code this.capacityLimitsForPlan()}
 * desde {@code getEffectiveLimits()} bypassaba el proxy → @Cacheable no aplicaba.
 * Fix (2026-05-06): self-injection via {@code @Autowired @Lazy EntitlementService selfProxy}
 * + exposición de {@code capacityLimitsForPlan} en la interface.
 *
 * <p>Este test verifica 3 invariantes:
 * <ol>
 *   <li>Cache miss en primera invocación (entrada no existe todavía).</li>
 *   <li>Cache hit en segunda invocación (misma key — plan).</li>
 *   <li>Mismo resultado al pasar por {@code getEffectiveLimits} (ruta con selfProxy).</li>
 * </ol>
 */
@SpringBootTest
@ActiveProfiles("test")
@DisplayName("EntitlementService — @Cacheable integration (HIGH-4.21)")
class EntitlementServiceCacheIntegrationTest {

    @Autowired
    private EntitlementService entitlementService;

    @Autowired
    private CacheManager cacheManager;

    // ─── Helper ─────────────────────────────────────────────────────────────────

    private Object getCacheEntry(String key) {
        Cache cache = cacheManager.getCache("planCapacities");
        assertThat(cache).as("cache 'planCapacities' debe existir").isNotNull();
        Cache.ValueWrapper wrapper = cache.get(key);
        return wrapper != null ? wrapper.get() : null;
    }

    private void evictCache() {
        Cache cache = cacheManager.getCache("planCapacities");
        if (cache != null) {
            cache.clear();
        }
    }

    // ─── Tests ──────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("capacityLimitsForPlan — cache hit/miss via Spring proxy")
    class CapacityLimitsForPlanCache {

        @Test
        @DisplayName("Miss en primera invocación, hit en segunda")
        void cacheMissFirstCallHitSecond() {
            evictCache();
            String key = SubscriptionPlan.ESENCIAL.name();

            // Primera llamada → cache miss (debe poblar la entrada)
            PlanCapacityLimits firstResult = entitlementService.capacityLimitsForPlan(SubscriptionPlan.ESENCIAL);
            assertThat(firstResult).isNotNull();

            // Después de la primera llamada, la entrada debe existir en el cache
            Object cachedValue = getCacheEntry(key);
            assertThat(cachedValue)
                    .as("después de la primera invocación el cache debe tener la entrada '%s'", key)
                    .isNotNull();

            // Segunda llamada → hit (debe devolver el mismo objeto o valor equivalente)
            PlanCapacityLimits secondResult = entitlementService.capacityLimitsForPlan(SubscriptionPlan.ESENCIAL);
            assertThat(secondResult)
                    .as("segunda invocación debe devolver mismos límites")
                    .isEqualTo(firstResult);
        }

        @Test
        @DisplayName("Cache separado por plan — keys independientes")
        void cacheSeparateByPlan() {
            evictCache();

            PlanCapacityLimits esencial = entitlementService.capacityLimitsForPlan(SubscriptionPlan.ESENCIAL);
            PlanCapacityLimits asistente = entitlementService.capacityLimitsForPlan(SubscriptionPlan.ASISTENTE);

            // Cada plan tiene su propia key
            assertThat(getCacheEntry(SubscriptionPlan.ESENCIAL.name())).isNotNull();
            assertThat(getCacheEntry(SubscriptionPlan.ASISTENTE.name())).isNotNull();

            // Valores diferentes para planes diferentes
            assertThat(esencial.maxProfessionals()).isNotEqualTo(asistente.maxProfessionals());
        }

        @Test
        @DisplayName("Los 4 planes se cachean independientemente")
        void allFourPlansCached() {
            evictCache();

            for (SubscriptionPlan plan : SubscriptionPlan.values()) {
                PlanCapacityLimits limits = entitlementService.capacityLimitsForPlan(plan);
                assertThat(limits).as("plan %s debe retornar límites válidos", plan).isNotNull();
                assertThat(getCacheEntry(plan.name()))
                        .as("plan %s debe estar en cache después de primera invocación", plan)
                        .isNotNull();
            }
        }
    }

    @Nested
    @DisplayName("getEffectiveLimits — ruta selfProxy (cache aplica via proxy)")
    class GetEffectiveLimitsViaSelfProxy {

        @Test
        @DisplayName("getEffectiveLimits popula cache via selfProxy")
        void getEffectiveLimitsPopulatesCache() {
            evictCache();
            String key = SubscriptionPlan.ASISTENTE.name();

            Company company = Company.builder()
                    .id(999L)
                    .name("Test Company")
                    .isActive(true)
                    .subscriptionPlan(SubscriptionPlan.ASISTENTE)
                    .build();

            // Antes de getEffectiveLimits: cache vacío
            assertThat(getCacheEntry(key))
                    .as("cache debe estar vacío antes de la primera llamada")
                    .isNull();

            // getEffectiveLimits invoca selfProxy.capacityLimitsForPlan internamente
            PlanCapacityLimits limits = entitlementService.getEffectiveLimits(company);
            assertThat(limits).isNotNull();

            // Después de getEffectiveLimits: cache debe estar poblado (selfProxy pasó por el proxy)
            assertThat(getCacheEntry(key))
                    .as("getEffectiveLimits debe poblar el cache via selfProxy (HIGH-4.21 fix)")
                    .isNotNull();
        }

        @Test
        @DisplayName("getEffectiveLimits result coincide con capacityLimitsForPlan directo")
        void getEffectiveLimitsConsistentWithDirectCall() {
            evictCache();

            Company company = Company.builder()
                    .id(998L)
                    .name("Consistent Test Company")
                    .isActive(true)
                    .subscriptionPlan(SubscriptionPlan.SECRETARIA)
                    .build();

            PlanCapacityLimits viaGetEffective = entitlementService.getEffectiveLimits(company);
            PlanCapacityLimits viaDirect = entitlementService.capacityLimitsForPlan(SubscriptionPlan.SECRETARIA);

            // Sin override JSON, ambas rutas deben retornar los mismos límites canónicos
            assertThat(viaGetEffective.maxBranches()).isEqualTo(viaDirect.maxBranches());
            assertThat(viaGetEffective.maxRoomsPerBranch()).isEqualTo(viaDirect.maxRoomsPerBranch());
            assertThat(viaGetEffective.maxProfessionals()).isEqualTo(viaDirect.maxProfessionals());
            assertThat(viaGetEffective.maxMonthlyAppointments()).isEqualTo(viaDirect.maxMonthlyAppointments());
        }
    }
}

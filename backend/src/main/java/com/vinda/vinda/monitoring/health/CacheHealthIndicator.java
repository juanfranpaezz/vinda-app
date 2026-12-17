package com.vinda.vinda.monitoring.health;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.UUID;

/**
 * Health indicator personalizado para verificar el estado del sistema de caché.
 *
 * Verifica:
 * - Disponibilidad del CacheManager
 * - Estado de las cachés configuradas
 * - Capacidad de leer/escribir en caché
 *
 * @author VINDA Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CacheHealthIndicator implements HealthIndicator {

    private final CacheManager cacheManager;

    private static final String TEST_CACHE_VALUE = "health_probe_ok";

    @Override
    public Health health() {
        try {
            Collection<String> cacheNames = cacheManager.getCacheNames();

            if (cacheNames == null || cacheNames.isEmpty()) {
                log.warn("No caches configured in CacheManager");
                return Health.status("DEGRADED")
                        .withDetail("status", "no caches configured")
                        .withDetail("cacheManager", cacheManager.getClass().getSimpleName())
                        .build();
            }

            int healthyCaches = 0;
            int failedCaches = 0;

            // Verificar cada caché
            for (String cacheName : cacheNames) {
                try {
                    Cache cache = cacheManager.getCache(cacheName);

                    if (cache == null) {
                        log.warn("Cache '{}' is null", cacheName);
                        failedCaches++;
                        continue;
                    }

                    // Unique key per probe execution: prevents concurrent health check threads
                    // from evicting each other's test entry (race condition on shared static key).
                    // Root cause of intermittent "holidays" failure: last cache in iteration order
                    // is most exposed to concurrent probe evicts — see W31 investigation 2026-04-24.
                    String probeKey = "_health_probe_" + UUID.randomUUID() + "_";

                    // Always evict probe key in finally to avoid stale test entries in cache
                    try {
                        cache.put(probeKey, TEST_CACHE_VALUE);
                        Cache.ValueWrapper value = cache.get(probeKey);

                        if (value != null && TEST_CACHE_VALUE.equals(value.get())) {
                            healthyCaches++;
                        } else {
                            log.warn("Cache '{}' read/write test failed", cacheName);
                            failedCaches++;
                        }
                    } finally {
                        // Guaranteed cleanup regardless of test outcome
                        cache.evict(probeKey);
                    }

                } catch (Exception e) {
                    log.error("Health check failed for cache '{}': {}", cacheName, e.getMessage());
                    failedCaches++;
                }
            }
            
            // Construir respuesta según resultados
            if (failedCaches == 0) {
                log.debug("Cache health check: UP ({} caches healthy)", healthyCaches);
                return Health.up()
                        .withDetail("cacheManager", cacheManager.getClass().getSimpleName())
                        .withDetail("totalCaches", cacheNames.size())
                        .withDetail("healthyCaches", healthyCaches)
                        .withDetail("cacheNames", cacheNames)
                        .build();
            } else if (healthyCaches > 0) {
                log.warn("Cache health check: DEGRADED ({} healthy, {} failed)", healthyCaches, failedCaches);
                return Health.status("DEGRADED")
                        .withDetail("cacheManager", cacheManager.getClass().getSimpleName())
                        .withDetail("totalCaches", cacheNames.size())
                        .withDetail("healthyCaches", healthyCaches)
                        .withDetail("failedCaches", failedCaches)
                        .withDetail("cacheNames", cacheNames)
                        .build();
            } else {
                log.error("Cache health check: DOWN (all caches failed)");
                return Health.down()
                        .withDetail("cacheManager", cacheManager.getClass().getSimpleName())
                        .withDetail("totalCaches", cacheNames.size())
                        .withDetail("failedCaches", failedCaches)
                        .withDetail("error", "All caches failed health check")
                        .build();
            }
            
        } catch (Exception e) {
            log.error("Cache health check failed: {}", e.getMessage(), e);
            return Health.down()
                    .withDetail("error", e.getClass().getName())
                    .withDetail("message", e.getMessage())
                    .build();
        }
    }
}


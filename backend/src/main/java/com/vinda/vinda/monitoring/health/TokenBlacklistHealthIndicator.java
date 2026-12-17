package com.vinda.vinda.monitoring.health;

import com.vinda.vinda.service.TokenBlacklistService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.stereotype.Component;

/**
 * Health indicator personalizado para verificar el estado del Token Blacklist.
 * 
 * Verifica que el sistema de blacklist de tokens JWT esté funcionando correctamente,
 * lo cual es crítico para la seguridad (logout, revocación de tokens).
 * 
 * @author VINDA Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TokenBlacklistHealthIndicator implements HealthIndicator {

    private final TokenBlacklistService tokenBlacklistService;
    
    private static final String TEST_TOKEN = "_health_check_test_token_";

    @Override
    public Health health() {
        try {
            long startTime = System.currentTimeMillis();
            
            // Test 1: Verificar que podemos agregar a blacklist (expiración = epoch millis futuro, no TTL)
            long expiresAt = System.currentTimeMillis() + 60_000L;
            tokenBlacklistService.blacklistToken(TEST_TOKEN, expiresAt);
            
            // Test 2: Verificar que podemos consultar blacklist
            boolean isBlacklisted = tokenBlacklistService.isTokenBlacklisted(TEST_TOKEN);
            
            long responseTime = System.currentTimeMillis() - startTime;
            
            if (!isBlacklisted) {
                log.error("Token blacklist health check failed: token not found after adding");
                return Health.down()
                        .withDetail("error", "Token not found after adding to blacklist")
                        .withDetail("responseTimeMs", responseTime)
                        .build();
            }
            
            // Si todo OK
            log.debug("Token blacklist health check: UP ({}ms)", responseTime);
            return Health.up()
                    .withDetail("status", "operational")
                    .withDetail("responseTimeMs", responseTime)
                    .withDetail("testsPassed", 2)
                    .build();
                    
        } catch (Exception e) {
            log.error("Token blacklist health check failed: {}", e.getMessage(), e);
            return Health.down()
                    .withDetail("error", e.getClass().getName())
                    .withDetail("message", e.getMessage())
                    .withDetail("critical", true)
                    .withDetail("impact", "Users cannot logout properly")
                    .build();
        }
    }
}


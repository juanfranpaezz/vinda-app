package com.vinda.vinda.monitoring.health;

import com.vinda.vinda.service.TokenBlacklistService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.actuate.health.Status;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * El indicador debe usar expiración en epoch millis futuro (no TTL en segundos mal interpretado).
 */
class TokenBlacklistHealthIndicatorTest {

    private TokenBlacklistHealthIndicator indicator;

    @BeforeEach
    void setUp() {
        TokenBlacklistService service = new TokenBlacklistService();
        indicator = new TokenBlacklistHealthIndicator(service);
    }

    @Test
    @DisplayName("health() retorna UP cuando blacklist agrega y consulta correctamente")
    void health_returnsUp() {
        assertEquals(Status.UP, indicator.health().getStatus());
    }
}

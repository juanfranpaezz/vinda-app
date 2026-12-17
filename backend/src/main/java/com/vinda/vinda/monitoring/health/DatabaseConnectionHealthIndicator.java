package com.vinda.vinda.monitoring.health;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.actuate.health.Health;
import org.springframework.boot.actuate.health.HealthIndicator;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.SQLException;

/**
 * Health indicator personalizado para verificar la conexión a la base de datos.
 * 
 * Este indicador proporciona información detallada sobre el estado de la conexión
 * a MySQL, incluyendo el pool de conexiones HikariCP.
 * 
 * Estados posibles:
 * - UP: Conexión exitosa con tiempo de respuesta aceptable
 * - DOWN: No se puede conectar a la base de datos
 * - DEGRADED: Conexión lenta o problemas en el pool
 * 
 * @author VINDA Team
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DatabaseConnectionHealthIndicator implements HealthIndicator {

    private final DataSource dataSource;
    private final JdbcTemplate jdbcTemplate;
    
    private static final long HEALTHY_RESPONSE_TIME_MS = 500;
    private static final long DEGRADED_RESPONSE_TIME_MS = 2000;

    @Override
    public Health health() {
        try {
            long startTime = System.currentTimeMillis();
            
            // Verificar conexión básica
            try (Connection connection = dataSource.getConnection()) {
                boolean isValid = connection.isValid(5); // timeout 5 segundos
                long responseTime = System.currentTimeMillis() - startTime;
                
                if (!isValid) {
                    log.warn("Database connection is not valid");
                    return Health.down()
                            .withDetail("error", "Connection validation failed")
                            .withDetail("responseTimeMs", responseTime)
                            .build();
                }
                
                // Ejecutar query simple para verificar
                Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
                
                if (result == null || result != 1) {
                    log.warn("Database query test failed");
                    return Health.down()
                            .withDetail("error", "Query test failed")
                            .build();
                }
                
                // Obtener info del pool de conexiones (HikariCP)
                String poolInfo = getPoolInfo();
                
                // Determinar estado según tiempo de respuesta
                if (responseTime < HEALTHY_RESPONSE_TIME_MS) {
                    log.debug("Database health check: UP ({}ms)", responseTime);
                    return Health.up()
                            .withDetail("database", "MySQL")
                            .withDetail("responseTimeMs", responseTime)
                            .withDetail("status", "healthy")
                            .withDetail("poolInfo", poolInfo)
                            .build();
                } else if (responseTime < DEGRADED_RESPONSE_TIME_MS) {
                    log.warn("Database health check: DEGRADED ({}ms)", responseTime);
                    return Health.status("DEGRADED")
                            .withDetail("database", "MySQL")
                            .withDetail("responseTimeMs", responseTime)
                            .withDetail("status", "slow response")
                            .withDetail("poolInfo", poolInfo)
                            .build();
                } else {
                    log.error("Database health check: DOWN ({}ms - timeout)", responseTime);
                    return Health.down()
                            .withDetail("database", "MySQL")
                            .withDetail("responseTimeMs", responseTime)
                            .withDetail("status", "very slow response")
                            .withDetail("poolInfo", poolInfo)
                            .build();
                }
            }
            
        } catch (SQLException e) {
            log.error("Database health check failed: {}", e.getMessage(), e);
            return Health.down()
                    .withDetail("error", e.getClass().getName())
                    .withDetail("message", e.getMessage())
                    .withDetail("sqlState", e.getSQLState())
                    .build();
        } catch (Exception e) {
            log.error("Database health check failed unexpectedly: {}", e.getMessage(), e);
            return Health.down()
                    .withDetail("error", e.getClass().getName())
                    .withDetail("message", e.getMessage())
                    .build();
        }
    }
    
    /**
     * Obtiene información del pool de conexiones HikariCP.
     * Si no está disponible, retorna un mensaje indicativo.
     */
    private String getPoolInfo() {
        try {
            // Intentar obtener info de HikariCP si está disponible
            if (dataSource.getClass().getName().contains("HikariDataSource")) {
                // HikariCP expone métricas via JMX, aquí solo mostramos el tipo
                return "HikariCP Pool (details available via JMX)";
            }
            return "Connection pool active";
        } catch (Exception e) {
            return "Pool info not available";
        }
    }
}


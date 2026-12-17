package com.vinda.vinda.config;

import org.junit.jupiter.api.Test;

import java.io.InputStream;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Verifica que application-prod.properties tiene el pool default correcto (Q12-2026-05-11).
 *
 * Esto es un test de configuración — no levanta Spring, solo parsea el properties file
 * para detectar regresiones en el valor default del pool.
 */
class HikariPoolSizeTest {

    @Test
    void prodPropertiesPoolSizeDefaultShouldBe50() throws Exception {
        Properties props = new Properties();
        try (InputStream is = getClass().getClassLoader()
                .getResourceAsStream("application-prod.properties")) {
            assertThat(is)
                    .as("application-prod.properties debe estar en src/main/resources")
                    .isNotNull();
            props.load(is);
        }

        // La key usa sintaxis Spring ${DB_POOL_MAX_SIZE:50}
        String raw = props.getProperty("spring.datasource.hikari.maximum-pool-size");
        assertThat(raw)
                .as("Propiedad maximum-pool-size debe existir en application-prod.properties")
                .isNotNull();

        // El default entre los dos puntos debe ser 50 (Q12 voto A)
        assertThat(raw)
                .as("Default Hikari pool size debe ser 50 (Q12-2026-05-11)")
                .contains(":50}");
    }
}

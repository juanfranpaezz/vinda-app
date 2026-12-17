package com.vinda.vinda.config;

import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/**
 * Validador de configuración que verifica variables de entorno críticas
 * al inicio de la aplicación.
 * 
 * Si alguna variable crítica falta o es inválida, la aplicación NO iniciará.
 * Esto previene despliegues problemáticos en producción.
 * 
 * @author VINDA Team
 */
@Slf4j
@Configuration
@Profile("!test") // No ejecutar en tests
public class ConfigurationValidator {

    @Value("${spring.datasource.url:MISSING}")
    private String datasourceUrl;

    @Value("${spring.datasource.username:MISSING}")
    private String datasourceUsername;

    @Value("${spring.datasource.password:MISSING}")
    private String datasourcePassword;

    @Value("${jwt.secret:MISSING}")
    private String jwtSecret;

    @Value("${jwt.expiration:86400000}")
    private Long jwtExpiration;

    @Value("${jwt.refresh-expiration:604800000}")
    private Long jwtRefreshExpiration;

    @Value("${spring.profiles.active:default}")
    private String activeProfile;
    
    @Value("${spring.mail.username:MISSING}")
    private String mailUsername;
    
    @Value("${spring.mail.password:MISSING}")
    private String mailPassword;
    
    @Value("${cors.allowed-origins:MISSING}")
    private String corsAllowedOrigins;

    @Value("${vinda.encryption.key:MISSING}")
    private String encryptionKey;

    @Value("${mercadopago.webhook-secret:MISSING}")
    private String mpWebhookSecret;

    // W1-M-03 (2026-05-08 audit): fail-fast if auto-verify is on in prod — it bypasses
    // email verification entirely, allowing any unverified account to log in.
    @Value("${vinda.email.auto-verify.enabled:false}")
    private boolean autoVerifyEnabled;

    /**
     * Valida la configuración al inicio de la aplicación.
     * Si falta alguna configuración crítica, lanza excepción y la app no inicia.
     */
    @PostConstruct
    public void validateConfiguration() {
        log.info("=".repeat(80));
        log.info("Validando configuración crítica...");
        log.info("Perfil activo: {}", activeProfile);
        log.info("=".repeat(80));

        boolean hasErrors = false;

        // Validar datasource
        if ("MISSING".equals(datasourceUrl) || datasourceUrl.isEmpty()) {
            log.error("[ERROR] SPRING_DATASOURCE_URL no está configurado");
            hasErrors = true;
        } else {
            log.info("[OK] Datasource URL: {}", maskUrl(datasourceUrl));
        }

        if ("MISSING".equals(datasourceUsername) || datasourceUsername.isEmpty()) {
            log.error("[ERROR] SPRING_DATASOURCE_USERNAME no está configurado");
            hasErrors = true;
        } else {
            log.info("[OK] Datasource Username: {}", maskSensitive(datasourceUsername));
        }

        if ("MISSING".equals(datasourcePassword) || datasourcePassword.isEmpty()) {
            // En dev puede ser vacío, pero advertir
            if ("prod".equals(activeProfile)) {
                log.error("[ERROR] SPRING_DATASOURCE_PASSWORD no está configurado (CRITICO en producción)");
                hasErrors = true;
            } else {
                log.warn("[WARN] SPRING_DATASOURCE_PASSWORD vacío (OK en desarrollo, CRITICO en producción)");
            }
        } else {
            log.info("[OK] Datasource Password: ********");
        }

        // Validar JWT
        // SECURITY NOTE: Empty or short JWT_SECRET causes hasErrors=true and prevents startup.
        // This covers the "jwt.secret=" empty default in application.properties — if a developer
        // forgets to set it, the app will refuse to start rather than run with an insecure secret.
        if ("MISSING".equals(jwtSecret) || jwtSecret.isEmpty()) {
            log.error("[ERROR] JWT_SECRET no está configurado");
            hasErrors = true;
        } else if (jwtSecret.length() < 32) {
            log.error("[ERROR] JWT_SECRET demasiado corto: {} caracteres (mínimo 32)", jwtSecret.length());
            hasErrors = true;
        } else {
            log.info("[OK] JWT Secret configurado ({} caracteres)", jwtSecret.length());
        }

        if (jwtExpiration == null || jwtExpiration <= 0) {
            log.error("[ERROR] JWT_EXPIRATION inválido: {}", jwtExpiration);
            hasErrors = true;
        } else {
            long hours = jwtExpiration / 3600000;
            log.info("[OK] JWT Expiration: {} ms ({} horas)", jwtExpiration, hours);
        }

        if (jwtRefreshExpiration == null || jwtRefreshExpiration <= 0) {
            log.error("[ERROR] JWT_REFRESH_EXPIRATION inválido: {}", jwtRefreshExpiration);
            hasErrors = true;
        } else {
            long days = jwtRefreshExpiration / 86400000;
            log.info("[OK] JWT Refresh Expiration: {} ms ({} días)", jwtRefreshExpiration, days);
        }

        // Validar MAIL (opcional pero advertir)
        if ("MISSING".equals(mailUsername) || mailUsername.isEmpty()) {
            log.warn("[WARN] MAIL_USERNAME no está configurado (notificaciones por email deshabilitadas)");
        } else {
            log.info("[OK] Mail Username: {}", maskSensitive(mailUsername));
        }

        if ("MISSING".equals(mailPassword) || mailPassword.isEmpty()) {
            log.warn("[WARN] MAIL_PASSWORD no está configurado (notificaciones por email deshabilitadas)");
        } else {
            log.info("[OK] Mail Password: ********");
        }

        // Validar CORS
        if ("MISSING".equals(corsAllowedOrigins) || corsAllowedOrigins.isEmpty()) {
            log.warn("[WARN] CORS_ALLOWED_ORIGINS no está configurado (usando defaults)");
        } else {
            log.info("[OK] CORS Allowed Origins: {}", corsAllowedOrigins);
        }

        // Validaciones específicas por perfil
        if ("prod".equals(activeProfile)) {
            validateProductionConfiguration();
        }

        log.info("=".repeat(80));

        if (hasErrors) {
            log.error("[ERROR] CONFIGURACION INVALIDA - La aplicación NO iniciará");
            log.error("Por favor, configura las variables de entorno requeridas.");
            log.error("Ver: backend/CONFIGURATION_SECURITY_GUIDE.md");
            log.info("=".repeat(80));
            throw new IllegalStateException(
                    "Configuración inválida. Verifica los logs y configura las variables de entorno requeridas.");
        }

        log.info("[OK] Configuración validada correctamente");
        log.info("=".repeat(80));
    }

    /**
     * Validaciones adicionales para producción.
     */
    private void validateProductionConfiguration() {
        log.info("Validaciones adicionales para PRODUCCIÓN:");

        // Advertir si usa valores por defecto peligrosos
        if (datasourceUrl.contains("localhost")) {
            log.warn("[WARN] Datasource apunta a localhost en PRODUCCION (posible error de configuración)");
        }

        if (jwtSecret.contains("dev") || jwtSecret.contains("test")) {
            log.error("[ERROR] JWT Secret parece ser de desarrollo/testing en PRODUCCION");
            throw new IllegalStateException("JWT Secret de desarrollo usado en producción");
        }

        // Mail: warn si no está configurado (no fatal — permite Docker local sin SMTP)
        if ("MISSING".equals(mailUsername) || mailUsername.isEmpty()) {
            log.warn("[WARN] MAIL_USERNAME no configurado — notificaciones por email deshabilitadas");
        }

        if ("MISSING".equals(mailPassword) || mailPassword.isEmpty()) {
            log.warn("[WARN] MAIL_PASSWORD no configurado — notificaciones por email deshabilitadas");
        }

        // Validar CORS en producción
        if ("MISSING".equals(corsAllowedOrigins) || corsAllowedOrigins.isEmpty()) {
            log.error("[ERROR] CORS_ALLOWED_ORIGINS es OBLIGATORIO en producción");
            throw new IllegalStateException("CORS_ALLOWED_ORIGINS no configurado en producción");
        }

        if (corsAllowedOrigins.contains("localhost")) {
            log.warn("[WARN] CORS permite localhost en PRODUCCION (posible error de configuración)");
        }

        if (corsAllowedOrigins.contains("*")) {
            log.error("[ERROR] CORS permite wildcard (*) en PRODUCCION - RIESGO DE SEGURIDAD");
            throw new IllegalStateException("CORS wildcard no permitido en producción");
        }

        // Validar ENCRYPTION_KEY en producción
        if ("MISSING".equals(encryptionKey) || encryptionKey.isEmpty()) {
            log.error("[ERROR] ENCRYPTION_KEY (vinda.encryption.key) no está configurado en PRODUCCION");
            throw new IllegalStateException("ENCRYPTION_KEY no configurado en producción");
        } else {
            log.info("[OK] Encryption Key: configurada ({} caracteres en Base64)", encryptionKey.length());
        }

        // Validar MP_WEBHOOK_SECRET en producción
        if ("MISSING".equals(mpWebhookSecret) || mpWebhookSecret.isEmpty()) {
            log.error("[ERROR] MP_WEBHOOK_SECRET (mercadopago.webhook-secret) no está configurado en PRODUCCION");
            throw new IllegalStateException("MP_WEBHOOK_SECRET no configurado en producción");
        } else {
            log.info("[OK] MP Webhook Secret: configurado");
        }

        // W1-M-03 (2026-05-08 audit): fail-fast if auto-verify is enabled in prod.
        // vinda.email.auto-verify.enabled=true bypasses email verification — must never run in prod.
        if (autoVerifyEnabled) {
            log.error("[ERROR] vinda.email.auto-verify.enabled=true en PRODUCCION — " +
                    "esto bypasea la verificación de email. Deshabilitalo antes de deployar.");
            throw new IllegalStateException(
                    "vinda.email.auto-verify.enabled=true no está permitido en producción");
        }

        // Verificar que ddl-auto no sea create-drop o update en prod
        log.info("[WARN] Asegurate de que spring.jpa.hibernate.ddl-auto=none en producción (Flyway maneja migraciones)");
    }

    /**
     * Enmascara la URL para logging seguro.
     */
    private String maskUrl(String url) {
        if (url.contains("password=")) {
            return url.replaceAll("password=[^&]*", "password=********");
        }
        return url;
    }

    /**
     * Enmascara valores sensibles para logging seguro.
     */
    private String maskSensitive(String value) {
        if (value == null || value.length() <= 3) {
            return "***";
        }
        return value.substring(0, 3) + "***";
    }
}


package com.vinda.vinda.config;

import com.vinda.vinda.multitenancy.TenantInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final TenantInterceptor tenantInterceptor;

    @Value("${vinda.uploads.path:uploads}")
    private String uploadsPath;

    /**
     * Serves uploaded files from the local uploads directory at /uploads/** URL path.
     * This allows company logos and cover images to be accessed publicly without authentication.
     */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        String absoluteUploadsPath = java.nio.file.Paths.get(uploadsPath).toAbsolutePath().normalize().toString();
        registry.addResourceHandler("/uploads/**")
                .addResourceLocations("file:" + absoluteUploadsPath + "/");
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(tenantInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(
                        "/api/auth/**",
                        "/api/public/**",
                        "/api/search/**",
                        "/api/professionals/**",
                        "/api/branches/**",
                        "/api/availability/**",
                        "/api/ratings/**",
                        // Device tokens are user-scoped (no companyId) — exclude from tenant interceptor
                        "/api/device-tokens/**",
                        "/api/notifications/**"
                );
    }

    /**
     * RestTemplate general con timeouts cortos para fallbacks externos (Nager.Date API, etc.).
     * No usar para llamadas internas entre microservicios ni para PayPal.
     */
    @Bean
    public RestTemplate restTemplate(RestTemplateBuilder builder) {
        return builder
                .connectTimeout(Duration.ofSeconds(3))
                .readTimeout(Duration.ofSeconds(5))
                .build();
    }

    /**
     * RestTemplate dedicado para llamadas a PayPal REST API.
     *
     * R-46 (timeout discovery 2026-05-14): el RestTemplate general tiene readTimeout=5s,
     * pero la primera llamada a PayPal /v1/oauth2/token desde servidor frío requiere:
     *   - resolución DNS del host PayPal
     *   - TCP handshake
     *   - TLS handshake (hasta ~400ms solo)
     *   - request/response HTTP
     * En total puede superar 5s en primera llamada → ResourceAccessException → "primera
     * conexión siempre falla, la segunda OK" (la segunda usa keep-alive + DNS cacheado).
     *
     * Fix: timeout 15s específico para PayPal. connectTimeout se mantiene corto (5s)
     * porque si no hay conexión en 5s el host paypal no está disponible, no es lentitud TLS.
     * readTimeout 15s cubre el handshake TLS frío + latencia de red normal PayPal.
     *
     * Bean qualifier: @Qualifier("paypalRestTemplate") en PaypalApiClient para inyectar este.
     * El bean "restTemplate" general queda sin cambios (otros servicios lo usan).
     */
    @Bean("paypalRestTemplate")
    public RestTemplate paypalRestTemplate(RestTemplateBuilder builder) {
        return builder
                .connectTimeout(Duration.ofSeconds(5))
                .readTimeout(Duration.ofSeconds(15))
                .build();
    }

}


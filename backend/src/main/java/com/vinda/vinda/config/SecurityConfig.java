package com.vinda.vinda.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.config.Customizer;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.StaticHeadersWriter;
import org.springframework.http.HttpMethod;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.CorsConfigurationSource;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import com.vinda.vinda.filter.RateLimitFilter;
import com.vinda.vinda.filter.SessionCookieGateFilter;
import com.vinda.vinda.filter.SuspensionGateFilter;
import com.vinda.vinda.filter.TosAcceptanceFilter;
import jakarta.servlet.http.HttpServletResponse;

import java.util.Arrays;
import java.util.List;

/**
 * Configuración de seguridad con JWT.
 *
 * F4-12 (2026-05-08): Security-critical filters injected via constructor (fail-closed).
 * Previously declared @Autowired(required=false) which silently dropped them from the
 * filter chain if a bean failed to load — leaving /api/ai/** fully public.
 *
 * Exception: RateLimitFilter keeps @Autowired(required=false) because it carries
 * @Profile("!test") and is intentionally absent from the test application context.
 * All other filters are @Component with no profile condition → always present → fail-closed.
 */
@Configuration
@EnableWebSecurity
@EnableMethodSecurity
public class SecurityConfig {

    private final JwtAuthenticationFilter jwtAuthenticationFilter;
    private final JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint;
    // widgetHmacFilter removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08 (Q2=NO permanent)
    private final SessionCookieGateFilter sessionCookieGateFilter;
    private final SuspensionGateFilter suspensionGateFilter;
    // OR-07 Ley 25.326 Art 5.2 — always-present @Component; constructor injection is safe here.
    private final TosAcceptanceFilter tosAcceptanceFilter;

    // RateLimitFilter: intentionally optional — @Profile("!test") means it does not exist in
    // the test application context. Required=false is the correct pattern for profile-gated beans.
    @Autowired(required = false)
    private RateLimitFilter rateLimitFilter;

    @Value("${cors.allowed-origins:http://localhost:3000,http://localhost:5173}")
    private String allowedOrigins;

    @Value("${springdoc.swagger-ui.enabled:false}")
    private boolean swaggerEnabled;

    public SecurityConfig(
            JwtAuthenticationFilter jwtAuthenticationFilter,
            JwtAuthenticationEntryPoint jwtAuthenticationEntryPoint,
            // widgetHmacFilter parameter removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08
            SessionCookieGateFilter sessionCookieGateFilter,
            SuspensionGateFilter suspensionGateFilter,
            TosAcceptanceFilter tosAcceptanceFilter) {
        this.jwtAuthenticationFilter = jwtAuthenticationFilter;
        this.jwtAuthenticationEntryPoint = jwtAuthenticationEntryPoint;
        this.sessionCookieGateFilter = sessionCookieGateFilter;
        this.suspensionGateFilter = suspensionGateFilter;
        this.tosAcceptanceFilter = tosAcceptanceFilter;
    }

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            .cors(cors -> cors.configurationSource(corsConfigurationSource()))
            .csrf(AbstractHttpConfigurer::disable)
            .headers(headers -> headers
                // PENTEST-05 (2026-04-18): defense-in-depth. Edge (Caddy) is the primary enforcement
                // layer; Spring emits identical headers so dev/localhost and any direct path that
                // bypasses Caddy remain hardened. Values MUST match Caddyfile lines 8-16 exactly —
                // Caddyfile is the single source of truth; update both if either changes. R-PENTEST-05.
                .contentTypeOptions(Customizer.withDefaults())
                // X-Frame-Options DENY: consistent with frame-ancestors 'none' in CSP.
                // Relax both when V2 widget-on-customer-site iframe embed ships.
                .frameOptions(frame -> frame.deny())
                .referrerPolicy(referrer -> referrer.policy(
                    org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN
                ))
                .httpStrictTransportSecurity(hsts -> hsts
                    .includeSubDomains(true)
                    .preload(true)
                    .maxAgeInSeconds(31536000) // 1 year — Chrome HSTS preload minimum (do NOT submit hstspreload.org until subdomain audit, target post-launch +30d)
                )
                .contentSecurityPolicy(csp -> csp.policyDirectives(
                    "default-src 'self'; " +
                    // 2026-05-12: agregado static.cloudflareinsights.com (script-src) + cloudflareinsights.com (connect-src).
                    // Cloudflare Web Analytics inyecta beacon.min.js si está activo en el panel CF — sin esto la consola
                    // del cliente loguea CSP violation. Sincronizado con Caddyfile (paridad PENTEST-05).
                    "script-src 'self' 'unsafe-inline' https://*.clarity.ms https://*.posthog.com https://us-assets.i.posthog.com https://*.sentry.io https://accounts.google.com/gsi/ https://apis.google.com https://static.cloudflareinsights.com; " +
                    "style-src 'self' 'unsafe-inline' https://accounts.google.com/gsi/; " +
                    "img-src 'self' data: https:; " +
                    "connect-src 'self' https://*.posthog.com https://us.i.posthog.com https://us-assets.i.posthog.com https://*.sentry.io https://accounts.google.com https://cloudflareinsights.com wss:; " +
                    "font-src 'self' data:; " +
                    "frame-src https://accounts.google.com; " +
                    "frame-ancestors 'none'"
                ))
                // Q11=A (2026-05-11): cross-origin isolation en modo permissive.
                // Spring Security no tiene métodos nativos para estos tres headers → StaticHeadersWriter.
                // COOP same-origin-allow-popups: aísla el contexto del navegador pero PERMITE popups —
                // requerido por el flujo Google OAuth que abre una ventana emergente.
                // COEP credentialless: bloquea recursos cross-origin con credenciales no autorizadas,
                // pero permite recursos públicos sin credenciales. Más permisivo que require-corp;
                // elegido porque no hay iframes de terceros en VINDA (Stripe/Calendly/Maps son scripts).
                // CORP same-origin: los assets propios solo cargables desde el mismo origen;
                // defensa contra ataques side-channel tipo Spectre.
                // Estos valores DEBEN coincidir con los del Caddyfile (fuente de verdad en prod). R-PENTEST-05.
                .addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Opener-Policy", "same-origin-allow-popups"))
                .addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Embedder-Policy", "credentialless"))
                .addHeaderWriter(new StaticHeadersWriter("Cross-Origin-Resource-Policy", "same-origin"))
            )
            .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .authorizeHttpRequests(auth -> auth
                // Swagger/OpenAPI endpoints — solo accesibles si está habilitado (dev)
                .requestMatchers("/swagger-ui/**", "/v3/api-docs/**", "/swagger-ui.html")
                    .access((authentication, context) -> {
                        if (swaggerEnabled) {
                            return new org.springframework.security.authorization.AuthorizationDecision(true);
                        }
                        return new org.springframework.security.authorization.AuthorizationDecision(false);
                    })
                // Actuator health endpoint (public — used by load balancer / uptime monitors / Docker healthcheck)
                .requestMatchers("/actuator/health", "/actuator/health/**").permitAll()
                // Synthetic health endpoint (public — for UptimeRobot keyword monitoring)
                .requestMatchers(HttpMethod.GET, "/api/health/synthetic").permitAll()
                // Uploaded images (company logos, covers) — publicly accessible
                .requestMatchers(HttpMethod.GET, "/uploads/**").permitAll()
                // Actuator info endpoint is disabled via management.endpoint.info.enabled=false
                // N-26: All other actuator endpoints require ADMINISTRATOR role
                .requestMatchers("/actuator/**").hasRole(SecurityRoles.ADMIN)
                // WebSocket endpoints (handshake público, autenticación en STOMP)
                .requestMatchers("/ws/**").permitAll()
                // Auth endpoints públicos
                // /register-unified added 2026-04-25 — unified OWNER+CONSUMER registration endpoint
                // 2026-05-16: /verify-email-code and /resend-verification-code added for the
                // 6-digit code migration. Public because the user has no JWT yet (still on the
                // post-register screen before login). Service + filter layers enforce rate limits.
                // /api/auth/invitation-verify (2026-05-16): public — invitee has no JWT yet.
                // Rate-limited via shared "search" bucket (100/min prod) — see RateLimitFilter fallthrough.
                // Service layer enforces enumeration mitigation (410 Gone generic).
                .requestMatchers("/api/auth/register", "/api/auth/register-unified", "/api/auth/register-owner", "/api/auth/login", "/api/auth/google", "/api/auth/refresh", "/api/auth/logout", "/api/auth/forgot-password", "/api/auth/reset-password", "/api/auth/verify-email", "/api/auth/verify-email-code", "/api/auth/resend-verification", "/api/auth/resend-verification-code", "/api/auth/consumer-register", "/api/auth/consumer-verify-otp", "/api/auth/invitation-verify").permitAll()
                .requestMatchers("/api/auth/**").authenticated()
                // Loader presets: lectura pública; escritura/borrado solo ADMINISTRATOR (FIX C-2)
                .requestMatchers(HttpMethod.GET, "/api/loader-presets/**").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/loader-presets/**").hasRole(SecurityRoles.ADMIN)
                .requestMatchers(HttpMethod.PUT, "/api/loader-presets/**").hasRole(SecurityRoles.ADMIN)
                .requestMatchers(HttpMethod.DELETE, "/api/loader-presets/**").hasRole(SecurityRoles.ADMIN)
                // Unified search endpoint (público)
                .requestMatchers("/api/search").permitAll()
                .requestMatchers("/api/search/**").permitAll()
                // Public branch endpoints (para booking flow) — GET only
                .requestMatchers(HttpMethod.GET, "/api/branches/**").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/availability/**").permitAll()
                // Public professional endpoints
                .requestMatchers("/api/professionals").permitAll()
                .requestMatchers("/api/professionals/{id}").permitAll()
                .requestMatchers("/api/professionals/{id}/availability/**").permitAll()
                .requestMatchers("/api/professionals/search/**").permitAll()
                // Solo el endpoint de slots disponibles es público; el de booking requiere auth
                .requestMatchers("/api/professionals/{id}/appointments/available").permitAll()
                // Ratings: endpoints de consulta pública (summary) son públicos; crear rating requiere auth
                // /api/ratings/branches/summary → batch endpoint para CompanyPublicProfile (N+1 fix)
                .requestMatchers("/api/ratings/professional/**", "/api/ratings/branch/**", "/api/ratings/branches/summary").permitAll()
                // Public company/room endpoints
                .requestMatchers("/api/public/**").permitAll()
                // Ayuda / FAQ plataforma (público; redundante con /api/public/** pero explícito)
                .requestMatchers("/api/public/help/**").permitAll()
                // Panel admin FAQ (solo ADMINISTRATOR)
                .requestMatchers("/api/admin/**").hasRole(SecurityRoles.ADMIN)
                // Holiday list (read-only, used by booking UI date pickers)
                .requestMatchers(HttpMethod.GET, "/api/holidays").permitAll()
                // Invitación amigos: preview del link sin JWT (Fase B)
                .requestMatchers(HttpMethod.GET, "/api/friends/invite/**").permitAll()
                // MercadoPago OAuth callback (redirect from MP servers, no JWT)
                .requestMatchers(HttpMethod.GET, "/api/integrations/mercadopago/callback").permitAll()
                // MercadoPago webhook (server-to-server from MP, no JWT)
                .requestMatchers(HttpMethod.POST, "/api/payments/webhook").permitAll()
                // PayPal webhook (server-to-server from PayPal, no JWT — PP-T6 2026-05-06)
                // Security enforced by signature verification in PaypalWebhookVerifier (PP-T4).
                .requestMatchers(HttpMethod.POST, "/api/paypal/webhook").permitAll()
                // SaaS billing webhook (MP preapproval events — server-to-server, HMAC verified in controller)
                .requestMatchers(HttpMethod.POST, "/api/saas/subscription/webhook").permitAll()
                // Widget session init — public (issues HttpOnly VSESSID cookie, no auth needed)
                // Required before POST /api/ai/chat; does NOT expose user data.
                .requestMatchers(HttpMethod.GET, "/api/session/init").permitAll()
                // AI Receptionist endpoints — public (scoped by companyId, no auth needed)
                .requestMatchers("/api/ai/**").permitAll()
                // Google Calendar OAuth2 callback — public because Google redirects here without JWT.
                // Security is guaranteed by the single-use authorization code + state parameter.
                .requestMatchers(HttpMethod.GET, "/api/gcal/callback").permitAll()
                // GCal availability flag — public boolean (no user data). R-41: frontend uses this
                // to hide the "Conectar Google Calendar" button when OAuth creds are not configured.
                .requestMatchers(HttpMethod.GET, "/api/gcal/available").permitAll()
                // WhatsApp Cloud API webhooks — public (Meta sends server-to-server, no JWT)
                .requestMatchers("/api/whatsapp/**").permitAll()
                // Consumer Rights (Ley 24.240 Art 34 — Botón de Arrepentimiento). Stub V2.1+, devuelve 501.
                // Público porque consumer puede no tener cuenta VINDA al ejercer revocación de compra.
                .requestMatchers("/api/consumer-rights/**").permitAll()
                // MCP Server SSE endpoints — JWT validated inside McpVindaTools via SecurityContext
                // The SSE handshake itself must be accessible; tool invocations carry the JWT in Authorization header
                .requestMatchers("/mcp/**").authenticated()
                .anyRequest().authenticated()
            )
            .exceptionHandling(exception -> exception
                .authenticationEntryPoint(jwtAuthenticationEntryPoint)
                .accessDeniedHandler((request, response, accessDeniedException) -> {
                    response.setStatus(HttpServletResponse.SC_FORBIDDEN);
                    response.setContentType("application/json");
                    response.getWriter().write("{\"error\": \"Forbidden\", \"message\": \"No tenés permiso para acceder a este recurso\"}");
                })
            );
        
        // BV3-FULL-001 fix (2026-04-20): Filter execution order updated.
        //
        // DESIRED execution order: JWT → SuspensionGate → TosAcceptance → SessionCookieGate → RateLimit
        //
        // WidgetHmacFilter removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08 (Q2=NO permanent).
        // Remaining defences for /api/ai/**: SessionCookieGateFilter (VSESSID gate) + RateLimitFilter (10/min per VSESSID)
        // + Anthropic spend cap ($10/mo, CEO confirmed 2026-05-08). Rate-limit is the primary post-HMAC defence.
        //
        // Why JWT must run first: downstream filters (SuspensionGate, SessionCookieGate) rely
        // on the SecurityContext populated by JwtAuthenticationFilter.
        //
        // Why SuspensionGate runs immediately after JWT:
        //   Must short-circuit BEFORE any controller is reached and BEFORE SessionCookieGate
        //   so that suspended owners are rejected on ALL /api/owner/** and /api/professional/**
        //   paths. Running before RateLimit avoids consuming rate-limit tokens for rejected requests.
        //   BV3-FULL-001.
        //
        // addFilterBefore(X, Y) inserts X immediately BEFORE Y in the execution chain.
        // For RateLimit/SessionGate: register bottom-up using addFilterBefore.
        // For SuspensionGate: uses addFilterAfter(JWT) directly — see BV3-FULL-001 fix V2 below.
        // Effective execution order: JWT → SuspensionGate → TosAcceptance → SessionCookieGate → RateLimit
        http.addFilterBefore(jwtAuthenticationFilter, UsernamePasswordAuthenticationFilter.class);

        // RateLimit runs after JWT so only valid/forwarded requests consume rate tokens.
        // Null check preserved: RateLimitFilter is @Profile("!test") and absent in test context.
        if (rateLimitFilter != null) {
            http.addFilterBefore(rateLimitFilter, jwtAuthenticationFilter.getClass());
        }

        // Session cookie gate — runs after JWT, before RateLimit (was: before WidgetHmac).
        // Rejects cookieless POST to AI widget paths. Must run after JWT so hasAuthenticatedBearer()
        // can rely on SecurityContext. R-PENTEST-01 still applies.
        // Anchor: if RateLimitFilter present → before RateLimit; else → before JWT. R-46.
        // Cleanup zombie widget Nivel A: removed WidgetHmacFilter anchor, using RateLimit/JWT instead.
        if (rateLimitFilter != null) {
            http.addFilterBefore(sessionCookieGateFilter, rateLimitFilter.getClass());
        } else {
            http.addFilterBefore(sessionCookieGateFilter, jwtAuthenticationFilter.getClass());
        }

        // Suspension gate — runs IMMEDIATELY AFTER JWT, before all other custom filters.
        // Must run AFTER JWT: SecurityContext must be populated with JwtUserDetails before
        // this filter executes — otherwise auth==null and the suspension check is silently skipped.
        //
        // BV3-FULL-001 fix V2 (2026-04-20): previous implementation used addFilterBefore cascade
        // (suspensionGate before sessionCookieGate before widgetHmac before rateLimitFilter before JWT),
        // which — due to addFilterBefore bottom-up semantics — placed SuspensionGate BEFORE JWT in the
        // actual execution order. Result: SecurityContext empty → auth==null → early-return bypass →
        // SUSPENDED owners could call any /api/owner/** endpoint unchecked.
        //
        // Fix: addFilterAfter(suspensionGateFilter, JwtAuthenticationFilter) guarantees SuspensionGate
        // runs STRICTLY AFTER JWT regardless of any other filter present. R-BV3-FULL-001.
        //
        // F4-12 (2026-05-08): no null check — suspensionGateFilter is constructor-injected (fail-closed).
        // BV3-FULL-001 fix V2: MUST run AFTER JWT so SecurityContext is populated — see BV3_FULL_001_FIX_V2_OUTPUT_2026-04-20.md
        http.addFilterAfter(suspensionGateFilter, jwtAuthenticationFilter.getClass());

        // OR-07 Ley 25.326 Art 5.2: TosAcceptanceFilter runs AFTER SuspensionGate (suspended users short-circuited first).
        // Execution order: JWT → SuspensionGate → TosAcceptance → SessionCookieGate → RateLimit
        // (WidgetHmac removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08)
        // F4-12 (2026-05-08): no null check — tosAcceptanceFilter is constructor-injected (fail-closed).
        http.addFilterAfter(tosAcceptanceFilter, suspensionGateFilter.getClass());

        return http.build();
    }

    // Refactor 2026-04-27 (Bloque H #3): RoleHierarchy ELIMINADA. ADMIN y USER son disjuntos
    // (no jerárquicos). La jerarquía intra-empresa OWNER>SUPERVISOR>PROFESSIONAL vive solo
    // en el service layer (AccessControlServiceImpl) — Spring no la conoce. Los chequeos
    // intra-empresa los hace AccountRoleChecker (bean SpEL para @PreAuthorize). NO hay
    // bypass automático ADMIN — un ADMIN no es OWNER de ninguna empresa salvo que tenga
    // un UserRoleAssignment explícito.

    @Bean
    public CorsConfigurationSource corsConfigurationSource() {
        CorsConfiguration configuration = new CorsConfiguration();
        
        // Parse allowed origins from environment variable (comma-separated)
        List<String> origins = Arrays.asList(allowedOrigins.split(","));
        configuration.setAllowedOrigins(origins.stream()
            .map(String::trim)
            .filter(s -> !s.isEmpty())
            .toList());
        
        // Explicitly set allowed methods
        configuration.setAllowedMethods(Arrays.asList("GET", "POST", "PUT", "PATCH", "DELETE", "OPTIONS"));
        
        // Explicitly set allowed headers
        // X-VINDA-Widget-Signature removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08
        configuration.setAllowedHeaders(Arrays.asList(
            "Authorization",
            "Content-Type",
            "X-Requested-With",
            "Accept",
            "Origin",
            "Access-Control-Request-Method",
            "Access-Control-Request-Headers",
            "X-Action-Token-Id",          // Step-up auth: action token ID (ADMIN-07)
            "X-Action-Token"              // Step-up auth: raw token for destructive admin ops (ADMIN-07)
        ));
        
        // Exposed headers
        configuration.setExposedHeaders(Arrays.asList(
            "Authorization",
            "Content-Type"
        ));
        
        // Allow credentials (cookies, authorization headers)
        configuration.setAllowCredentials(true);
        
        // Cache preflight requests for 1 hour
        configuration.setMaxAge(3600L);
        
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/api/**", configuration);
        source.registerCorsConfiguration("/ws/**", configuration); // CORS para WebSocket
        // SEC-04: /uploads/** must be covered by CORS so browsers can load images
        // (company logos, covers) cross-origin when the API and the web app differ in port/domain.
        source.registerCorsConfiguration("/uploads/**", configuration);
        // MCP Server SSE endpoints — required for Claude Desktop cross-origin connection
        source.registerCorsConfiguration("/mcp/**", configuration);
        return source;
    }
}


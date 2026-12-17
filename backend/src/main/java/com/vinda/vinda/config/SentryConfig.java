package com.vinda.vinda.config;

import com.vinda.vinda.model.dto.security.CompanyRoleEntry;
import io.sentry.Sentry;
import io.sentry.protocol.User;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.lang.NonNull;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Sentry user/tenant context wiring for VINDA backend.
 *
 * <p>R6-B Sentry implementation (2026-05-30): the Sentry Spring Boot starter is already
 * configured via {@code application.properties} (DSN, sample rate, send-default-pii=false).
 * The starter auto-instruments Spring MVC controllers + scheduler. What it does NOT do
 * out of the box is tag each event with the multi-tenant context (R-04 invariant): which
 * {@code userId} and which {@code companyId} triggered the error.
 *
 * <p>This filter runs AFTER {@link JwtAuthenticationFilter} (which populates
 * {@link SecurityContextHolder} with the authenticated principal) and BEFORE the rest of
 * the chain reaches the controller. For every request that has an authenticated user, it
 * configures the Sentry scope so any {@code Sentry.captureException} / {@code captureMessage}
 * (including auto-captured uncaught exceptions and {@code @Scheduled} task errors) carries
 * {@code user.id} + {@code tag:companyId} + {@code tag:companyCount} + {@code tag:role}.
 *
 * <p>Privacy: {@code sentry.send-default-pii=false} is set globally, so we explicitly only
 * forward {@code userId} (numeric, non-identifying without DB lookup). We do NOT set email,
 * username, or IP on the Sentry User object. This is intentional — VINDA's PII surface is
 * already widened enough by Sentry's automatic breadcrumb capture; adding email here would
 * cross-border-transfer it to US servers unnecessarily.
 *
 * <p>Why a filter, not a {@code HandlerInterceptor}: interceptors don't run for
 * {@code @Scheduled} tasks, async jobs, or WebSocket handlers — but the Sentry SDK uses
 * a per-thread scope (HubScopesAdapter). A request-scoped filter is sufficient for HTTP
 * traffic; scheduler errors are tagged ad-hoc by each scheduler that wants context.
 *
 * @see io.sentry.spring.jakarta.boot.SentryAutoConfiguration
 * @see JwtAuthenticationFilter
 */
@Slf4j
@Component
// Order must be AFTER JwtAuthenticationFilter so SecurityContextHolder is populated.
// JwtAuthenticationFilter has no explicit @Order, so it defaults to LOWEST_PRECEDENCE;
// we use LOWEST_PRECEDENCE - 100 to land just after auth runs but before controllers.
@Order(Ordered.LOWEST_PRECEDENCE - 100)
public class SentryConfig extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(
            @NonNull HttpServletRequest request,
            @NonNull HttpServletResponse response,
            @NonNull FilterChain filterChain
    ) throws ServletException, IOException {
        try {
            attachSentryContext();
        } catch (Exception e) {
            // Telemetry must never break the request — log + continue.
            log.debug("Failed to attach Sentry context: {}", e.getMessage());
        }

        try {
            filterChain.doFilter(request, response);
        } finally {
            // Clear the per-thread Sentry scope so the next request on this thread
            // (HTTP threads are pooled) does not inherit stale userId/companyId tags.
            // Without this, a user-A request followed by anonymous-X request on the
            // same Tomcat thread would mistakenly attribute X's events to user A.
            try {
                Sentry.configureScope(scope -> {
                    scope.setUser(null);
                    scope.removeTag("companyId");
                    scope.removeTag("companyCount");
                    scope.removeTag("role");
                });
            } catch (Exception ignore) {
                // No-op: scope teardown best-effort.
            }
        }
    }

    /**
     * Reads the current Spring Security context and, if authenticated, attaches:
     * <ul>
     *   <li>{@code Sentry.User.id} = {@code userId}</li>
     *   <li>tag {@code companyId} = first company in {@link JwtUserDetails#getCompanies()} (or "none")</li>
     *   <li>tag {@code companyCount} = number of companies the user belongs to</li>
     *   <li>tag {@code role} = {@code accountRole} (USER/ADMIN)</li>
     * </ul>
     *
     * <p>R-04 multi-tenant invariant: events MUST carry companyId so we can filter the
     * Sentry dashboard by tenant and never attribute errors cross-company. The "first
     * company" simplification holds because 99% of requests target a single companyId
     * (path-based); for the rare multi-company user, the {@code companyCount} tag flags
     * that the {@code companyId} tag is approximate. See AGENT_BRIEF_FORMAT injection
     * notes 2026-05-17 for the broader invariant.
     */
    private void attachSentryContext() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated() || "anonymousUser".equals(auth.getPrincipal())) {
            return;
        }

        Object detailsObj = auth.getDetails();
        if (!(detailsObj instanceof JwtUserDetails details)) {
            return;
        }

        Sentry.configureScope(scope -> {
            // Sentry.User: only id (numeric). Email/username intentionally omitted —
            // send-default-pii=false globally + we don't want to ship CEO/client emails
            // to US-hosted Sentry servers (Ley 25.326 cross-border).
            User user = new User();
            user.setId(details.getUserId() != null ? details.getUserId().toString() : null);
            scope.setUser(user);

            // accountRole = USER / ADMIN — low cardinality, safe to tag.
            if (details.getAccountRole() != null) {
                scope.setTag("role", details.getAccountRole());
            }

            // Multi-tenant tags (R-04). Default = "none" if user belongs to no company yet
            // (common in CLIENT-only flows pre-business creation, e.g. unified register).
            List<CompanyRoleEntry> companies = details.getCompanies();
            if (companies == null || companies.isEmpty()) {
                scope.setTag("companyId", "none");
                scope.setTag("companyCount", "0");
            } else {
                // First company by convention. For multi-company users (rare: owners with
                // multiple businesses), companyCount > 1 signals the tag is approximate
                // and the operator should inspect breadcrumbs to find the exact companyId
                // the request targeted (URL pattern /api/owner/companies/{id}/...).
                CompanyRoleEntry first = companies.get(0);
                scope.setTag("companyId", first.companyId() != null ? first.companyId().toString() : "none");
                scope.setTag("companyCount", String.valueOf(companies.size()));

                // For multi-company users, also expose the full list as a context (not a tag —
                // tags are indexed and high-cardinality is expensive). Contexts are free-form
                // and shown in the event detail panel.
                if (companies.size() > 1) {
                    String allIds = companies.stream()
                            .map(c -> c.companyId() != null ? c.companyId().toString() : "?")
                            .collect(Collectors.joining(","));
                    scope.setContexts("companies", allIds);
                }
            }
        });
    }
}

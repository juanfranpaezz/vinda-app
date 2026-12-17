package com.vinda.vinda.multitenancy;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Spring MVC interceptor that activates the Hibernate tenant filter
 * for requests whose URL contains a company identifier.
 *
 * Covers controllers with paths like:
 *   /api/owner/companies/{companyId}/...
 *   /api/calendar/company/{companyId}/...
 *
 * Bypasses:
 *   - Public endpoints (/api/public/**, /api/search**)
 *   - Unauthenticated requests
 *   - ADMINISTRATOR role (cross-tenant support)
 *
 * For endpoints without companyId in URL: the service/controller layer
 * should call TenantFilterManager.enableFilter() after resolving the company.
 */
@Component
@RequiredArgsConstructor
public class TenantInterceptor implements HandlerInterceptor {

    private static final Pattern OWNER_COMPANY_PATTERN =
            Pattern.compile("^/api/owner/companies/(\\d+)/");
    private static final Pattern CALENDAR_COMPANY_PATTERN =
            Pattern.compile("^/api/calendar/company/(\\d+)/");
    private static final Pattern CLIENT_COMPANY_PATTERN =
            Pattern.compile("^/api/client/companies/(\\d+)/");
    private static final Pattern EMPLOYEE_SCHEDULE_PATTERN =
            Pattern.compile("^/api/owner/employee-schedules/(\\d+)/");

    private final TenantFilterManager tenantFilterManager;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response,
                             Object handler) {
        String path = request.getRequestURI();

        if (isPublicPath(path)) {
            return true;
        }

        Long companyId = extractCompanyId(path);
        if (companyId == null) {
            return true;
        }

        if (!isAuthenticatedNonAdmin()) {
            return true;
        }

        tenantFilterManager.enableFilter(companyId);
        return true;
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response,
                                Object handler, Exception ex) {
        if (TenantContext.isSet()) {
            tenantFilterManager.disableFilter();
        }
    }

    private boolean isPublicPath(String path) {
        return path.startsWith("/api/public/")
                || path.startsWith("/api/search")
                || path.startsWith("/api/auth/")
                || path.startsWith("/api/professionals")
                || path.startsWith("/api/branches")
                || path.startsWith("/api/availability")
                || path.startsWith("/api/ratings");
    }

    private Long extractCompanyId(String path) {
        Matcher m = OWNER_COMPANY_PATTERN.matcher(path);
        if (m.find()) {
            return Long.valueOf(m.group(1));
        }
        m = CALENDAR_COMPANY_PATTERN.matcher(path);
        if (m.find()) {
            return Long.valueOf(m.group(1));
        }
        m = CLIENT_COMPANY_PATTERN.matcher(path);
        if (m.find()) {
            return Long.valueOf(m.group(1));
        }
        m = EMPLOYEE_SCHEDULE_PATTERN.matcher(path);
        if (m.find()) {
            return Long.valueOf(m.group(1));
        }
        return null;
    }

    private boolean isAuthenticatedNonAdmin() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return false;
        }
        if ("anonymousUser".equals(auth.getPrincipal())) {
            return false;
        }
        // D2-cont-2 Bloque 3 (2026-04-28): migrado ROLE_ADMINISTRATOR → ROLE_ADMIN
        // post-refactor (JwtAuthenticationFilter emite ROLE_ADMIN para AccountRole.ADMIN).
        // El chequeo viejo no detectaba ADMINs y los trataba como non-admin → aplicaba
        // tenant filter innecesariamente. Funcionalmente OK (defensivo) pero stale.
        return auth.getAuthorities().stream()
                .noneMatch(a -> "ROLE_ADMIN".equals(a.getAuthority()));
    }
}

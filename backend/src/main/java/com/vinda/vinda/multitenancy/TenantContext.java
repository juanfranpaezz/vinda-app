package com.vinda.vinda.multitenancy;

import java.util.function.Supplier;

/**
 * ThreadLocal holder for the current tenant (company) ID.
 * Used by Hibernate Filter to automatically scope queries to the active company.
 *
 * Lifecycle: set at the start of a request (by TenantInterceptor or service layer),
 * cleared at the end (by TenantInterceptor.afterCompletion).
 *
 * For scheduled jobs / async tasks: use runAsTenant() to temporarily set context.
 */
public final class TenantContext {

    private static final ThreadLocal<Long> CURRENT_TENANT = new ThreadLocal<>();

    private TenantContext() {}

    public static void setTenantId(Long tenantId) {
        CURRENT_TENANT.set(tenantId);
    }

    public static Long getTenantId() {
        return CURRENT_TENANT.get();
    }

    public static boolean isSet() {
        return CURRENT_TENANT.get() != null;
    }

    public static void clear() {
        CURRENT_TENANT.remove();
    }

    /**
     * Execute a Runnable within a specific tenant context.
     * Restores previous context (or clears) after execution.
     * Designed for scheduled jobs that iterate over companies.
     */
    public static void runAsTenant(Long tenantId, Runnable action) {
        Long previous = CURRENT_TENANT.get();
        try {
            CURRENT_TENANT.set(tenantId);
            action.run();
        } finally {
            if (previous != null) {
                CURRENT_TENANT.set(previous);
            } else {
                CURRENT_TENANT.remove();
            }
        }
    }

    /**
     * Execute a Supplier within a specific tenant context and return its result.
     */
    public static <T> T runAsTenant(Long tenantId, Supplier<T> action) {
        Long previous = CURRENT_TENANT.get();
        try {
            CURRENT_TENANT.set(tenantId);
            return action.get();
        } finally {
            if (previous != null) {
                CURRENT_TENANT.set(previous);
            } else {
                CURRENT_TENANT.remove();
            }
        }
    }
}

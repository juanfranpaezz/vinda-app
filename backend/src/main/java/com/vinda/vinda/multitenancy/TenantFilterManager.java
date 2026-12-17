package com.vinda.vinda.multitenancy;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.springframework.stereotype.Component;

/**
 * Manages Hibernate tenant filter activation on the current JPA Session.
 *
 * Enables/disables the "tenantFilter" defined via @FilterDef on entities,
 * which adds "WHERE company_id = :companyId" to all queries on tenant-scoped entities.
 *
 * Requires spring.jpa.open-in-view=true (Spring Boot default) so that the same
 * EntityManager/Session is used throughout the request lifecycle.
 */
@Component
public class TenantFilterManager {

    public static final String FILTER_NAME = "tenantFilter";
    public static final String PARAM_NAME = "companyId";

    @PersistenceContext
    private EntityManager entityManager;

    /**
     * Enable the Hibernate tenant filter for the given company.
     * Sets TenantContext and activates the SQL filter on the current Session.
     * Idempotent: safe to call multiple times with the same companyId.
     */
    public void enableFilter(Long companyId) {
        if (companyId == null) return;
        TenantContext.setTenantId(companyId);
        try {
            Session session = entityManager.unwrap(Session.class);
            session.enableFilter(FILTER_NAME)
                   .setParameter(PARAM_NAME, companyId);
        } catch (Exception e) {
            // Session may not be available yet (e.g., before first transaction).
            // TenantContext is still set — filter will be enabled on first query via lazy init.
        }
    }

    /**
     * Disable the tenant filter and clear TenantContext.
     */
    public void disableFilter() {
        TenantContext.clear();
        try {
            Session session = entityManager.unwrap(Session.class);
            session.disableFilter(FILTER_NAME);
        } catch (Exception ignored) {
            // Session may already be closed
        }
    }
}

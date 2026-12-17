package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.UserAccount;

import java.util.Map;

/**
 * Service for logging administrative actions.
 */
public interface AdminAuditLogService {

    /**
     * Records an admin action in the audit log.
     *
     * @param admin      The administrator performing the action
     * @param action     Action name (e.g. SUSPEND_COMPANY, TOGGLE_USER_ACTIVE)
     * @param targetType Type of entity targeted (COMPANY, USER, APPOINTMENT)
     * @param targetId   ID of the targeted entity
     * @param details    JSON string with before/after values or context
     * @param ipAddress  IP address of the request
     */
    void log(UserAccount admin, String action, String targetType, Long targetId,
             String details, String ipAddress);

    /**
     * Records an admin action with structured details (safe callsite for ADMIN-01).
     *
     * ADMIN-01: Separate method name (not an overload) to avoid compile-time ambiguity when
     * callers pass null or Mockito matchers (both String and Map<String,Object> would match).
     * Serializes the Map internally via ObjectMapper so callers never build raw JSON strings
     * (raw string concatenation allows JSON injection via crafted input values).
     *
     * @param admin      The administrator performing the action
     * @param action     Action name
     * @param targetType Type of entity targeted
     * @param targetId   ID of the targeted entity
     * @param details    Structured details map, serialized to JSON internally
     * @param ipAddress  IP address of the request
     */
    void logWithDetails(UserAccount admin, String action, String targetType, Long targetId,
                        Map<String, Object> details, String ipAddress);
}

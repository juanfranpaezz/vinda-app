package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.entity.AdminAuditLog;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.AdminAuditLogRepository;
import com.vinda.vinda.service.AdminAuditLogService;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class AdminAuditLogServiceImpl implements AdminAuditLogService {

    private final AdminAuditLogRepository adminAuditLogRepository;
    // ADMIN-01: ObjectMapper used exclusively by the Map overload so callers never
    // build raw JSON strings (which allow injection via crafted input values).
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void log(UserAccount admin, String action, String targetType, Long targetId,
                    String details, String ipAddress) {
        AdminAuditLog entry = AdminAuditLog.builder()
                .adminUser(admin)
                .action(action)
                .targetType(targetType)
                .targetId(targetId)
                .details(details)
                .ipAddress(ipAddress)
                .build();
        adminAuditLogRepository.save(entry);
        log.info("Admin audit: admin={} action={} targetType={} targetId={}",
                admin != null ? PiiMaskUtil.maskEmail(admin.getEmail()) : "system", action, targetType, targetId);
    }

    @Override
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void logWithDetails(UserAccount admin, String action, String targetType, Long targetId,
                               Map<String, Object> details, String ipAddress) {
        // ADMIN-01: Serialize via ObjectMapper — prevents JSON injection from caller-controlled strings.
        // Jackson escapes all special characters; callers must NOT concatenate raw strings.
        // Named logWithDetails (not an overload of log) to avoid compile-time ambiguity with null/matchers.
        String detailsJson;
        try {
            detailsJson = objectMapper.writeValueAsString(details);
        } catch (JsonProcessingException e) {
            log.error("Failed to serialize audit log details for action={} targetId={}", action, targetId, e);
            detailsJson = "{\"error\":\"serialization_failed\"}";
        }
        log(admin, action, targetType, targetId, detailsJson, ipAddress);
    }
}

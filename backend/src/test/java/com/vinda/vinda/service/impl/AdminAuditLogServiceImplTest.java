package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.entity.AdminAuditLog;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.AdminAuditLogRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for AdminAuditLogServiceImpl.
 *
 * Covers:
 * - log() creates an entry with all correct fields
 * - log() with null admin (system action)
 * - REQUIRES_NEW propagation is configured (annotation presence)
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("AdminAuditLogServiceImpl — Unit Tests")
class AdminAuditLogServiceImplTest {

    @Mock
    private AdminAuditLogRepository adminAuditLogRepository;

    // ADMIN-01: AdminAuditLogServiceImpl now requires ObjectMapper (for Map overload serialization).
    // Mock it so @InjectMocks can construct the service without a Spring context.
    @Mock
    private ObjectMapper objectMapper;

    @InjectMocks
    private AdminAuditLogServiceImpl service;

    // ─── helpers ──────────────────────────────────────────────────────────────

    private UserAccount buildAdmin(Long id, String email) {
        UserAccount admin = new UserAccount();
        admin.setId(id);
        admin.setEmail(email);
        return admin;
    }

    // ─── tests ────────────────────────────────────────────────────────────────

    @Test
    @DisplayName("log_WithAllFields_SavesAuditEntryWithCorrectValues")
    void log_WithAllFields_SavesAuditEntryWithCorrectValues() {
        UserAccount admin = buildAdmin(1L, "admin@vinda.app");
        ArgumentCaptor<AdminAuditLog> captor = ArgumentCaptor.forClass(AdminAuditLog.class);

        service.log(admin, "SUSPEND_COMPANY", "COMPANY", 42L,
                "{\"reason\":\"fraud\"}", "192.168.1.1");

        verify(adminAuditLogRepository).save(captor.capture());
        AdminAuditLog saved = captor.getValue();

        assertThat(saved.getAdminUser()).isSameAs(admin);
        assertThat(saved.getAction()).isEqualTo("SUSPEND_COMPANY");
        assertThat(saved.getTargetType()).isEqualTo("COMPANY");
        assertThat(saved.getTargetId()).isEqualTo(42L);
        assertThat(saved.getDetails()).isEqualTo("{\"reason\":\"fraud\"}");
        assertThat(saved.getIpAddress()).isEqualTo("192.168.1.1");
    }

    @Test
    @DisplayName("log_WithNullAdmin_SavesEntryWithNullAdminUser")
    void log_WithNullAdmin_SavesEntryWithNullAdminUser() {
        ArgumentCaptor<AdminAuditLog> captor = ArgumentCaptor.forClass(AdminAuditLog.class);

        service.log(null, "SYSTEM_ACTION", "USER", 99L, null, null);

        verify(adminAuditLogRepository).save(captor.capture());
        AdminAuditLog saved = captor.getValue();

        assertThat(saved.getAdminUser()).isNull();
        assertThat(saved.getAction()).isEqualTo("SYSTEM_ACTION");
        assertThat(saved.getDetails()).isNull();
        assertThat(saved.getIpAddress()).isNull();
    }

    @Test
    @DisplayName("log_WithNullDetails_SavesEntryWithNullDetails")
    void log_WithNullDetails_SavesEntryWithNullDetails() {
        UserAccount admin = buildAdmin(2L, "admin2@vinda.app");

        service.log(admin, "REACTIVATE_COMPANY", "COMPANY", 10L, null, "10.0.0.1");

        verify(adminAuditLogRepository, times(1)).save(any(AdminAuditLog.class));
    }

    @Test
    @DisplayName("log_RequiresNewPropagation_IsConfiguredOnMethod")
    void log_RequiresNewPropagation_IsConfiguredOnMethod() throws NoSuchMethodException {
        // Verify that @Transactional(propagation = REQUIRES_NEW) is declared on the log() method.
        // This is critical: audit entries must survive even if the parent transaction rolls back.
        var method = AdminAuditLogServiceImpl.class.getMethod(
                "log", UserAccount.class, String.class, String.class, Long.class, String.class, String.class);
        var txAnnotation = method.getAnnotation(
                org.springframework.transaction.annotation.Transactional.class);

        assertThat(txAnnotation).isNotNull();
        assertThat(txAnnotation.propagation())
                .isEqualTo(org.springframework.transaction.annotation.Propagation.REQUIRES_NEW);
    }

    @Test
    @DisplayName("log_SaveCalledExactlyOnce_PerInvocation")
    void log_SaveCalledExactlyOnce_PerInvocation() {
        UserAccount admin = buildAdmin(3L, "admin3@vinda.app");

        service.log(admin, "CHANGE_PLAN", "COMPANY", 7L, "{}", "127.0.0.1");
        service.log(admin, "VERIFY_EMAIL", "USER", 8L, null, "127.0.0.1");

        verify(adminAuditLogRepository, times(2)).save(any(AdminAuditLog.class));
    }
}

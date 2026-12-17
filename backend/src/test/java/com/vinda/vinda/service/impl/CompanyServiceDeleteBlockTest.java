package com.vinda.vinda.service.impl;

import com.vinda.vinda.repository.CompanyHolidayConfigRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.NotificationReminderConfigRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import com.vinda.vinda.service.AccessControlService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

/**
 * B6 F-01 (2026-04-25): verify Company hard-delete is explicitly blocked.
 *
 * Per the audit, ~30 child tables FK to companies.id with default ON DELETE RESTRICT.
 * Naive delete would silently fail with FK violation 1451 + tx rollback. The service
 * must explicitly throw before any DB call to make the contract clear and prevent
 * accidental data corruption.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("CompanyServiceImpl — delete() block")
class CompanyServiceDeleteBlockTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private AccessControlService accessControlService;
    @Mock private NotificationReminderConfigRepository reminderConfigRepository;
    @Mock private CompanyHolidayConfigRepository holidayConfigRepository;
    @Mock private StrikePolicyRepository strikePolicyRepository;

    @InjectMocks
    private CompanyServiceImpl service;

    @Test
    @DisplayName("delete() throws UnsupportedOperationException with Spanish message")
    void delete_throws_unsupportedOperation() {
        assertThatThrownBy(() -> service.delete(42L))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("borrado definitivo de empresas no está soportado")
                .hasMessageContaining("deactivate");
    }

    @Test
    @DisplayName("delete() does NOT call repository.delete (fail-fast before any DB hit)")
    void delete_doesNotTouchRepository() {
        // Don't care about the throw — just verify no DB interaction happened
        try {
            service.delete(42L);
        } catch (UnsupportedOperationException expected) {
            // expected
        }

        // Critical: nothing was deleted, the throw is the protection mechanism
        verify(companyRepository, never()).deleteById(any());
        verify(companyRepository, never()).delete(any());
    }

    @Test
    @DisplayName("delete() message mentions Ley 25.326 Art 16 escape hatch")
    void delete_messageMentionsLegalEscapeHatch() {
        try {
            service.delete(42L);
        } catch (UnsupportedOperationException ex) {
            assertThat(ex.getMessage())
                    .contains("Ley 25.326")
                    .contains("equipo técnico");
        }
    }

    private static <T> T any() {
        return org.mockito.ArgumentMatchers.any();
    }
}

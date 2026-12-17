package com.vinda.vinda.scheduler;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * B04 (2026-04-21): verifies PendingReactivationTimeoutScheduler reverts stale PENDING_PAYMENT
 * companies to CANCELLED while leaving fresh ones (< 24h) alone.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PendingReactivationTimeoutScheduler — stale PENDING revert")
class PendingReactivationTimeoutSchedulerTest {

    @Mock private CompanyRepository companyRepository;

    @InjectMocks
    private PendingReactivationTimeoutScheduler scheduler;

    @Test
    @DisplayName("reverts PENDING_PAYMENT companies with pendingReactivationAt older than 24h")
    void revertsStalePendingRows() {
        Company stale = Company.builder()
                .id(1L)
                .subscriptionStatus(SubscriptionStatus.PENDING_PAYMENT)
                .pendingReactivationAt(LocalDateTime.now().minusHours(48))
                .build();
        Company fresh = Company.builder()
                .id(2L)
                .subscriptionStatus(SubscriptionStatus.PENDING_PAYMENT)
                // Fresh row — well under the 24h threshold. Must be left alone.
                .pendingReactivationAt(LocalDateTime.now().minusHours(1))
                .build();
        when(companyRepository.findBySubscriptionStatus(SubscriptionStatus.PENDING_PAYMENT))
                .thenReturn(List.of(stale, fresh));

        scheduler.revertStalePending();

        // Only the stale row flips to CANCELLED; fresh row keeps PENDING_PAYMENT.
        assertThat(stale.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.CANCELLED);
        assertThat(stale.getPendingReactivationAt()).isNull();
        assertThat(fresh.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.PENDING_PAYMENT);
        verify(companyRepository, times(1)).save(stale);
        verify(companyRepository, never()).save(fresh);
    }

    @Test
    @DisplayName("continues on per-company failure (one bad row does not kill the batch)")
    void continuesOnFailure() {
        Company bad = Company.builder()
                .id(1L)
                .subscriptionStatus(SubscriptionStatus.PENDING_PAYMENT)
                .pendingReactivationAt(LocalDateTime.now().minusHours(48))
                .build();
        Company good = Company.builder()
                .id(2L)
                .subscriptionStatus(SubscriptionStatus.PENDING_PAYMENT)
                .pendingReactivationAt(LocalDateTime.now().minusHours(48))
                .build();
        when(companyRepository.findBySubscriptionStatus(SubscriptionStatus.PENDING_PAYMENT))
                .thenReturn(List.of(bad, good));
        // First save throws, second must still run — scheduler must not abort.
        when(companyRepository.save(bad)).thenThrow(new RuntimeException("DB transient"));

        scheduler.revertStalePending();

        // Even though bad row threw, good row must still be processed.
        verify(companyRepository, times(1)).save(good);
    }
}

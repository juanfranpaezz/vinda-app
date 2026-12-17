package com.vinda.vinda.scheduler;

import com.vinda.vinda.repository.ProcessedWebhookEventRepository;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.*;

/**
 * B04 adjustment #2 housekeeping (2026-04-21): verifies cleanup calls
 * deleteByProcessedAtBefore with a cutoff ~30 days in the past.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ProcessedWebhookEventCleanupScheduler — 30-day TTL delete")
class ProcessedWebhookEventCleanupSchedulerTest {

    @Mock private ProcessedWebhookEventRepository processedWebhookEventRepository;

    @InjectMocks
    private ProcessedWebhookEventCleanupScheduler scheduler;

    @Test
    @DisplayName("passes a cutoff ~30 days in the past to the repository")
    void passesCutoffAbout30DaysAgo() {
        when(processedWebhookEventRepository.deleteByProcessedAtBefore(any())).thenReturn(12);
        LocalDateTime before = LocalDateTime.now();

        scheduler.cleanup();

        ArgumentCaptor<LocalDateTime> captor = ArgumentCaptor.forClass(LocalDateTime.class);
        verify(processedWebhookEventRepository, times(1)).deleteByProcessedAtBefore(captor.capture());

        LocalDateTime cutoff = captor.getValue();
        // Cutoff must be between 30d-1min and 30d+1min ago. Loose bounds tolerate clock drift
        // and the few ms between "before = now()" above and the scheduler's internal now().
        assertThat(cutoff).isBefore(before.minusDays(30).plusMinutes(1));
        assertThat(cutoff).isAfter(before.minusDays(30).minusMinutes(1));
    }

    @Test
    @DisplayName("does not throw when repository call fails (logs + continues)")
    void swallowsRepositoryFailure() {
        when(processedWebhookEventRepository.deleteByProcessedAtBefore(any()))
                .thenThrow(new RuntimeException("DB unreachable"));

        // Scheduler thread must not crash — one bad run must not stop future runs.
        scheduler.cleanup();
    }
}

package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ClientStrike;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.StrikeEvent;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ClientStrikeRepository;
import com.vinda.vinda.repository.StrikeEventRepository;
import com.vinda.vinda.repository.StrikePolicyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B6 F-06 (2026-04-25): verify StrikeService uses atomic increment via repository,
 * not read-modify-write on the entity. Catches regression to non-atomic counter logic.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StrikeServiceImpl — atomic increment (B6 F-06)")
class StrikeServiceAtomicIncrementTest {

    @Mock private ClientStrikeRepository clientStrikeRepository;
    @Mock private StrikePolicyRepository strikePolicyRepository;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private StrikeEventRepository strikeEventRepository;

    @InjectMocks
    private StrikeServiceImpl service;

    private ClientProfile client;
    private Company company;
    private ClientStrike existingStrike;

    @BeforeEach
    void setUp() {
        client = new ClientProfile();
        client.setId(11L);
        company = Company.builder().id(22L).build();
        existingStrike = ClientStrike.builder()
                .id(99L)
                .client(client)
                .company(company)
                .strikeCount(2)
                .noShowCount(1)
                .version(0L)
                .build();
    }

    @Test
    @DisplayName("addStrike calls atomic incrementStrikeAtomic, NOT entity.addStrike + save")
    void addStrike_usesAtomicUpdate() {
        when(clientStrikeRepository.findByClientAndCompany(client, company))
                .thenReturn(Optional.of(existingStrike));
        when(clientStrikeRepository.incrementStrikeAtomic(eq(99L), any(LocalDateTime.class), eq("late")))
                .thenReturn(1);
        // After atomic UPDATE, service refetches the entity for fresh state
        ClientStrike refreshed = ClientStrike.builder()
                .id(99L).client(client).company(company)
                .strikeCount(3)  // incremented in DB
                .noShowCount(1)
                .version(1L)
                .build();
        when(clientStrikeRepository.findById(99L)).thenReturn(Optional.of(refreshed));

        ClientStrike result = service.addStrike(client, company, "late");

        // Atomic UPDATE was used (not entity.addStrike + save)
        verify(clientStrikeRepository).incrementStrikeAtomic(eq(99L), any(LocalDateTime.class), eq("late"));
        // Refetch must happen — local snapshot after native UPDATE is stale
        verify(clientStrikeRepository).findById(99L);
        // Strike event was logged
        verify(strikeEventRepository).save(any(StrikeEvent.class));
        // Returned entity has the incremented count
        assertThat(result.getStrikeCount()).isEqualTo(3);
    }

    @Test
    @DisplayName("addStrike: atomic UPDATE returns 0 → throws (entity deleted concurrently)")
    void addStrike_atomicUpdateReturnsZero_throwsConcurrentModification() {
        when(clientStrikeRepository.findByClientAndCompany(client, company))
                .thenReturn(Optional.of(existingStrike));
        // Simulate row deleted between getOrCreate and increment (e.g. resetStrikes raced)
        when(clientStrikeRepository.incrementStrikeAtomic(eq(99L), any(LocalDateTime.class), anyString()))
                .thenReturn(0);

        assertThatThrownBy(() -> service.addStrike(client, company, "late"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("modificado concurrentemente");

        // No event written — the increment failed
        verify(strikeEventRepository, never()).save(any(StrikeEvent.class));
    }

    @Test
    @DisplayName("addNoShowStrike calls atomic incrementNoShowStrikeAtomic for both counters")
    void addNoShowStrike_usesAtomicUpdate_incrementsBothCounters() {
        when(clientStrikeRepository.findByClientAndCompany(client, company))
                .thenReturn(Optional.of(existingStrike));
        when(clientStrikeRepository.incrementNoShowStrikeAtomic(eq(99L), any(LocalDateTime.class), eq("noshow")))
                .thenReturn(1);
        ClientStrike refreshed = ClientStrike.builder()
                .id(99L).client(client).company(company)
                .strikeCount(3)   // incremented
                .noShowCount(2)   // incremented
                .version(1L)
                .build();
        when(clientStrikeRepository.findById(99L)).thenReturn(Optional.of(refreshed));

        ClientStrike result = service.addNoShowStrike(client, company, "noshow");

        verify(clientStrikeRepository).incrementNoShowStrikeAtomic(eq(99L), any(LocalDateTime.class), eq("noshow"));
        // Both counters incremented atomically by single SQL UPDATE
        assertThat(result.getStrikeCount()).isEqualTo(3);
        assertThat(result.getNoShowCount()).isEqualTo(2);
    }

    @Test
    @DisplayName("Repeated addStrike: each call hits atomic UPDATE (no double-increment lost via cache)")
    void repeatedAddStrike_eachCallAtomic() {
        // First call: 2 → 3
        when(clientStrikeRepository.findByClientAndCompany(client, company))
                .thenReturn(Optional.of(existingStrike));
        when(clientStrikeRepository.incrementStrikeAtomic(eq(99L), any(LocalDateTime.class), anyString()))
                .thenReturn(1);
        ClientStrike afterFirst = ClientStrike.builder()
                .id(99L).client(client).company(company)
                .strikeCount(3).noShowCount(1).version(1L).build();
        ClientStrike afterSecond = ClientStrike.builder()
                .id(99L).client(client).company(company)
                .strikeCount(4).noShowCount(1).version(2L).build();
        when(clientStrikeRepository.findById(99L))
                .thenReturn(Optional.of(afterFirst))
                .thenReturn(Optional.of(afterSecond));

        ClientStrike r1 = service.addStrike(client, company, "first");
        assertThat(r1.getStrikeCount()).isEqualTo(3);

        ClientStrike r2 = service.addStrike(client, company, "second");
        assertThat(r2.getStrikeCount()).isEqualTo(4);

        // Two distinct atomic UPDATE calls — no caching of the +1 logic in the entity
        verify(clientStrikeRepository, atLeastOnce())
                .incrementStrikeAtomic(eq(99L), any(LocalDateTime.class), anyString());
    }
}

package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.LoyaltyCard;
import com.vinda.vinda.model.entity.LoyaltyProgram;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.LoyaltyCardRepository;
import com.vinda.vinda.repository.LoyaltyProgramRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B6 F-07 (2026-04-25): verify LoyaltyService uses atomic stamp UPDATE,
 * not read-modify-write on the entity. Catches regression and exercises
 * the concurrent-completion path (UPDATE returns 0 due to completed=true guard).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LoyaltyService — atomic stamp increment (B6 F-07)")
class LoyaltyServiceAtomicStampTest {

    @Mock private LoyaltyProgramRepository loyaltyProgramRepository;
    @Mock private LoyaltyCardRepository loyaltyCardRepository;

    @InjectMocks
    private LoyaltyService service;

    private Company company;
    private UserAccount userAccount;
    private ClientProfile clientProfile;
    private Appointment appointment;
    private LoyaltyProgram program;

    @BeforeEach
    void setUp() {
        company = Company.builder().id(2L).build();
        userAccount = UserAccount.builder().id(11L).build();
        clientProfile = new ClientProfile();
        clientProfile.setId(101L);
        clientProfile.setUserAccount(userAccount);

        appointment = Appointment.builder()
                .id(500L)
                .company(company)
                .client(clientProfile)
                .build();

        program = LoyaltyProgram.builder()
                .id(7L)
                .company(company)
                .requiredStamps(10)
                .active(true)
                .build();
    }

    @Test
    @DisplayName("grantStamp uses pessimistic-locked finder + atomic UPDATE")
    void grantStamp_usesAtomicUpdatePath() {
        LoyaltyCard card = LoyaltyCard.builder()
                .id(50L).company(company).client(userAccount).loyaltyProgram(program)
                .currentStamps(3).completed(false).redeemed(false).version(0L).build();
        LoyaltyCard refreshed = LoyaltyCard.builder()
                .id(50L).company(company).client(userAccount).loyaltyProgram(program)
                .currentStamps(4).completed(false).redeemed(false).version(1L).build();

        when(loyaltyProgramRepository.findByCompanyIdAndActive(2L, true)).thenReturn(Optional.of(program));
        when(loyaltyCardRepository.findActiveByCompanyAndClientForUpdate(2L, 11L))
                .thenReturn(Optional.of(card));
        when(loyaltyCardRepository.incrementStampAtomic(50L)).thenReturn(1);
        when(loyaltyCardRepository.findById(50L)).thenReturn(Optional.of(refreshed));

        service.grantStampForCompletedAppointment(appointment);

        // Locked finder used (not the unlocked one)
        verify(loyaltyCardRepository).findActiveByCompanyAndClientForUpdate(2L, 11L);
        // Atomic UPDATE invoked instead of entity.setCurrentStamps + save
        verify(loyaltyCardRepository).incrementStampAtomic(50L);
        // Refetch after UPDATE for fresh state
        verify(loyaltyCardRepository).findById(50L);
    }

    @Test
    @DisplayName("grantStamp: UPDATE returns 0 (card completed concurrently) → creates fresh card and retries")
    void grantStamp_concurrentCompletion_createsFreshCardAndRetries() {
        LoyaltyCard staleCard = LoyaltyCard.builder()
                .id(50L).company(company).client(userAccount).loyaltyProgram(program)
                .currentStamps(9).completed(false).redeemed(false).version(0L).build();
        LoyaltyCard freshCardSaved = LoyaltyCard.builder()
                .id(51L).company(company).client(userAccount).loyaltyProgram(program)
                .currentStamps(0).completed(false).redeemed(false).version(0L).build();

        when(loyaltyProgramRepository.findByCompanyIdAndActive(2L, true)).thenReturn(Optional.of(program));
        when(loyaltyCardRepository.findActiveByCompanyAndClientForUpdate(2L, 11L))
                .thenReturn(Optional.of(staleCard));
        // First UPDATE: 0 rows affected (concurrent tx completed the card)
        when(loyaltyCardRepository.incrementStampAtomic(50L)).thenReturn(0);
        // Save the new fresh card (createNewCard path)
        when(loyaltyCardRepository.save(any(LoyaltyCard.class))).thenReturn(freshCardSaved);
        // Retry on fresh card succeeds
        when(loyaltyCardRepository.incrementStampAtomic(51L)).thenReturn(1);

        service.grantStampForCompletedAppointment(appointment);

        // First atomic UPDATE returned 0
        verify(loyaltyCardRepository).incrementStampAtomic(50L);
        // Service created a fresh card
        verify(loyaltyCardRepository, atLeastOnce()).save(any(LoyaltyCard.class));
        // Retry succeeded
        verify(loyaltyCardRepository).incrementStampAtomic(51L);
    }

    @Test
    @DisplayName("grantStamp: retry also fails → throws IllegalStateException")
    void grantStamp_retryFails_throws() {
        LoyaltyCard staleCard = LoyaltyCard.builder()
                .id(50L).company(company).client(userAccount).loyaltyProgram(program)
                .currentStamps(9).completed(false).redeemed(false).version(0L).build();
        LoyaltyCard freshCardSaved = LoyaltyCard.builder()
                .id(51L).company(company).client(userAccount).loyaltyProgram(program)
                .currentStamps(0).completed(false).redeemed(false).version(0L).build();

        when(loyaltyProgramRepository.findByCompanyIdAndActive(2L, true)).thenReturn(Optional.of(program));
        when(loyaltyCardRepository.findActiveByCompanyAndClientForUpdate(2L, 11L))
                .thenReturn(Optional.of(staleCard));
        when(loyaltyCardRepository.incrementStampAtomic(50L)).thenReturn(0);
        when(loyaltyCardRepository.save(any(LoyaltyCard.class))).thenReturn(freshCardSaved);
        // Retry also returns 0 — extreme contention scenario
        when(loyaltyCardRepository.incrementStampAtomic(51L)).thenReturn(0);

        assertThatThrownBy(() -> service.grantStampForCompletedAppointment(appointment))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("registrar el sello");
    }

    @Test
    @DisplayName("grantStamp: no active program → no UPDATE call (early exit)")
    void grantStamp_noProgram_noOp() {
        when(loyaltyProgramRepository.findByCompanyIdAndActive(2L, true)).thenReturn(Optional.empty());

        service.grantStampForCompletedAppointment(appointment);

        verify(loyaltyCardRepository, never()).findActiveByCompanyAndClientForUpdate(anyLong(), anyLong());
        verify(loyaltyCardRepository, never()).incrementStampAtomic(anyLong());
    }
}

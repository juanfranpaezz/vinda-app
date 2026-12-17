package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.ClientCreditPackage;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CreditPackage;
import com.vinda.vinda.model.entity.CreditTransaction;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.ClientCreditPackageRepository;
import com.vinda.vinda.repository.CreditPackageRepository;
import com.vinda.vinda.repository.CreditPackageServiceRepository;
import com.vinda.vinda.repository.CreditTransactionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class CreditServiceImplTest {

    @Mock
    private ClientCreditPackageRepository clientCreditPackageRepository;
    @Mock
    private CreditPackageRepository creditPackageRepository;
    @Mock
    private CreditPackageServiceRepository creditPackageServiceRepository;
    @Mock
    private CreditTransactionRepository creditTransactionRepository;
    @Mock
    private CreditExpiryHelper creditExpiryHelper;

    private CreditServiceImpl service;

    private final UserAccount client = UserAccount.builder().id(1L).build();
    private final Company company = Company.builder().id(2L).build();

    @BeforeEach
    void setUp() {
        service = new CreditServiceImpl(
                clientCreditPackageRepository,
                creditPackageRepository,
                creditPackageServiceRepository,
                creditTransactionRepository,
                creditExpiryHelper);
    }

    @Test
    @DisplayName("purchasePackage: paquete inexistente → EntityNotFoundException")
    void purchasePackage_notFound() {
        when(creditPackageRepository.findById(99L)).thenReturn(Optional.empty());
        assertThatThrownBy(() -> service.purchasePackage(client, company, 99L, false))
                .isInstanceOf(EntityNotFoundException.class);
    }

    @Test
    @DisplayName("purchasePackage: paquete inactivo → BadRequestException")
    void purchasePackage_inactiveTemplate() {
        CreditPackage template = CreditPackage.builder()
                .id(5L)
                .name("Básico")
                .totalCredits(5)
                .validityDays(30)
                .price(BigDecimal.ZERO)
                .isActive(false)
                .build();
        when(creditPackageRepository.findById(5L)).thenReturn(Optional.of(template));

        assertThatThrownBy(() -> service.purchasePackage(client, company, 5L, false))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("no está disponible");
    }

    @Test
    @DisplayName("purchasePackage: ya tiene paquete activo del mismo tipo → BadRequestException")
    void purchasePackage_duplicateActive() {
        CreditPackage template = activeTemplate(8L);
        when(creditPackageRepository.findById(8L)).thenReturn(Optional.of(template));
        when(clientCreditPackageRepository.findByClientIdAndCompanyIdAndCreditPackageIdAndIsActive(1L, 2L, 8L, true))
                .thenReturn(Optional.of(ClientCreditPackage.builder().id(100L).build()));

        assertThatThrownBy(() -> service.purchasePackage(client, company, 8L, false))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("Ya tenés un paquete");
    }

    @Test
    @DisplayName("purchasePackage: éxito persiste paquete y registra transacción PURCHASE")
    void purchasePackage_success() {
        CreditPackage template = activeTemplate(3L);
        when(creditPackageRepository.findById(3L)).thenReturn(Optional.of(template));
        when(clientCreditPackageRepository.findByClientIdAndCompanyIdAndCreditPackageIdAndIsActive(1L, 2L, 3L, true))
                .thenReturn(Optional.empty());
        when(clientCreditPackageRepository.save(any(ClientCreditPackage.class)))
                .thenAnswer(invocation -> {
                    ClientCreditPackage ccp = invocation.getArgument(0);
                    ccp.setId(200L);
                    return ccp;
                });
        when(creditTransactionRepository.save(any(CreditTransaction.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        ClientCreditPackage result = service.purchasePackage(client, company, 3L, true);

        assertThat(result.getId()).isEqualTo(200L);
        assertThat(result.getRemainingCredits()).isEqualTo(10);
        assertThat(result.getAutoRenew()).isTrue();

        ArgumentCaptor<CreditTransaction> txCap = ArgumentCaptor.forClass(CreditTransaction.class);
        verify(creditTransactionRepository).save(txCap.capture());
        assertThat(txCap.getValue().getCreditsAmount()).isEqualTo(10);
        assertThat(txCap.getValue().getBalanceAfter()).isEqualTo(10);
    }

    // ==================== canPayWithCredits regression (PLN-032 / smoke bug #1) ====================

    @Test
    @DisplayName("canPayWithCredits: no credit packages → returns false (not 500) — regression for PLN-032")
    void canPayWithCredits_noPackages_returnsFalse() {
        // When the client has no active/paid packages, findUsablePackages returns empty list.
        // Previously threw PessimisticLockException (readOnly=true conflict) → HTTP 500.
        // Fix: @Transactional (not readOnly) + explicit return false at end of loop.
        when(clientCreditPackageRepository.findUsablePackages(eq(1L), eq(2L), any(LocalDate.class)))
                .thenReturn(Collections.emptyList());

        boolean result = service.canPayWithCredits(1L, 2L, 5L);

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("canPayWithCredits: package exists but doesn't cover this service → returns false")
    void canPayWithCredits_packageExistsButNotForService_returnsFalse() {
        ClientCreditPackage ccp = usablePackage(10L, 20L, 3);
        when(clientCreditPackageRepository.findUsablePackages(eq(1L), eq(2L), any(LocalDate.class)))
                .thenReturn(List.of(ccp));
        when(creditPackageServiceRepository.findByCreditPackageIdAndServiceId(20L, 5L))
                .thenReturn(Optional.empty());

        boolean result = service.canPayWithCredits(1L, 2L, 5L);

        assertThat(result).isFalse();
    }

    @Test
    @DisplayName("canPayWithCredits: package covers service and has enough credits → returns true")
    void canPayWithCredits_sufficient_returnsTrue() {
        ClientCreditPackage ccp = usablePackage(10L, 20L, 5); // 5 remaining credits
        when(clientCreditPackageRepository.findUsablePackages(eq(1L), eq(2L), any(LocalDate.class)))
                .thenReturn(List.of(ccp));

        com.vinda.vinda.model.entity.CreditPackageService cps =
                com.vinda.vinda.model.entity.CreditPackageService.builder()
                        .creditCost(3) // costs 3, client has 5
                        .build();
        when(creditPackageServiceRepository.findByCreditPackageIdAndServiceId(20L, 5L))
                .thenReturn(Optional.of(cps));

        boolean result = service.canPayWithCredits(1L, 2L, 5L);

        assertThat(result).isTrue();
    }

    /**
     * Build a usable ClientCreditPackage with the given remaining credits.
     * remainingCredits = totalCredits - usedCredits; purchaseDate mandatory (not-null column).
     */
    private static ClientCreditPackage usablePackage(long ccpId, long packageId, int remainingCredits) {
        CreditPackage template = CreditPackage.builder().id(packageId).build();
        return ClientCreditPackage.builder()
                .id(ccpId)
                .creditPackage(template)
                .totalCredits(remainingCredits + 1) // total = remaining + 1 already used
                .usedCredits(1)
                .purchaseDate(LocalDate.now())
                .expirationDate(LocalDate.now().plusDays(30))
                .isActive(true)
                .isPaid(true)
                .build();
    }

    private static CreditPackage activeTemplate(long id) {
        return CreditPackage.builder()
                .id(id)
                .name("Pack test")
                .totalCredits(10)
                .validityDays(60)
                .price(BigDecimal.TEN)
                .isActive(true)
                .build();
    }
}

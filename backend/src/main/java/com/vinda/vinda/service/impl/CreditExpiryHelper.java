package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.ClientCreditPackage;
import com.vinda.vinda.model.entity.CreditTransaction;
import com.vinda.vinda.model.enums.CreditTransactionType;
import com.vinda.vinda.repository.ClientCreditPackageRepository;
import com.vinda.vinda.repository.CreditTransactionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * Helper para expiración de paquetes de créditos en transacciones aisladas.
 * Cada paquete se procesa en su propia transacción (REQUIRES_NEW) para que
 * un fallo en uno no revierta los demás.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class CreditExpiryHelper {

    private final ClientCreditPackageRepository clientCreditPackageRepository;
    private final CreditTransactionRepository creditTransactionRepository;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean expireSinglePackage(ClientCreditPackage ccp) {
        if (ccp.getRemainingCredits() <= 0) {
            return false;
        }

        int lost = ccp.getRemainingCredits();
        ccp.setUsedCredits(ccp.getTotalCredits());
        ccp.setIsActive(false);
        clientCreditPackageRepository.save(ccp);

        CreditTransaction tx = CreditTransaction.builder()
                .clientCreditPackage(ccp)
                .type(CreditTransactionType.EXPIRY)
                .creditsAmount(lost)
                .balanceAfter(0)
                .appointment(null)
                .description("Créditos vencidos: " + lost + " créditos perdidos")
                .build();
        creditTransactionRepository.save(tx);

        log.info("Paquete expirado: ID={}, créditos perdidos={}", ccp.getId(), lost);
        return true;
    }
}

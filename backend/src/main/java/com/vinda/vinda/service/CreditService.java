package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientCreditPackage;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.CreditTransaction;
import com.vinda.vinda.model.entity.UserAccount;

import java.math.BigDecimal;
import java.util.List;

/**
 * Service interface for client credit operations.
 */
public interface CreditService {

    /** Result of a partial payment calculation (credits + cash). */
    record PartialPaymentResult(
            int creditCost,
            int creditsAvailable,
            int creditsToUse,
            int creditDeficit,
            BigDecimal cashAmountDue
    ) {
        public boolean isFullyCoveredByCredits() {
            return creditDeficit == 0;
        }
    }

    ClientCreditPackage purchasePackage(UserAccount client, Company company, Long creditPackageId, boolean autoRenew);

    ClientCreditPackage markAsPaid(Long clientCreditPackageId);

    CreditTransaction consumeCredits(UserAccount client, Company company, Long serviceId, Appointment appointment);

    int getCreditCostForService(UserAccount client, Long companyId, Long serviceId);

    boolean canPayWithCredits(Long clientId, Long companyId, Long serviceId);

    CreditTransaction refundCredits(Appointment appointment);

    List<ClientCreditPackage> getClientPackages(Long clientId, Long companyId);

    List<ClientCreditPackage> getCompanyClientPackages(Long companyId);

    List<ClientCreditPackage> getAllClientPackages(Long clientId);

    /**
     * Historial de transacciones de un paquete.
     * R-MT-02: callerUserId es obligatorio — se verifica que el paquete pertenezca al caller
     * antes de devolver datos. Lanza EntityNotFoundException (404) si no pertenece,
     * evitando confirmar la existencia del recurso ajeno (CWE-639).
     */
    List<CreditTransaction> getTransactionHistory(Long clientCreditPackageId, Long callerUserId);

    List<ClientCreditPackage> getPackagesExpiringIn(int days);

    List<ClientCreditPackage> getPackagesWithLowCredits();

    PartialPaymentResult calculatePartialPayment(Long clientId, Long companyId, Long serviceId, BigDecimal servicePrice);

    CreditTransaction consumeCreditsPartial(UserAccount client, Company company, Long serviceId, Appointment appointment);
}

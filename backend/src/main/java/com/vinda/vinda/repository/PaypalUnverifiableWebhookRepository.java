package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.PaypalUnverifiableWebhook;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;

/**
 * CR-04 fix (2026-05-17): repository for PaypalUnverifiableWebhook.
 *
 * <p>Multi-tenant (R-04): every read method scopes by companyId.
 */
@Repository
public interface PaypalUnverifiableWebhookRepository extends JpaRepository<PaypalUnverifiableWebhook, Long> {

    /**
     * All unverifiable webhooks for a company that have not yet been reprocessed.
     * Future reconciliation job: list rows for which credentials are now valid + retry verify.
     */
    @Query("SELECT u FROM PaypalUnverifiableWebhook u " +
           "WHERE u.companyId = :companyId AND u.reprocessedAt IS NULL " +
           "ORDER BY u.receivedAt ASC")
    List<PaypalUnverifiableWebhook> findUnreprocessedByCompany(@Param("companyId") Long companyId);

    /**
     * Forensic: all unverifiable rows for one appointment. Owner panel will show "this
     * appointment has N webhooks in limbo".
     */
    List<PaypalUnverifiableWebhook> findByAppointmentId(Long appointmentId);
}

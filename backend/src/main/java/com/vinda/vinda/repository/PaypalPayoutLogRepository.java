package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.PaypalPayoutLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * CR-02 fix (2026-05-17): repository for PaypalPayoutLog audit ledger.
 *
 * <p>Multi-tenant (R-04): every read method scopes by companyId. The dashboard "Mis cobros"
 * (Q4=A) uses these queries to render the owner/professional history.
 */
@Repository
public interface PaypalPayoutLogRepository extends JpaRepository<PaypalPayoutLog, Long> {

    /**
     * All payouts for a given company, paginated by processedAt DESC.
     * Used by owner panel "Cobros recibidos".
     */
    @Query("SELECT p FROM PaypalPayoutLog p WHERE p.companyId = :companyId ORDER BY p.processedAt DESC")
    Page<PaypalPayoutLog> findByCompanyId(@Param("companyId") Long companyId, Pageable pageable);

    /**
     * Payouts received by a specific professional under a specific company, paginated.
     * Used by professional panel "Mis cobros" — multi-tenant scoped + per-professional filter.
     */
    @Query("SELECT p FROM PaypalPayoutLog p " +
           "WHERE p.companyId = :companyId AND p.professionalId = :professionalId " +
           "ORDER BY p.processedAt DESC")
    Page<PaypalPayoutLog> findByCompanyAndProfessional(
            @Param("companyId") Long companyId,
            @Param("professionalId") Long professionalId,
            Pageable pageable);

    /**
     * Forensic: all payout rows associated with one appointment. There should be at most
     * one (PAYMENT.CAPTURE.COMPLETED is idempotent), but list type defends against
     * accidental duplicate writes in legacy migration.
     */
    List<PaypalPayoutLog> findByAppointmentId(Long appointmentId);

    /**
     * Forensic: lookup by transmissionId to correlate webhook → payout.
     */
    Optional<PaypalPayoutLog> findByTransmissionId(String transmissionId);
}

package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.discount.*;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;

import java.math.BigDecimal;

public interface DiscountCodeService {

    /** Admin: create a new discount code. */
    DiscountCodeResponseDTO create(DiscountCodeCreateRequestDTO request, UserAccount admin);

    /** Admin: list all codes paginated. */
    Page<DiscountCodeResponseDTO> listAll(Pageable pageable);

    /**
     * Admin: toggle active flag.
     *
     * FIX-2 (GAP-02 2026-04-24): requires admin + ipAddress for audit log.
     * Every toggle is written to admin_audit_log for forensic trail. R-AUDIT.
     */
    DiscountCodeResponseDTO toggleActive(Long id, UserAccount admin, String ipAddress);

    /**
     * Admin: soft-delete (set active=false, can't be reused).
     *
     * FIX-2 (GAP-02 2026-04-24): requires admin + ipAddress for audit log.
     * Every delete is written to admin_audit_log (code, type, amount, wasActive). R-AUDIT.
     * Also: FIX-4 (GAP-03 2026-04-24) — step-up token enforced at controller layer.
     */
    void delete(Long id, UserAccount admin, String ipAddress);

    /** Admin: list usages for a given code. */
    Page<DiscountUsageResponseDTO> listUsages(Long codeId, Pageable pageable);

    /**
     * Owner-side: validate a code against a plan price.
     *
     * Does NOT apply (write) the usage — pure read-only for preview in UI.
     * Returns applied=false with a reason when the code cannot be used.
     *
     * @param code       the raw code string (case-insensitive)
     * @param baseAmount plan price in ARS before discount
     * @param company    the owner company attempting to use the code
     */
    DiscountValidationResponseDTO validate(String code, BigDecimal baseAmount, Company company);

    /**
     * Owner-side: apply a code within an active billing transaction.
     *
     * Performs the same checks as validate(), then:
     *   1. Persists a DiscountUsage row
     *   2. Increments DiscountCode.currentUses
     *
     * MUST be called inside the same @Transactional as the MP preapproval creation.
     * If the outer transaction rolls back, neither usage nor currentUses increment persists.
     *
     * Returns DiscountValidationResponseDTO with applied=true and amounts.
     * Throws IllegalArgumentException when validation fails (not a silent no-op — caller
     * must handle and NOT proceed with billing if the code is mandatory).
     */
    DiscountValidationResponseDTO applyCode(String code, BigDecimal baseAmount, Company company);
}

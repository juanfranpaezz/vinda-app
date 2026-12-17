package com.vinda.vinda.service.impl;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.discount.*;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.DiscountCode;
import com.vinda.vinda.model.entity.DiscountUsage;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.DiscountType;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.DiscountCodeRepository;
import com.vinda.vinda.repository.DiscountUsageRepository;
import com.vinda.vinda.service.AdminAuditLogService;
import com.vinda.vinda.service.DiscountCodeService;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.Map;

@Slf4j
@Service
@RequiredArgsConstructor
public class DiscountCodeServiceImpl implements DiscountCodeService {

    private final DiscountCodeRepository discountCodeRepository;
    private final DiscountUsageRepository discountUsageRepository;
    // FIX-2 (GAP-02): audit log on delete/toggle — required by project security standard (R-AUDIT).
    private final AdminAuditLogService adminAuditLogService;

    // ==================== Admin operations ====================

    @Override
    @Transactional
    public DiscountCodeResponseDTO create(DiscountCodeCreateRequestDTO request, UserAccount admin) {
        // PERCENT > 100 is economically nonsensical and breaks the priceForPlan math.
        // Rejected at creation time so it never reaches applyCode().
        if (request.getType() == DiscountType.PERCENT
                && request.getAmount().compareTo(new BigDecimal("100")) > 0) {
            throw new IllegalArgumentException("Un descuento de tipo PERCENT no puede ser mayor al 100%.");
        }

        // Normalize to upper-case for case-insensitive matching
        String normalizedCode = request.getCode().toUpperCase().strip();

        if (discountCodeRepository.findByCodeIgnoreCase(normalizedCode).isPresent()) {
            throw new IllegalArgumentException("Ya existe un código con ese nombre: " + normalizedCode);
        }

        // Validate applicablePlans tokens against the SubscriptionPlan enum before persisting.
        // Reject unknown plan names early so the DB never stores unrecognised values (P2 guard).
        String normalizedPlans = normalizeApplicablePlans(request.getApplicablePlans());

        DiscountCode entity = DiscountCode.builder()
                .code(normalizedCode)
                .type(request.getType())
                .amount(request.getAmount())
                .validFrom(request.getValidFrom())
                .validUntil(request.getValidUntil())
                .maxUses(request.getMaxUses())
                .active(true)
                .createdBy(admin)
                .applicablePlans(normalizedPlans)
                .description(request.getDescription())
                .build();

        DiscountCode saved = discountCodeRepository.save(entity);
        log.info("Discount code '{}' created by admin {} (type={}, amount={})",
                saved.getCode(), PiiMaskUtil.maskEmail(admin.getEmail()), saved.getType(), saved.getAmount());
        return toResponseDTO(saved);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DiscountCodeResponseDTO> listAll(Pageable pageable) {
        return discountCodeRepository.findAllByOrderByCreatedAtDesc(pageable)
                .map(this::toResponseDTO);
    }

    @Override
    @Transactional
    public DiscountCodeResponseDTO toggleActive(Long id, UserAccount admin, String ipAddress) {
        DiscountCode code = discountCodeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Código de descuento", id));
        boolean previousActive = code.isActive();
        code.setActive(!code.isActive());
        discountCodeRepository.save(code);
        // FIX-2 (GAP-02 2026-04-24): audit toggle so forensic trail exists if a stolen ADMINISTRATOR
        // JWT silently deactivates high-value codes. Logs before/after active state. R-AUDIT.
        adminAuditLogService.logWithDetails(admin, "TOGGLE_DISCOUNT_CODE", "DISCOUNT_CODE", id,
                Map.of("code", code.getCode(),
                       "previousActive", String.valueOf(previousActive),
                       "newActive", String.valueOf(code.isActive())),
                ipAddress);
        log.info("Discount code '{}' (id={}) toggled active={} by admin {}",
                code.getCode(), id, code.isActive(), PiiMaskUtil.maskEmail(admin.getEmail()));
        return toResponseDTO(code);
    }

    @Override
    @Transactional
    public void delete(Long id, UserAccount admin, String ipAddress) {
        DiscountCode code = discountCodeRepository.findById(id)
                .orElseThrow(() -> new EntityNotFoundException("Código de descuento", id));
        // Soft-delete: deactivate rather than hard delete to preserve usage history audit trail.
        // Hard delete would orphan DiscountUsage rows.
        boolean wasActive = code.isActive();
        code.setActive(false);
        discountCodeRepository.save(code);
        // FIX-2 (GAP-02 2026-04-24): audit delete to ensure forensic trail for irreversible admin actions.
        // Includes enough state to reconstruct what was deleted (code, type, amount, wasActive). R-AUDIT.
        adminAuditLogService.logWithDetails(admin, "DELETE_DISCOUNT_CODE", "DISCOUNT_CODE", id,
                Map.of("code", code.getCode(),
                       "type", code.getType().name(),
                       "amount", code.getAmount().toPlainString(),
                       "wasActive", String.valueOf(wasActive),
                       "currentUses", String.valueOf(code.getCurrentUses())),
                ipAddress);
        // Log code id only at INFO — code string (e.g. "EARLYBIRD50") logged at DEBUG to avoid
        // leaking active code names to INFO-level log aggregators (ADV-04 2026-04-24).
        log.info("Discount code id={} soft-deleted by admin {}", id, PiiMaskUtil.maskEmail(admin.getEmail()));
        log.debug("Deleted discount code value='{}' (id={}) by admin {}", code.getCode(), id, PiiMaskUtil.maskEmail(admin.getEmail()));
    }

    @Override
    @Transactional(readOnly = true)
    public Page<DiscountUsageResponseDTO> listUsages(Long codeId, Pageable pageable) {
        DiscountCode code = discountCodeRepository.findById(codeId)
                .orElseThrow(() -> new EntityNotFoundException("Código de descuento", codeId));
        return discountUsageRepository.findByDiscountCodeOrderByUsedAtDesc(code, pageable)
                .map(this::toUsageDTO);
    }

    // ==================== Owner validation + apply ====================

    @Override
    @Transactional(readOnly = true)
    public DiscountValidationResponseDTO validate(String code, BigDecimal baseAmount, Company company) {
        return doValidate(code, baseAmount, company, false);
    }

    @Override
    @Transactional
    public DiscountValidationResponseDTO applyCode(String code, BigDecimal baseAmount, Company company) {
        DiscountValidationResponseDTO result = doValidate(code, baseAmount, company, true);
        if (!result.isApplied()) {
            // Caller asked to apply but validation failed — throw so billing transaction aborts cleanly.
            throw new IllegalArgumentException("No se pudo aplicar el código de descuento: " + result.getReason());
        }
        return result;
    }

    // ==================== Core validation logic ====================

    /**
     * Shared validation + optional apply logic.
     *
     * @param code       raw code string (case-insensitive)
     * @param baseAmount plan price in ARS before discount
     * @param company    the owner company attempting redemption
     * @param apply      if true, persists DiscountUsage + increments currentUses
     */
    private DiscountValidationResponseDTO doValidate(
            String code, BigDecimal baseAmount, Company company, boolean apply) {

        if (code == null || code.isBlank()) {
            return reject(baseAmount, "El código no puede estar vacío.");
        }

        String normalised = code.toUpperCase().strip();

        // Pessimistic lock only when applying — prevents race when two owners redeem near maxUses.
        // Read-only validation uses the normal (no-lock) path.
        DiscountCode dc;
        if (apply) {
            dc = discountCodeRepository.findByCodeForUpdate(normalised).orElse(null);
        } else {
            dc = discountCodeRepository.findByCodeIgnoreCase(normalised).orElse(null);
        }

        if (dc == null) {
            return reject(baseAmount, "El código '" + normalised + "' no existe.");
        }

        if (!dc.isActive()) {
            return reject(baseAmount, "El código '" + normalised + "' ya no está activo.");
        }

        LocalDate today = LocalDate.now();
        if (dc.getValidFrom() != null && today.isBefore(dc.getValidFrom())) {
            return reject(baseAmount, "El código todavía no está vigente.");
        }
        if (dc.getValidUntil() != null && today.isAfter(dc.getValidUntil())) {
            return reject(baseAmount, "El código ya expiró.");
        }

        // maxUses check: null = unlimited
        if (dc.getMaxUses() != null && dc.getCurrentUses() >= dc.getMaxUses()) {
            return reject(baseAmount, "El código ya alcanzó su límite de usos.");
        }

        // 1-use-per-owner policy — skip when company is null (validate-wizard pre-creation path).
        // company is null during onboarding wizard: the Company does not exist yet.
        // applyCode (apply=true) is always called with a real company (inside submitWizard @Transactional).
        if (company != null && discountUsageRepository.existsByDiscountCodeAndCompany(dc, company)) {
            return reject(baseAmount, "Tu empresa ya utilizó este código.");
        }

        // P2 (CEO 2026-04-24): Plan-scoping check.
        // If applicablePlans is set, the owner's plan MUST be in the allowed list.
        // Skip when company is null (wizard pre-creation) — plan restriction enforced at applyCode time.
        // Null or blank applicablePlans = no restriction (all plans eligible — P2 default).
        if (company != null && dc.getApplicablePlans() != null && !dc.getApplicablePlans().isBlank()) {
            SubscriptionPlan ownerPlan = company.getSubscriptionPlan();
            if (ownerPlan == null) {
                return reject(baseAmount, "Tu empresa no tiene un plan asignado.");
            }
            boolean planEligible = Arrays.stream(dc.getApplicablePlans().split(","))
                    .map(String::trim)
                    .anyMatch(planName -> planName.equalsIgnoreCase(ownerPlan.name()));
            if (!planEligible) {
                return reject(baseAmount, "Este código no aplica para el plan " + ownerPlan.name() + ".");
            }
        }

        // P3 (stack prevention): only one discountCode field per ReactivateBillingRequestDTO.
        // Stacking is structurally impossible via the V1 reactivation API contract —
        // a second apply attempt is blocked by the PENDING_PAYMENT idempotency guard in
        // OwnerBillingController, and the UNIQUE constraint on (discount_code_id, company_id)
        // provides a DB-level backstop. No explicit service check needed for V1.

        // Compute final amount
        BigDecimal discountAmount = computeDiscount(dc, baseAmount);
        BigDecimal finalAmount = baseAmount.subtract(discountAmount).max(BigDecimal.ZERO);

        if (apply) {
            // Persist usage row
            DiscountUsage usage = DiscountUsage.builder()
                    .discountCode(dc)
                    .company(company)
                    .originalAmount(baseAmount)
                    .discountAppliedAmount(discountAmount)
                    .finalAmount(finalAmount)
                    .build();
            discountUsageRepository.save(usage);

            // Increment currentUses — inside same transaction as DiscountUsage insert
            dc.setCurrentUses(dc.getCurrentUses() + 1);
            discountCodeRepository.save(dc);

            log.info("Discount code '{}' applied by company {} (original={}, discount={}, final={})",
                    normalised, company.getId(), baseAmount, discountAmount, finalAmount);
        }

        return DiscountValidationResponseDTO.builder()
                .applied(true)
                .code(normalised)
                .originalAmount(baseAmount)
                .discountAmount(discountAmount)
                .finalAmount(finalAmount)
                .build();
    }

    /**
     * Compute the ARS discount amount from a DiscountCode and base price.
     *
     * PERCENT: amount is a percentage [1,100]; divide by 100 then multiply by base.
     * FIXED:   amount is ARS; capped to baseAmount so final price is never negative.
     */
    private BigDecimal computeDiscount(DiscountCode dc, BigDecimal baseAmount) {
        if (dc.getType() == DiscountType.PERCENT) {
            // amount stored as e.g. 20 for 20%, not 0.20
            return baseAmount.multiply(dc.getAmount())
                    .divide(new BigDecimal("100"), 2, RoundingMode.HALF_UP);
        } else {
            // FIXED: cap to base amount — FIXED > planPrice → full discount (free month).
            // This is intentional for very large FIXED codes (e.g. "first month free").
            return dc.getAmount().min(baseAmount);
        }
    }

    private DiscountValidationResponseDTO reject(BigDecimal baseAmount, String reason) {
        return DiscountValidationResponseDTO.builder()
                .applied(false)
                .originalAmount(baseAmount)
                .reason(reason)
                .build();
    }

    // ==================== Mappers ====================

    private DiscountCodeResponseDTO toResponseDTO(DiscountCode dc) {
        return DiscountCodeResponseDTO.builder()
                .id(dc.getId())
                .code(dc.getCode())
                .type(dc.getType())
                .amount(dc.getAmount())
                .validFrom(dc.getValidFrom())
                .validUntil(dc.getValidUntil())
                .maxUses(dc.getMaxUses())
                .currentUses(dc.getCurrentUses())
                .active(dc.isActive())
                .applicablePlans(dc.getApplicablePlans())
                .description(dc.getDescription())
                .createdByEmail(dc.getCreatedBy() != null ? dc.getCreatedBy().getEmail() : null)
                .createdAt(dc.getCreatedAt())
                .build();
    }

    /**
     * Validate and normalise an applicablePlans string.
     *
     * Accepts a comma-separated list of SubscriptionPlan names (case-insensitive).
     * Each token is trimmed and uppercased. Tokens that do not match a known plan enum
     * value are rejected with an IllegalArgumentException (fail-fast at create time).
     *
     * Returns null when input is null or blank (= all plans eligible, P2 default).
     */
    private String normalizeApplicablePlans(String applicablePlans) {
        if (applicablePlans == null || applicablePlans.isBlank()) {
            return null;
        }
        StringBuilder normalised = new StringBuilder();
        String[] tokens = applicablePlans.split(",");
        for (int i = 0; i < tokens.length; i++) {
            String token = tokens[i].trim().toUpperCase();
            if (token.isEmpty()) continue;
            // Validate against the enum — unknown plan names are rejected at create time,
            // not silently stored, so doValidate() can rely on the stored value being valid.
            try {
                SubscriptionPlan.valueOf(token);
            } catch (IllegalArgumentException e) {
                throw new IllegalArgumentException(
                        "Plan desconocido en applicablePlans: '" + token
                        + "'. Valores válidos: ESENCIAL, ASISTENTE, SECRETARIA, OFICINA.");
            }
            if (normalised.length() > 0) normalised.append(",");
            normalised.append(token);
        }
        return normalised.length() > 0 ? normalised.toString() : null;
    }

    private DiscountUsageResponseDTO toUsageDTO(DiscountUsage u) {
        return DiscountUsageResponseDTO.builder()
                .id(u.getId())
                .companyId(u.getCompany() != null ? u.getCompany().getId() : null)
                .companyName(u.getCompany() != null ? u.getCompany().getName() : null)
                .originalAmount(u.getOriginalAmount())
                .discountAppliedAmount(u.getDiscountAppliedAmount())
                .finalAmount(u.getFinalAmount())
                .usedAt(u.getUsedAt())
                .build();
    }
}

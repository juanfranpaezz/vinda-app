package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.dto.discount.DiscountCodeCreateRequestDTO;
import com.vinda.vinda.model.dto.discount.DiscountCodeResponseDTO;
import com.vinda.vinda.model.dto.discount.DiscountValidationResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.DiscountCode;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.DiscountType;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.repository.DiscountCodeRepository;
import com.vinda.vinda.repository.DiscountUsageRepository;
import com.vinda.vinda.service.AdminAuditLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Map;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests for DiscountCodeServiceImpl.
 *
 * Covers the 5+ scenarios required by the brief:
 *   1. PERCENT valid → applied=true, correct amounts
 *   2. FIXED valid → applied=true, correct amounts
 *   3. Expired code → applied=false, reason message
 *   4. Max uses reached → applied=false, reason message
 *   5. Already used by this owner → applied=false, reason message
 *   6. PERCENT > 100 rejected at create time
 *   7. FIXED > planPrice → capped to planPrice (free month)
 *   8. Non-existent code → applied=false
 *   9. Inactive code → applied=false
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DiscountCodeServiceImpl — validate + apply")
class DiscountCodeServiceImplTest {

    @Mock private DiscountCodeRepository discountCodeRepository;
    @Mock private DiscountUsageRepository discountUsageRepository;
    // FIX-2 (GAP-02 2026-04-24): AdminAuditLogService is now injected into the service.
    @Mock private AdminAuditLogService adminAuditLogService;

    @InjectMocks
    private DiscountCodeServiceImpl service;

    private static final BigDecimal PLAN_PRICE = new BigDecimal("29900");
    private Company company;
    private UserAccount admin;

    @BeforeEach
    void setUp() {
        // Company with ASISTENTE plan — used as default; tests needing a different plan override.
        company = Company.builder().id(1L).name("Test Company")
                .subscriptionPlan(SubscriptionPlan.ASISTENTE).build();
        admin = new UserAccount();
        admin.setId(99L);
        admin.setEmail("admin@vinda.app");
    }

    // ==================== validate() scenarios ====================

    @Nested
    @DisplayName("validate()")
    class ValidateTests {

        @Test
        @DisplayName("1. PERCENT code valid → applied=true, correct amounts")
        void percentCode_valid_appliesCorrectly() {
            DiscountCode dc = buildCode("EARLY2026", DiscountType.PERCENT, new BigDecimal("20"),
                    null, null, null);
            when(discountCodeRepository.findByCodeIgnoreCase("EARLY2026"))
                    .thenReturn(Optional.of(dc));
            when(discountUsageRepository.existsByDiscountCodeAndCompany(dc, company))
                    .thenReturn(false);

            DiscountValidationResponseDTO result = service.validate("EARLY2026", PLAN_PRICE, company);

            assertThat(result.isApplied()).isTrue();
            assertThat(result.getOriginalAmount()).isEqualByComparingTo(PLAN_PRICE);
            // 20% of 29900 = 5980
            assertThat(result.getDiscountAmount()).isEqualByComparingTo(new BigDecimal("5980.00"));
            // final = 29900 - 5980 = 23920
            assertThat(result.getFinalAmount()).isEqualByComparingTo(new BigDecimal("23920.00"));
            // validate should NOT persist anything
            verify(discountUsageRepository, never()).save(any());
            verify(discountCodeRepository, never()).save(any());
        }

        @Test
        @DisplayName("2. FIXED code valid → applied=true, correct amounts")
        void fixedCode_valid_appliesCorrectly() {
            DiscountCode dc = buildCode("BETA50", DiscountType.FIXED, new BigDecimal("5000"),
                    null, null, null);
            when(discountCodeRepository.findByCodeIgnoreCase("BETA50"))
                    .thenReturn(Optional.of(dc));
            when(discountUsageRepository.existsByDiscountCodeAndCompany(dc, company))
                    .thenReturn(false);

            DiscountValidationResponseDTO result = service.validate("BETA50", PLAN_PRICE, company);

            assertThat(result.isApplied()).isTrue();
            assertThat(result.getDiscountAmount()).isEqualByComparingTo(new BigDecimal("5000"));
            assertThat(result.getFinalAmount()).isEqualByComparingTo(new BigDecimal("24900"));
        }

        @Test
        @DisplayName("3. Expired code → applied=false with reason")
        void expiredCode_returnsFalse() {
            DiscountCode dc = buildCode("OLD2024", DiscountType.PERCENT, new BigDecimal("10"),
                    null, LocalDate.of(2024, 12, 31), null);
            when(discountCodeRepository.findByCodeIgnoreCase("OLD2024"))
                    .thenReturn(Optional.of(dc));

            DiscountValidationResponseDTO result = service.validate("OLD2024", PLAN_PRICE, company);

            assertThat(result.isApplied()).isFalse();
            assertThat(result.getReason()).contains("expiró");
        }

        @Test
        @DisplayName("4. Max uses reached → applied=false with reason")
        void maxUsesReached_returnsFalse() {
            // maxUses=3, currentUses=3 → at limit
            DiscountCode dc = buildCode("LIMITED3", DiscountType.PERCENT, new BigDecimal("15"),
                    null, null, 3);
            dc.setCurrentUses(3);
            when(discountCodeRepository.findByCodeIgnoreCase("LIMITED3"))
                    .thenReturn(Optional.of(dc));

            DiscountValidationResponseDTO result = service.validate("LIMITED3", PLAN_PRICE, company);

            assertThat(result.isApplied()).isFalse();
            assertThat(result.getReason()).contains("límite de usos");
        }

        @Test
        @DisplayName("5. Already used by this owner → applied=false with reason")
        void alreadyUsedByOwner_returnsFalse() {
            DiscountCode dc = buildCode("EARLY2026", DiscountType.PERCENT, new BigDecimal("20"),
                    null, null, null);
            when(discountCodeRepository.findByCodeIgnoreCase("EARLY2026"))
                    .thenReturn(Optional.of(dc));
            // Company already used this code
            when(discountUsageRepository.existsByDiscountCodeAndCompany(dc, company))
                    .thenReturn(true);

            DiscountValidationResponseDTO result = service.validate("EARLY2026", PLAN_PRICE, company);

            assertThat(result.isApplied()).isFalse();
            assertThat(result.getReason()).contains("ya utilizó");
        }

        @Test
        @DisplayName("6. Non-existent code → applied=false")
        void nonExistentCode_returnsFalse() {
            when(discountCodeRepository.findByCodeIgnoreCase(anyString()))
                    .thenReturn(Optional.empty());

            DiscountValidationResponseDTO result = service.validate("NOTREAL", PLAN_PRICE, company);

            assertThat(result.isApplied()).isFalse();
            assertThat(result.getReason()).contains("no existe");
        }

        @Test
        @DisplayName("7. FIXED > planPrice → capped to planPrice (final=0)")
        void fixedGreaterThanPlan_cappedToZero() {
            // FIXED 99999 > plan price 29900 → discount = 29900 → final = 0
            DiscountCode dc = buildCode("BIGDISCOUNT", DiscountType.FIXED, new BigDecimal("99999"),
                    null, null, null);
            when(discountCodeRepository.findByCodeIgnoreCase("BIGDISCOUNT"))
                    .thenReturn(Optional.of(dc));
            when(discountUsageRepository.existsByDiscountCodeAndCompany(dc, company))
                    .thenReturn(false);

            DiscountValidationResponseDTO result = service.validate("BIGDISCOUNT", PLAN_PRICE, company);

            assertThat(result.isApplied()).isTrue();
            // Discount capped at planPrice
            assertThat(result.getDiscountAmount()).isEqualByComparingTo(PLAN_PRICE);
            assertThat(result.getFinalAmount()).isEqualByComparingTo(BigDecimal.ZERO);
        }

        @Test
        @DisplayName("8. Inactive code → applied=false")
        void inactiveCode_returnsFalse() {
            DiscountCode dc = buildCode("INACTIVE", DiscountType.PERCENT, new BigDecimal("10"),
                    null, null, null);
            dc.setActive(false);
            when(discountCodeRepository.findByCodeIgnoreCase("INACTIVE"))
                    .thenReturn(Optional.of(dc));

            DiscountValidationResponseDTO result = service.validate("INACTIVE", PLAN_PRICE, company);

            assertThat(result.isApplied()).isFalse();
            assertThat(result.getReason()).contains("activo");
        }
    }

    // ==================== create() validation ====================

    @Nested
    @DisplayName("create()")
    class CreateTests {

        @Test
        @DisplayName("PERCENT > 100 → IllegalArgumentException at creation")
        void percentOver100_throwsException() {
            DiscountCodeCreateRequestDTO req = DiscountCodeCreateRequestDTO.builder()
                    .code("INVALID101")
                    .type(DiscountType.PERCENT)
                    .amount(new BigDecimal("101"))
                    .build();

            assertThatThrownBy(() -> service.create(req, admin))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("100%");
        }

        @Test
        @DisplayName("Duplicate code → IllegalArgumentException")
        void duplicateCode_throwsException() {
            DiscountCodeCreateRequestDTO req = DiscountCodeCreateRequestDTO.builder()
                    .code("EARLY2026")
                    .type(DiscountType.PERCENT)
                    .amount(new BigDecimal("20"))
                    .build();
            DiscountCode existing = buildCode("EARLY2026", DiscountType.PERCENT,
                    new BigDecimal("20"), null, null, null);
            when(discountCodeRepository.findByCodeIgnoreCase("EARLY2026"))
                    .thenReturn(Optional.of(existing));

            assertThatThrownBy(() -> service.create(req, admin))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("Ya existe");
        }

        @Test
        @DisplayName("Valid PERCENT code → saved and returned")
        void validPercent_savedCorrectly() {
            DiscountCodeCreateRequestDTO req = DiscountCodeCreateRequestDTO.builder()
                    .code("early2026") // lowercase — should be normalized to upper
                    .type(DiscountType.PERCENT)
                    .amount(new BigDecimal("20"))
                    .description("Early adopter Q2 2026")
                    .build();
            when(discountCodeRepository.findByCodeIgnoreCase("EARLY2026"))
                    .thenReturn(Optional.empty());
            DiscountCode saved = buildCode("EARLY2026", DiscountType.PERCENT,
                    new BigDecimal("20"), null, null, null);
            saved.setCreatedBy(admin);
            when(discountCodeRepository.save(any())).thenReturn(saved);

            var result = service.create(req, admin);

            assertThat(result).isNotNull();
            // verify code was normalized to upper-case before save
            verify(discountCodeRepository).save(argThat(dc -> "EARLY2026".equals(dc.getCode())));
        }
    }

    // ==================== applyCode() ====================

    @Nested
    @DisplayName("applyCode()")
    class ApplyTests {

        @Test
        @DisplayName("Valid code → DiscountUsage persisted + currentUses incremented")
        void validCode_persistsUsage() {
            DiscountCode dc = buildCode("BETA50", DiscountType.FIXED, new BigDecimal("5000"),
                    null, null, null);
            dc.setId(10L);
            when(discountCodeRepository.findByCodeForUpdate("BETA50"))
                    .thenReturn(Optional.of(dc));
            when(discountUsageRepository.existsByDiscountCodeAndCompany(dc, company))
                    .thenReturn(false);
            when(discountUsageRepository.save(any())).thenAnswer(i -> i.getArgument(0));
            when(discountCodeRepository.save(any())).thenReturn(dc);

            DiscountValidationResponseDTO result = service.applyCode("BETA50", PLAN_PRICE, company);

            assertThat(result.isApplied()).isTrue();
            verify(discountUsageRepository).save(any());
            verify(discountCodeRepository).save(dc);
        }

        @Test
        @DisplayName("Invalid code in applyCode() → throws IllegalArgumentException")
        void invalidCode_throws() {
            when(discountCodeRepository.findByCodeForUpdate("EXPIRED"))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.applyCode("EXPIRED", PLAN_PRICE, company))
                    .isInstanceOf(IllegalArgumentException.class);
        }
    }

    // ==================== FIX-1 (P2 applicablePlans) ====================

    @Nested
    @DisplayName("applicablePlans (P2 plan-scoping — FIX-1 2026-04-24)")
    class ApplicablePlansTests {

        @Test
        @DisplayName("Code scoped to PRO plans, owner on ASISTENTE → rejected with plan message")
        void planScoped_ownerOnDifferentPlan_rejected() {
            // Code restricted to ESENCIAL only; company is on ASISTENTE.
            DiscountCode dc = buildCode("ESENCIALDEAL", DiscountType.PERCENT, new BigDecimal("10"),
                    null, null, null);
            dc.setApplicablePlans("ESENCIAL");
            when(discountCodeRepository.findByCodeIgnoreCase("ESENCIALDEAL"))
                    .thenReturn(Optional.of(dc));

            // company.subscriptionPlan = ASISTENTE (set in setUp)
            DiscountValidationResponseDTO result = service.validate("ESENCIALDEAL", PLAN_PRICE, company);

            assertThat(result.isApplied()).isFalse();
            assertThat(result.getReason()).contains("ASISTENTE");
        }

        @Test
        @DisplayName("Code scoped to ASISTENTE, owner on ASISTENTE → accepted")
        void planScoped_ownerOnMatchingPlan_accepted() {
            DiscountCode dc = buildCode("ASISTENTEDEAL", DiscountType.PERCENT, new BigDecimal("15"),
                    null, null, null);
            dc.setApplicablePlans("ASISTENTE");
            when(discountCodeRepository.findByCodeIgnoreCase("ASISTENTEDEAL"))
                    .thenReturn(Optional.of(dc));
            when(discountUsageRepository.existsByDiscountCodeAndCompany(dc, company))
                    .thenReturn(false);

            DiscountValidationResponseDTO result = service.validate("ASISTENTEDEAL", PLAN_PRICE, company);

            assertThat(result.isApplied()).isTrue();
        }

        @Test
        @DisplayName("Code with null applicablePlans applies to all plans")
        void noPlansRestriction_appliesToAllPlans() {
            DiscountCode dc = buildCode("ALLPLANS", DiscountType.PERCENT, new BigDecimal("20"),
                    null, null, null);
            dc.setApplicablePlans(null); // null = all plans
            when(discountCodeRepository.findByCodeIgnoreCase("ALLPLANS"))
                    .thenReturn(Optional.of(dc));
            when(discountUsageRepository.existsByDiscountCodeAndCompany(dc, company))
                    .thenReturn(false);

            DiscountValidationResponseDTO result = service.validate("ALLPLANS", PLAN_PRICE, company);

            assertThat(result.isApplied()).isTrue();
        }

        @Test
        @DisplayName("Code with multi-plan list, owner on one of them → accepted")
        void multiPlanList_ownerOnOneOfThem_accepted() {
            // Test company is ASISTENTE (setUp); code allows ESENCIAL and ASISTENTE
            DiscountCode dc = buildCode("MULTI", DiscountType.FIXED, new BigDecimal("5000"),
                    null, null, null);
            dc.setApplicablePlans("ESENCIAL,ASISTENTE");
            when(discountCodeRepository.findByCodeIgnoreCase("MULTI"))
                    .thenReturn(Optional.of(dc));
            when(discountUsageRepository.existsByDiscountCodeAndCompany(dc, company))
                    .thenReturn(false);

            DiscountValidationResponseDTO result = service.validate("MULTI", PLAN_PRICE, company);

            assertThat(result.isApplied()).isTrue();
        }

        @Test
        @DisplayName("create() with unknown plan name in applicablePlans → IllegalArgumentException")
        void create_unknownPlanName_throwsException() {
            DiscountCodeCreateRequestDTO req = DiscountCodeCreateRequestDTO.builder()
                    .code("BADPLAN")
                    .type(DiscountType.PERCENT)
                    .amount(new BigDecimal("10"))
                    .applicablePlans("ESENCIAL,UNKNOWNPLAN")
                    .build();
            when(discountCodeRepository.findByCodeIgnoreCase("BADPLAN"))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.create(req, admin))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("UNKNOWNPLAN");
        }
    }

    // ==================== FIX-2 (GAP-02 audit log) ====================

    @Nested
    @DisplayName("Audit log on delete + toggleActive (FIX-2 GAP-02 2026-04-24)")
    class AuditLogTests {

        @Test
        @DisplayName("delete() → adminAuditLogService.logWithDetails called with DELETE_DISCOUNT_CODE")
        void delete_callsAuditLog() {
            DiscountCode dc = buildCode("TODELETE", DiscountType.PERCENT, new BigDecimal("20"),
                    null, null, null);
            dc.setId(77L);
            when(discountCodeRepository.findById(77L)).thenReturn(Optional.of(dc));
            when(discountCodeRepository.save(any())).thenReturn(dc);
            doNothing().when(adminAuditLogService).logWithDetails(
                    any(), anyString(), anyString(), any(), any(Map.class), anyString());

            service.delete(77L, admin, "127.0.0.1");

            // Must log DELETE_DISCOUNT_CODE after successful soft-delete
            verify(adminAuditLogService).logWithDetails(
                    eq(admin),
                    eq("DELETE_DISCOUNT_CODE"),
                    eq("DISCOUNT_CODE"),
                    eq(77L),
                    any(Map.class),
                    eq("127.0.0.1"));
        }

        @Test
        @DisplayName("toggleActive() → adminAuditLogService.logWithDetails called with TOGGLE_DISCOUNT_CODE")
        void toggleActive_callsAuditLog() {
            DiscountCode dc = buildCode("TOTOGGLE", DiscountType.FIXED, new BigDecimal("3000"),
                    null, null, null);
            dc.setId(88L);
            when(discountCodeRepository.findById(88L)).thenReturn(Optional.of(dc));
            when(discountCodeRepository.save(any())).thenReturn(dc);
            doNothing().when(adminAuditLogService).logWithDetails(
                    any(), anyString(), anyString(), any(), any(Map.class), anyString());

            DiscountCodeResponseDTO result = service.toggleActive(88L, admin, "10.0.0.1");

            // Must log TOGGLE_DISCOUNT_CODE with before/after active state
            verify(adminAuditLogService).logWithDetails(
                    eq(admin),
                    eq("TOGGLE_DISCOUNT_CODE"),
                    eq("DISCOUNT_CODE"),
                    eq(88L),
                    any(Map.class),
                    eq("10.0.0.1"));
            // Toggle active=true → false
            assertThat(result.isActive()).isFalse();
        }
    }

    // ==================== helpers ====================

    private DiscountCode buildCode(String code, DiscountType type, BigDecimal amount,
                                    LocalDate validFrom, LocalDate validUntil, Integer maxUses) {
        return DiscountCode.builder()
                .id(1L)
                .code(code)
                .type(type)
                .amount(amount)
                .validFrom(validFrom)
                .validUntil(validUntil)
                .maxUses(maxUses)
                .currentUses(0)
                .active(true)
                .createdBy(admin)
                .build();
    }
}

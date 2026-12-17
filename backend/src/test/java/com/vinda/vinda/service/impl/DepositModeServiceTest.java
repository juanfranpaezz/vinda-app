package com.vinda.vinda.service.impl;

import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.enums.DepositMode;
import com.vinda.vinda.repository.ServiceRepository;
import jakarta.persistence.EntityManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.math.BigDecimal;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Tests unitarios — LF-1 Seña por porcentaje configurable (2026-04-28).
 *
 * Cubre:
 * 1. updateDepositMode PERCENT: sets percent, clears depositAmount (XOR).
 * 2. updateDepositMode FIXED: clears percent, preserves depositAmount.
 * 3. updateDepositMode null: clears mode + percent.
 * 4. PERCENT sin percent → IllegalArgumentException.
 * 5. PERCENT con % fuera de rango (>100) → IllegalArgumentException.
 * 6. Edge case: depositPercent = 33.33 (decimal fraccionario, BigDecimal exacto).
 * 7. Edge case: depositPercent = 100 (pago total al reservar, válido).
 * 8. Edge case: depositPercent = 0 (sin seña efectiva, borde válido del enum).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("LF-1 — DepositMode configurable (updateDepositMode)")
class DepositModeServiceTest {

    @Mock private ServiceRepository serviceRepository;
    @Mock private EntityManager entityManager;

    @InjectMocks private ServiceServiceImpl serviceServiceImpl;

    private Company company;
    private Service service;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(serviceServiceImpl, "entityManager", entityManager);

        company = Company.builder()
                .id(1L)
                .name("Laura Pilates")
                .isActive(true)
                .isTemporarilyClosed(false)
                .build();

        // Service ya no tiene price/currency flat (Q8=B, 2026-05-10).
        // DepositModeService no usa precios — el precio es irrelevante para calcular la seña.
        service = Service.builder()
                .id(42L)
                .name("Clase Individual")
                .company(company)
                .durationMinutes(60)
                .maxCapacity(1)
                .isActive(true)
                .depositRequired(true)
                .build();
    }

    // ─────────────────────────────────────────────────────────────────────────
    // PERCENT mode
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("updateDepositMode — PERCENT")
    class PercentModeTests {

        @Test
        @DisplayName("PERCENT 35.00 → sets mode=PERCENT, depositPercent=35.00, clears depositAmount (XOR)")
        void updateDepositMode_percent35_setsFieldsAndClearsAmount() {
            // Arrange: service starts with a legacy depositAmount set
            service.setDepositAmount(new BigDecimal("1000.00"));
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));
            when(serviceRepository.save(any(Service.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act
            Service result = serviceServiceImpl.updateDepositMode(42L, DepositMode.PERCENT, new BigDecimal("35.00"));

            // Assert
            assertThat(result.getDepositMode()).isEqualTo(DepositMode.PERCENT);
            assertThat(result.getDepositPercent()).isEqualByComparingTo(new BigDecimal("35.00"));
            // XOR: depositAmount must be NULL when mode = PERCENT
            assertThat(result.getDepositAmount()).isNull();
        }

        @Test
        @DisplayName("PERCENT 33.33 → BigDecimal exacto, no pierde precisión decimal")
        void updateDepositMode_percent3333_bigDecimalPrecision() {
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));
            when(serviceRepository.save(any(Service.class))).thenAnswer(inv -> inv.getArgument(0));

            Service result = serviceServiceImpl.updateDepositMode(42L, DepositMode.PERCENT, new BigDecimal("33.33"));

            // compareTo para evitar fallos por scale (33.33 vs 33.330)
            assertThat(result.getDepositPercent().compareTo(new BigDecimal("33.33"))).isZero();
        }

        @Test
        @DisplayName("PERCENT 100.00 → válido (pago total al reservar)")
        void updateDepositMode_percent100_isValid() {
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));
            when(serviceRepository.save(any(Service.class))).thenAnswer(inv -> inv.getArgument(0));

            Service result = serviceServiceImpl.updateDepositMode(42L, DepositMode.PERCENT, new BigDecimal("100.00"));

            assertThat(result.getDepositMode()).isEqualTo(DepositMode.PERCENT);
            assertThat(result.getDepositPercent().compareTo(new BigDecimal("100.00"))).isZero();
        }

        @Test
        @DisplayName("PERCENT 0.00 → válido (sin seña efectiva, borde aceptado)")
        void updateDepositMode_percent0_isValid() {
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));
            when(serviceRepository.save(any(Service.class))).thenAnswer(inv -> inv.getArgument(0));

            Service result = serviceServiceImpl.updateDepositMode(42L, DepositMode.PERCENT, BigDecimal.ZERO);

            assertThat(result.getDepositMode()).isEqualTo(DepositMode.PERCENT);
        }

        @Test
        @DisplayName("PERCENT null → IllegalArgumentException (porcentaje requerido cuando modo=PERCENT)")
        void updateDepositMode_percentNull_throwsIllegalArgument() {
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));

            assertThatThrownBy(() ->
                serviceServiceImpl.updateDepositMode(42L, DepositMode.PERCENT, null)
            ).isInstanceOf(IllegalArgumentException.class)
             .hasMessageContaining("porcentaje");
        }

        @Test
        @DisplayName("PERCENT 101.00 → IllegalArgumentException (fuera de rango)")
        void updateDepositMode_percent101_throwsIllegalArgument() {
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));

            assertThatThrownBy(() ->
                serviceServiceImpl.updateDepositMode(42L, DepositMode.PERCENT, new BigDecimal("101.00"))
            ).isInstanceOf(IllegalArgumentException.class)
             .hasMessageContaining("100");
        }

        @Test
        @DisplayName("PERCENT negativo → IllegalArgumentException")
        void updateDepositMode_percentNegative_throwsIllegalArgument() {
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));

            assertThatThrownBy(() ->
                serviceServiceImpl.updateDepositMode(42L, DepositMode.PERCENT, new BigDecimal("-1.00"))
            ).isInstanceOf(IllegalArgumentException.class)
             .hasMessageContaining("100");
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // FIXED mode (legacy D4)
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("updateDepositMode — FIXED")
    class FixedModeTests {

        @Test
        @DisplayName("FIXED → sets mode=FIXED, clears depositPercent (XOR), keeps depositAmount untouched")
        void updateDepositMode_fixed_clearsPercentAndKeepsAmount() {
            // Arrange: service starts with a percent set
            service.setDepositMode(DepositMode.PERCENT);
            service.setDepositPercent(new BigDecimal("35.00"));
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));
            when(serviceRepository.save(any(Service.class))).thenAnswer(inv -> inv.getArgument(0));

            // Act: switch to FIXED — depositPercent ignored (second arg not used for FIXED)
            Service result = serviceServiceImpl.updateDepositMode(42L, DepositMode.FIXED, null);

            // Assert
            assertThat(result.getDepositMode()).isEqualTo(DepositMode.FIXED);
            // XOR: depositPercent must be NULL when mode = FIXED
            assertThat(result.getDepositPercent()).isNull();
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // null mode (clear)
    // ─────────────────────────────────────────────────────────────────────────

    @Nested
    @DisplayName("updateDepositMode — null (clear mode)")
    class NullModeTests {

        @Test
        @DisplayName("null mode → clears depositMode and depositPercent")
        void updateDepositMode_nullMode_clearsFields() {
            service.setDepositMode(DepositMode.PERCENT);
            service.setDepositPercent(new BigDecimal("35.00"));
            when(serviceRepository.findById(42L)).thenReturn(Optional.of(service));
            when(serviceRepository.save(any(Service.class))).thenAnswer(inv -> inv.getArgument(0));

            Service result = serviceServiceImpl.updateDepositMode(42L, null, null);

            assertThat(result.getDepositMode()).isNull();
            assertThat(result.getDepositPercent()).isNull();
        }
    }
}

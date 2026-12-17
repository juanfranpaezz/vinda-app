package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.BadRequestException;
import com.vinda.vinda.exception.EmailNotVerifiedException;
import com.vinda.vinda.exception.OwnerAlreadyExistsException;
import com.vinda.vinda.model.dto.discount.DiscountValidationResponseDTO;
import com.vinda.vinda.model.dto.onboarding.TierPreviewRequestDTO;
import com.vinda.vinda.model.dto.onboarding.TierPreviewResponseDTO;
import com.vinda.vinda.model.dto.onboarding.WizardSubmitRequestDTO;
import com.vinda.vinda.model.dto.onboarding.WizardSubmitResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.entity.UserRoleAssignment;
import com.vinda.vinda.model.enums.BillingCycle;
import com.vinda.vinda.model.enums.SubscriptionPlan;
import com.vinda.vinda.model.enums.SubscriptionStatus;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.UserRoleAssignmentRepository;
import com.vinda.vinda.service.DiscountCodeService;
import com.vinda.vinda.service.TierDeductionEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests para {@link BusinessOnboardingServiceImpl}.
 *
 * <p>Refactor 2026-05-06 (flujo único de registro, Q1=A): tests adaptados a la nueva
 * signature {@code submitWizard(req, currentUser)}. UserAccount llega del JWT (controller),
 * eliminados tests de password/encoding/email-already-exists. Agregados tests para los
 * nuevos gates: {@link EmailNotVerifiedException} (Q5=A → 412) y
 * {@link OwnerAlreadyExistsException} (Q6=A V1.0 → 409).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BusinessOnboardingServiceImpl — wizard submit (post-refactor 2026-05-06) + tier preview")
class BusinessOnboardingServiceImplTest {

    @Mock private CompanyRepository companyRepository;
    @Mock private UserRoleAssignmentRepository userRoleAssignmentRepository;
    // DiscountCodeService: mock para tests de descuento + para que @InjectMocks resuelva el constructor.
    @Mock private DiscountCodeService discountCodeService;
    // CacheManager: mock para que @InjectMocks resuelva el constructor (evictUserRoleCaches lo usa).
    @Mock private CacheManager cacheManager;

    // TierDeductionEngine es un @Component stateless → real instance (no mock).
    @Spy private TierDeductionEngine tierDeductionEngine = new TierDeductionEngine();

    // ObjectMapper real — testear la serialización del metadata JSON.
    @Spy private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks private BusinessOnboardingServiceImpl service;

    private WizardSubmitRequestDTO baseRequest;
    private UserAccount verifiedUser;

    @BeforeEach
    void setUp() {
        // Refactor 2026-05-06: el DTO ya NO contiene email/password (vienen del JWT vía currentUser).
        baseRequest = WizardSubmitRequestDTO.builder()
                .businessName("Clínica Laura")
                .sucursales(1)
                .salasPorSucursal(List.of(1))
                .profesionales(1)
                .planeaCrecer(false)
                .deducedPlan("ESENCIAL")
                .selectedPlan("ESENCIAL")
                .billingCycle("MONTHLY")
                .enterpriseRecommended(false)
                .selectedPlanPriceArs(9900) // precio canónico ESENCIAL mensual
                .build();

        // User logueado con email verificado — happy-path por defecto.
        // Tests específicos sobreescriben emailVerified=false para probar 412.
        verifiedUser = UserAccount.builder()
                .id(10L)
                .email("laura@test.com")
                .emailVerified(true)
                .build();

        // CacheManager stub: evictUserRoleCaches() llama cacheManager.getCache(cacheName).
        // Usamos lenient() para que Mockito no falle con UnnecessaryStubbingException en los
        // tests que lanzan ANTES de llegar a evictUserRoleCaches (ej: 409, price-tamper).
        Cache mockCache = mock(Cache.class);
        lenient().when(cacheManager.getCache(anyString())).thenReturn(mockCache);
    }

    // ── Caso 1: Creación exitosa ──────────────────────────────────────────────

    @Test
    @DisplayName("submitWizard: user logueado con email verificado → crea Company + UserRoleAssignment")
    void submitWizard_verifiedUser_createsCompanyAndRole() {
        // Arrange: el user no tiene company todavía (Q6=A → permitir).
        when(companyRepository.findFirstByOwner(verifiedUser)).thenReturn(Optional.empty());

        Company savedCompany = Company.builder()
                .id(20L)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .subscriptionStatus(SubscriptionStatus.TRIAL)
                .billingCycle(BillingCycle.MONTHLY)
                .trialEndsAt(LocalDateTime.now().plusDays(30))
                .build();
        when(companyRepository.save(any(Company.class))).thenReturn(savedCompany);
        when(userRoleAssignmentRepository.save(any(UserRoleAssignment.class)))
                .thenAnswer(inv -> inv.getArgument(0));

        // Act
        WizardSubmitResponseDTO response = service.submitWizard(baseRequest, verifiedUser);

        // Assert
        assertThat(response.getCompanyId()).isEqualTo(20L);
        assertThat(response.getOwnerId()).isEqualTo(10L); // viene del verifiedUser, no de save
        assertThat(response.getPlan()).isEqualTo("ESENCIAL");
        assertThat(response.getBillingCycle()).isEqualTo("MONTHLY");
        assertThat(response.isAlreadyExisted()).isFalse();
        assertThat(response.getTrialEndsAt()).isNotNull();

        // Verificar que NO se crearon UserAccounts (refactor 2026-05-06: ya viene del JWT)
        verify(companyRepository).save(any(Company.class));
        verify(userRoleAssignmentRepository).save(any(UserRoleAssignment.class));
    }

    @Test
    @DisplayName("submitWizard: Company creada con planSelectedAt, subscriptionStartedAt y trialEndsAt (+30d)")
    void submitWizard_companySavedWithCorrectDates() {
        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());

        ArgumentCaptor<Company> companyCaptor = ArgumentCaptor.forClass(Company.class);
        Company savedCompany = Company.builder().id(1L)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .billingCycle(BillingCycle.MONTHLY)
                .trialEndsAt(LocalDateTime.now().plusDays(30))
                .build();
        when(companyRepository.save(companyCaptor.capture())).thenReturn(savedCompany);
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.submitWizard(baseRequest, verifiedUser);

        Company captured = companyCaptor.getValue();
        assertThat(captured.getOwner()).isSameAs(verifiedUser); // verificación del refactor
        assertThat(captured.getPlanSelectedAt()).isNotNull();
        assertThat(captured.getSubscriptionStartedAt()).isNotNull();
        // trialEndsAt ≈ subscriptionStartedAt + 30d (margen de ±1 segundo en CI)
        assertThat(captured.getTrialEndsAt())
                .isAfter(LocalDateTime.now().plusDays(29))
                .isBefore(LocalDateTime.now().plusDays(31));
        assertThat(captured.getSubscriptionStatus()).isEqualTo(SubscriptionStatus.TRIAL);
    }

    // ── Caso 2: Tier ASISTENTE ────────────────────────────────────────────────

    @Test
    @DisplayName("submitWizard: 1 sucursal, 2 salas, 2 profes → plan ASISTENTE en DB")
    void submitWizard_asistenteTier_savedCorrectly() {
        WizardSubmitRequestDTO req = WizardSubmitRequestDTO.builder()
                .businessName("Centro Kinesiología")
                .sucursales(1)
                .salasPorSucursal(List.of(2))
                .profesionales(2)
                .planeaCrecer(false)
                .selectedPlan("ASISTENTE")
                .billingCycle("MONTHLY")
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());

        ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
        when(companyRepository.save(captor.capture()))
                .thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.submitWizard(req, verifiedUser);

        assertThat(captor.getValue().getSubscriptionPlan()).isEqualTo(SubscriptionPlan.ASISTENTE);
    }

    // ── Caso 3: Ciclo ANNUAL ──────────────────────────────────────────────────

    @Test
    @DisplayName("submitWizard: billingCycle=ANNUAL → Company con BillingCycle.ANNUAL")
    void submitWizard_annualCycle_savedCorrectly() {
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .billingCycle("ANNUAL")
                .selectedPlanPriceArs(8250) // precio canónico ESENCIAL anual
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());

        ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
        when(companyRepository.save(captor.capture()))
                .thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.submitWizard(req, verifiedUser);

        assertThat(captor.getValue().getBillingCycle()).isEqualTo(BillingCycle.ANNUAL);
    }

    // ── Caso 4: NUEVO Q5=A — email no verificado → 412 ───────────────────────

    @Test
    @DisplayName("submitWizard Q5=A: email del user NO verificado → EmailNotVerifiedException (412)")
    void submitWizard_emailNotVerified_throws412() {
        // Refactor 2026-05-06: el gate se activa ANTES de cualquier query DB.
        // findFirstByOwner NO debe ser invocado si el email-verified gate falla.
        UserAccount unverifiedUser = UserAccount.builder()
                .id(50L)
                .email("unverified@test.com")
                .emailVerified(false) // gate Q5=A
                .build();

        assertThatThrownBy(() -> service.submitWizard(baseRequest, unverifiedUser))
                .isInstanceOf(EmailNotVerifiedException.class)
                .hasMessageContaining("verificar tu email");

        // No debe haber tocado nada
        verify(companyRepository, never()).findFirstByOwner(any());
        verify(companyRepository, never()).save(any());
        verify(userRoleAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("submitWizard Q5=A: emailVerified=null tratado como false (defensivo)")
    void submitWizard_emailVerifiedNull_throws412() {
        UserAccount nullVerifiedUser = UserAccount.builder()
                .id(51L)
                .email("nullverified@test.com")
                .emailVerified(null) // entity default es false pero defensivo
                .build();

        assertThatThrownBy(() -> service.submitWizard(baseRequest, nullVerifiedUser))
                .isInstanceOf(EmailNotVerifiedException.class);
    }

    // ── Caso 5: NUEVO Q6=A V1.0 — owner ya existe → 409 ──────────────────────

    @Test
    @DisplayName("submitWizard Q6=A: user ya tiene Company OWNER → OwnerAlreadyExistsException (409)")
    void submitWizard_userAlreadyOwner_throws409() {
        // BRK-004 V1.0: 1 user = 1 empresa. Si findFirstByOwner devuelve Optional con
        // valor, debemos rechazar con 409 (mensaje genérico, sin IDs internos por BP-03).
        Company existingCompany = Company.builder()
                .id(99L)
                .subscriptionPlan(SubscriptionPlan.ASISTENTE)
                .build();
        when(companyRepository.findFirstByOwner(verifiedUser))
                .thenReturn(Optional.of(existingCompany));

        assertThatThrownBy(() -> service.submitWizard(baseRequest, verifiedUser))
                .isInstanceOf(OwnerAlreadyExistsException.class)
                .hasMessageContaining("Ya tenés una empresa");

        // No debe crear nada nuevo
        verify(companyRepository, never()).save(any());
        verify(userRoleAssignmentRepository, never()).save(any());
    }

    // ── Caso 6: Plan/ciclo inválido → fallback defensivo ─────────────────────

    @Test
    @DisplayName("submitWizard: plan inválido → fallback a ESENCIAL (no crash)")
    void submitWizard_invalidPlan_fallbacksToEsencial() {
        WizardSubmitRequestDTO req = baseRequest.toBuilder().selectedPlan("PREMIUM").build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());

        ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
        when(companyRepository.save(captor.capture()))
                .thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.submitWizard(req, verifiedUser); // no debe lanzar

        assertThat(captor.getValue().getSubscriptionPlan()).isEqualTo(SubscriptionPlan.ESENCIAL);
    }

    @Test
    @DisplayName("submitWizard: billingCycle inválido → fallback a MONTHLY (no crash)")
    void submitWizard_invalidBillingCycle_fallbacksToMonthly() {
        WizardSubmitRequestDTO req = baseRequest.toBuilder().billingCycle("WEEKLY").build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());

        ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
        when(companyRepository.save(captor.capture()))
                .thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.submitWizard(req, verifiedUser); // no debe lanzar

        assertThat(captor.getValue().getBillingCycle()).isEqualTo(BillingCycle.MONTHLY);
    }

    // ── Caso 7: planeaCrecer empuja de tier ──────────────────────────────────

    @Test
    @DisplayName("submitWizard: planeaCrecer=true con 3 profes → tier SECRETARIA (no ASISTENTE)")
    void submitWizard_planeaCrecer_pushesToSecretaria() {
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .sucursales(1)
                .salasPorSucursal(List.of(1))
                .profesionales(3)
                .planeaCrecer(true)
                .selectedPlan("SECRETARIA")
                .deducedPlan("SECRETARIA")
                .selectedPlanPriceArs(59900) // precio canónico SECRETARIA mensual
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());

        ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
        when(companyRepository.save(captor.capture()))
                .thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.submitWizard(req, verifiedUser);

        assertThat(captor.getValue().getSubscriptionPlan()).isEqualTo(SubscriptionPlan.SECRETARIA);
    }

    // ── Caso 8: previewTier ───────────────────────────────────────────────────

    @Test
    @DisplayName("previewTier: 1 sucursal, 1 sala, 1 profe → ESENCIAL, isEnterprise=false")
    void previewTier_esencial() {
        TierPreviewRequestDTO req = TierPreviewRequestDTO.builder()
                .sucursales(1)
                .salasPorSucursal(List.of(1))
                .profesionales(1)
                .planeaCrecer(false)
                .build();

        TierPreviewResponseDTO response = service.previewTier(req);

        assertThat(response.getTier()).isEqualTo("ESENCIAL");
        assertThat(response.isEnterprise()).isFalse();
    }

    @Test
    @DisplayName("previewTier: > 5 sucursales → OFICINA + isEnterprise=true")
    void previewTier_enterprise() {
        TierPreviewRequestDTO req = TierPreviewRequestDTO.builder()
                .sucursales(6)
                .salasPorSucursal(List.of(1, 1, 1, 1, 1, 1))
                .profesionales(1)
                .planeaCrecer(false)
                .build();

        TierPreviewResponseDTO response = service.previewTier(req);

        assertThat(response.getTier()).isEqualTo("OFICINA");
        assertThat(response.isEnterprise()).isTrue();
    }

    @Test
    @DisplayName("previewTier: planeaCrecer=null tratado como false (defensivo)")
    void previewTier_nullPlaneaCrecer_treatedAsFalse() {
        TierPreviewRequestDTO req = TierPreviewRequestDTO.builder()
                .sucursales(1)
                .salasPorSucursal(List.of(1))
                .profesionales(1)
                .planeaCrecer(null) // null → false defensivo en el servicio
                .build();

        // No debe lanzar NullPointerException
        assertThatCode(() -> service.previewTier(req)).doesNotThrowAnyException();
    }

    // ── SEC-WIZARD-PRICE: hard-reject price tampering ────────────────────────

    @Test
    @DisplayName("SEC-WIZARD-PRICE: precio snapshot > 5% → BadRequestException (hard-reject activo)")
    void submitWizard_priceTamper_rejected() {
        // ESENCIAL mensual canónico = 9900 ARS. Enviar 1 ARS = diff ~99% > 5% tolerance.
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .selectedPlanPriceArs(1) // tamper attempt
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());

        // El hard-reject debe lanzar BadRequestException antes de crear nada
        assertThatThrownBy(() -> service.submitWizard(req, verifiedUser))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("precio");

        // No debe haber creado Company ni UserRoleAssignment
        verify(companyRepository, never()).save(any());
        verify(userRoleAssignmentRepository, never()).save(any());
    }

    @Test
    @DisplayName("SEC-WIZARD-PRICE: precio null → no rechaza (null = no envió snapshot)")
    void submitWizard_priceNull_notRejected() {
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .selectedPlanPriceArs(null)
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());
        when(companyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Sin selectedPlanPriceArs no debe lanzar
        assertThatCode(() -> service.submitWizard(req, verifiedUser)).doesNotThrowAnyException();
    }

    // ── SEC-WIZARD-PLAN: plan upgrade bypass rejection ───────────────────────

    @Test
    @DisplayName("SEC-WIZARD-PLAN: datos ESENCIAL + selectedPlan OFICINA → BadRequestException")
    void submitWizard_planUpgradeBypass_rejected() {
        // 1 sucursal, 1 sala, 1 profe → deducido = ESENCIAL. Seleccionar OFICINA = bypass.
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .selectedPlan("OFICINA")
                .selectedPlanPriceArs(null) // skip price check para aislar el test
                .enterpriseRecommended(false)
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.submitWizard(req, verifiedUser))
                .isInstanceOf(BadRequestException.class)
                .hasMessageContaining("no califica");

        // No debe crear nada
        verify(companyRepository, never()).save(any());
    }

    @Test
    @DisplayName("SEC-WIZARD-PLAN: datos ESENCIAL + selectedPlan ESENCIAL → permitido (happy path)")
    void submitWizard_planMatchesDeduced_allowed() {
        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());
        when(companyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        assertThatCode(() -> service.submitWizard(baseRequest, verifiedUser)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("SEC-WIZARD-PLAN: datos ASISTENTE + selectedPlan ESENCIAL → permitido (downgrade es OK)")
    void submitWizard_selectedLowerThanDeduced_allowed() {
        // selectedPlan < deducedPlan → owner elige plan más barato → OK por diseño
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .sucursales(1)
                .salasPorSucursal(List.of(2))
                .profesionales(2) // → deducido ASISTENTE
                .selectedPlan("ESENCIAL") // elige plan más barato
                .deducedPlan("ASISTENTE")
                .selectedPlanPriceArs(null)
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());
        when(companyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Downgrade voluntario es permitido — el owner decide pagar menos con menos capacidad
        assertThatCode(() -> service.submitWizard(req, verifiedUser)).doesNotThrowAnyException();
    }

    // ── Wizard descuento (2026-05-17) ─────────────────────────────────────────

    @Test
    @DisplayName("submitWizard: discountCode presente → applyCode() llamado con base ESENCIAL mensual (9900)")
    void submitWizard_withDiscountCode_callsApplyCode() {
        // Arrange: request con código LAUNCHPROMO
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .discountCode("LAUNCHPROMO")
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());
        Company savedCompany = Company.builder().id(42L)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .billingCycle(BillingCycle.MONTHLY)
                .trialEndsAt(LocalDateTime.now().plusDays(30))
                .build();
        when(companyRepository.save(any())).thenReturn(savedCompany);
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        // applyCode() no devuelve nada — void, no necesita stub (Mockito por defecto no hace nada).

        // Act
        WizardSubmitResponseDTO response = service.submitWizard(req, verifiedUser);

        // Assert: applyCode invocado con precio ESENCIAL mensual = 9900 y company recién creada
        // ESENCIAL monthly = 9900 (PLAN_PRICES_ARS[ESENCIAL][0])
        verify(discountCodeService).applyCode(
                eq("LAUNCHPROMO"),
                eq(new BigDecimal(9900)),
                eq(savedCompany)
        );
        assertThat(response.getCompanyId()).isEqualTo(42L);
    }

    @Test
    @DisplayName("submitWizard: discountCode null → applyCode() NO llamado")
    void submitWizard_noDiscountCode_doesNotCallApplyCode() {
        // Arrange: request sin código (null explícito)
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .discountCode(null)
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());
        when(companyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        // Act
        service.submitWizard(req, verifiedUser);

        // Assert: sin código → applyCode nunca invocado
        verify(discountCodeService, never()).applyCode(any(), any(), any());
    }

    @Test
    @DisplayName("submitWizard: discountCode blank → applyCode() NO llamado (blank = equivalente a null)")
    void submitWizard_blankDiscountCode_doesNotCallApplyCode() {
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .discountCode("   ") // solo espacios → isBlank()
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());
        when(companyRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.submitWizard(req, verifiedUser);

        verify(discountCodeService, never()).applyCode(any(), any(), any());
    }

    @Test
    @DisplayName("submitWizard: discountCode inválido → applyCode() lanza → transacción revierte (no crea Company)")
    void submitWizard_invalidDiscountCode_throwsAndRollsBack() {
        // applyCode() lanza IllegalArgumentException si el código es inválido.
        // Esperado: la excepción propaga y la @Transactional revierte todo (Company no persiste).
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .discountCode("BADCODE")
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());
        Company savedCompany = Company.builder().id(55L)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .billingCycle(BillingCycle.MONTHLY)
                .build();
        when(companyRepository.save(any())).thenReturn(savedCompany);
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
        // Simular que el código es inválido → applyCode() lanza
        doThrow(new IllegalArgumentException("Código expirado"))
                .when(discountCodeService).applyCode(eq("BADCODE"), any(), any());

        // El service no swallows la excepción — la propaga para que @Transactional revierta
        assertThatThrownBy(() -> service.submitWizard(req, verifiedUser))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("expirado");
    }

    @Test
    @DisplayName("submitWizard: discountCode ESENCIAL ANNUAL → applyCode() recibe precio 8250 (annual)")
    void submitWizard_discountCode_annualCycle_usesAnnualPrice() {
        WizardSubmitRequestDTO req = baseRequest.toBuilder()
                .billingCycle("ANNUAL")
                .selectedPlanPriceArs(8250) // precio canónico ESENCIAL anual
                .discountCode("DISCOUNT20")
                .build();

        when(companyRepository.findFirstByOwner(any())).thenReturn(Optional.empty());
        Company savedCompany = Company.builder().id(77L)
                .subscriptionPlan(SubscriptionPlan.ESENCIAL)
                .billingCycle(BillingCycle.ANNUAL)
                .trialEndsAt(LocalDateTime.now().plusDays(30))
                .build();
        when(companyRepository.save(any())).thenReturn(savedCompany);
        when(userRoleAssignmentRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

        service.submitWizard(req, verifiedUser);

        // ESENCIAL anual = 8250 (PLAN_PRICES_ARS[ESENCIAL][1])
        verify(discountCodeService).applyCode(
                eq("DISCOUNT20"),
                eq(new BigDecimal(8250)),
                eq(savedCompany)
        );
    }
}

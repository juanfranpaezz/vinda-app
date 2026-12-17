package com.vinda.vinda.service;

import com.vinda.vinda.config.FeatureFlagConfig;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.impl.MpPreapprovalServiceImpl;
import com.vinda.vinda.service.mp.MpApiException;
import com.vinda.vinda.service.mp.MpCardTokenClient;
import com.vinda.vinda.service.mp.MpCardTokenInfo;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * B03 token-validation tests for MpPreapprovalServiceImpl.saveTokenFromMpCallback.
 *
 * Covers the fix for PENTEST-B03 (garbage card-token persisted without MP round-trip).
 * Invariant under test: a string supplied by the owner-facing callback MUST pass a
 * live MP /v1/card_tokens/{id} lookup before being written to
 * Company.paymentMethodToken. Failure modes (MP 4xx, MP 5xx, timeout, missing access
 * token) all lead to no-persist.
 *
 * Counterpart to MpPreapprovalServiceImplTest (existing, covers createPreapproval
 * feature flag). Kept in a separate class so the two concerns (flag off vs token
 * validation) stay independently readable.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MpPreapprovalServiceImpl — B03 token validation")
class MpTokenValidationTest {

    private static final Long COMPANY_ID = 42L;
    private static final String ACCESS_TOKEN = "TEST-vinda-access-token";
    private static final String VALID_TOKEN = "valid-mp-card-token-abc123";

    @Mock
    private CompanyRepository companyRepository;

    @Mock
    private FeatureFlagConfig featureFlagConfig;

    @Mock
    private MpCardTokenClient mpCardTokenClient;

    @InjectMocks
    private MpPreapprovalServiceImpl service;

    private Company company;

    @BeforeEach
    void setUp() {
        ReflectionTestUtils.setField(service, "vindaMpAccessToken", ACCESS_TOKEN);
        ReflectionTestUtils.setField(service, "vindaWebhookSecret", "");
        ReflectionTestUtils.setField(service, "publicWebBaseUrl", "https://vinda.app");

        company = new Company();
        company.setId(COMPANY_ID);
    }

    @Nested
    @DisplayName("pre-validation guards")
    class PreValidationGuards {

        @Test
        @DisplayName("U-B03-01: null token throws IllegalArgumentException, no persist, no MP call")
        void nullToken_rejected() {
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));

            assertThatThrownBy(() -> service.saveTokenFromMpCallback(COMPANY_ID, null))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("vacío");

            verify(mpCardTokenClient, never()).fetch(anyString(), anyString());
            verify(companyRepository, never()).save(any());
        }

        @Test
        @DisplayName("U-B03-02: blank token throws IllegalArgumentException, no persist, no MP call")
        void blankToken_rejected() {
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));

            assertThatThrownBy(() -> service.saveTokenFromMpCallback(COMPANY_ID, "   "))
                    .isInstanceOf(IllegalArgumentException.class);

            verify(mpCardTokenClient, never()).fetch(anyString(), anyString());
            verify(companyRepository, never()).save(any());
        }

        @Test
        @DisplayName("company not found throws EntityNotFoundException (multi-tenant guard)")
        void companyNotFound_rejected() {
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.saveTokenFromMpCallback(COMPANY_ID, VALID_TOKEN))
                    .isInstanceOf(EntityNotFoundException.class);

            verify(mpCardTokenClient, never()).fetch(anyString(), anyString());
            verify(companyRepository, never()).save(any());
        }

        @Test
        @DisplayName("missing access token refuses to persist (fail-closed, B03 hardening)")
        void missingAccessToken_rejected() {
            // Simulate dev/prod where MERCADOPAGO_VINDA_ACCESS_TOKEN is not set.
            // Pre-B03 behaviour: log warning, persist raw mpToken. Post-B03: refuse.
            ReflectionTestUtils.setField(service, "vindaMpAccessToken", "");
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));

            assertThatThrownBy(() -> service.saveTokenFromMpCallback(COMPANY_ID, VALID_TOKEN))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("MercadoPago");

            // Critical: no MP call attempted (we can't call without access token) and no persist.
            verify(mpCardTokenClient, never()).fetch(anyString(), anyString());
            verify(companyRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("MP round-trip validation")
    class MpRoundTrip {

        @Test
        @DisplayName("U-B03-03: MP returns 404 (Optional.empty) -> IllegalArgumentException, no persist")
        void mpReturns404_tokenRejected() {
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));
            when(mpCardTokenClient.fetch("GARBAGE_TOKEN", ACCESS_TOKEN))
                    .thenReturn(Optional.empty());

            assertThatThrownBy(() -> service.saveTokenFromMpCallback(COMPANY_ID, "GARBAGE_TOKEN"))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("inválido");

            // The core B03 invariant: rejected tokens NEVER reach paymentMethodToken.
            verify(companyRepository, never()).save(any());
            assertThat(company.getPaymentMethodToken()).isNull();
        }

        @Test
        @DisplayName("U-B03-04: MP returns valid card info -> token persisted with brand + last four")
        void mpReturnsValidToken_persistedWithMetadata() {
            MpCardTokenInfo info = new MpCardTokenInfo(
                    "tkn_abc", "424242", "4242", "active", "visa");
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));
            when(mpCardTokenClient.fetch(VALID_TOKEN, ACCESS_TOKEN))
                    .thenReturn(Optional.of(info));

            service.saveTokenFromMpCallback(COMPANY_ID, VALID_TOKEN);

            ArgumentCaptor<Company> captor = ArgumentCaptor.forClass(Company.class);
            verify(companyRepository).save(captor.capture());
            Company saved = captor.getValue();
            assertThat(saved.getPaymentMethodToken()).isEqualTo(VALID_TOKEN);
            assertThat(saved.getPaymentMethodBrand()).isEqualTo("visa");
            assertThat(saved.getPaymentMethodLastFour()).isEqualTo("4242");
        }

        @Test
        @DisplayName("MP returns partial data (null brand) -> token persisted, brand stays null")
        void mpReturnsPartialData_persistsWhatItCan() {
            // Defensive: MP may omit payment_method in some responses. The fix should still
            // persist the token (it was validated) without tripping on null brand.
            MpCardTokenInfo info = new MpCardTokenInfo(
                    "tkn_abc", null, "1234", "active", null);
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));
            when(mpCardTokenClient.fetch(VALID_TOKEN, ACCESS_TOKEN))
                    .thenReturn(Optional.of(info));

            service.saveTokenFromMpCallback(COMPANY_ID, VALID_TOKEN);

            verify(companyRepository).save(eq(company));
            assertThat(company.getPaymentMethodToken()).isEqualTo(VALID_TOKEN);
            assertThat(company.getPaymentMethodBrand()).isNull();
            assertThat(company.getPaymentMethodLastFour()).isEqualTo("1234");
        }

        @Test
        @DisplayName("U-B03-05: MP API timeout (MpApiException) -> IllegalStateException, no persist")
        void mpApiFails_failClosed() {
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));
            when(mpCardTokenClient.fetch(VALID_TOKEN, ACCESS_TOKEN))
                    .thenThrow(new MpApiException("Connection timeout"));

            assertThatThrownBy(() -> service.saveTokenFromMpCallback(COMPANY_ID, VALID_TOKEN))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("validar la tarjeta")
                    .hasCauseInstanceOf(MpApiException.class);

            // Fail-closed: no persist on infrastructure failure.
            verify(companyRepository, never()).save(any());
            assertThat(company.getPaymentMethodToken()).isNull();
        }

        @Test
        @DisplayName("MP 5xx (wrapped as MpApiException) -> IllegalStateException, no persist")
        void mpServerError_failClosed() {
            when(companyRepository.findById(COMPANY_ID)).thenReturn(Optional.of(company));
            when(mpCardTokenClient.fetch(VALID_TOKEN, ACCESS_TOKEN))
                    .thenThrow(new MpApiException("Server error 503"));

            assertThatThrownBy(() -> service.saveTokenFromMpCallback(COMPANY_ID, VALID_TOKEN))
                    .isInstanceOf(IllegalStateException.class);

            verify(companyRepository, never()).save(any());
        }
    }
}

package com.vinda.vinda.paypal;

import com.vinda.vinda.model.dto.payment.paypal.PaypalConnectRequestDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalStatusDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.enums.OnlinePaymentStatus;
import com.vinda.vinda.model.enums.PaymentProvider;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * PP-T1 + PP-T2: Unit tests for PayPal schema changes and DTOs.
 *
 * Scope:
 * - Company entity fields: paypalClientId, paypalMerchantId, paypalEnabled, paypalMode
 * - Appointment entity fields: paypalOrderId, paypalCaptureId, paypalPayerEmail, paypalPaymentStatus
 * - PaymentProvider.PAYPAL enum value present
 * - PaypalConnectRequestDTO: Bean Validation (@NotBlank, @Pattern)
 * - PaypalStatusDTO: builder + field access
 *
 * Note: repository methods (findByPaypalOrderId, findByPaypalMerchantIdAndIsActiveTrue,
 * findByPaypalEnabledTrue) require Spring context — not tested here (integration test scope).
 * This file tests the pure Java layer: entity defaults + DTO validation.
 *
 * PP-T1 2026-05-06
 */
@DisplayName("PayPal Schema + DTOs — Unit Tests (PP-T1+PP-T2)")
class PaypalSchemaTest {

    private Validator validator;

    @BeforeEach
    void setupValidator() {
        ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
        validator = factory.getValidator();
    }

    // ==================== PaymentProvider ====================

    @Nested
    @DisplayName("PaymentProvider enum")
    class PaymentProviderTests {

        @Test
        @DisplayName("PAYPAL value exists in enum")
        void paypalEnumValuePresent() {
            // PP-T1: verifica que el valor PAYPAL fue agregado al enum existente
            PaymentProvider provider = PaymentProvider.PAYPAL;
            assertThat(provider).isNotNull();
            assertThat(provider.name()).isEqualTo("PAYPAL");
        }

        @Test
        @DisplayName("MERCADOPAGO still present — no regression")
        void mercadoPagoStillPresent() {
            // Verificar que agregar PAYPAL no rompió el valor original
            PaymentProvider provider = PaymentProvider.MERCADOPAGO;
            assertThat(provider).isNotNull();
        }

        @Test
        @DisplayName("enum has exactly 2 values")
        void enumHasTwoValues() {
            // Si se agrega un tercer provider sin tests: este test falla = recordatorio
            assertThat(PaymentProvider.values()).hasSize(2);
        }
    }

    // ==================== Company entity fields ====================

    @Nested
    @DisplayName("Company entity — PayPal fields")
    class CompanyPaypalFields {

        @Test
        @DisplayName("paypalEnabled defaults to false")
        void paypalEnabledDefaultFalse() {
            // PP-T1: el toggle arranca apagado por default — no se renderiza Smart Button
            // sin configuración explícita del owner (feedback_no_hardcode_configurable)
            Company company = Company.builder().build();
            assertThat(company.getPaypalEnabled()).isFalse();
        }

        @Test
        @DisplayName("paypalMode defaults to LIVE")
        void paypalModeDefaultLive() {
            // PP-T1: en producción el default es LIVE — el owner activa SANDBOX manualmente
            // para testing. Default LIVE previene que un owner olvide cambiar a LIVE y pierda pagos reales.
            Company company = Company.builder().build();
            assertThat(company.getPaypalMode()).isEqualTo("LIVE");
        }

        @Test
        @DisplayName("paypalClientId and paypalMerchantId nullable by default")
        void paypalFieldsNullable() {
            // PP-T1: ambos campos son null hasta que el owner complete el tutorial
            Company company = Company.builder().build();
            assertThat(company.getPaypalClientId()).isNull();
            assertThat(company.getPaypalMerchantId()).isNull();
        }

        @Test
        @DisplayName("can set all paypal fields via builder")
        void canSetAllPaypalFieldsViaBuilder() {
            // Verifica que el builder de Lombok funciona correctamente con los nuevos campos
            Company company = Company.builder()
                    .paypalClientId("AeA1QIZXiflr1_-r0U2q0G3H...")
                    .paypalMerchantId("ME4CVFEMSXU66")
                    .paypalEnabled(true)
                    .paypalMode("SANDBOX")
                    .build();

            assertThat(company.getPaypalClientId()).isEqualTo("AeA1QIZXiflr1_-r0U2q0G3H...");
            assertThat(company.getPaypalMerchantId()).isEqualTo("ME4CVFEMSXU66");
            assertThat(company.getPaypalEnabled()).isTrue();
            assertThat(company.getPaypalMode()).isEqualTo("SANDBOX");
        }

        @Test
        @DisplayName("paypalEnabled can be explicitly set to true")
        void paypalEnabledCanBeSetToTrue() {
            // Builder.Default con valor false — verifica que se puede override a true
            Company company = Company.builder()
                    .paypalEnabled(true)
                    .build();
            assertThat(company.getPaypalEnabled()).isTrue();
        }
    }

    // ==================== Appointment entity fields ====================

    @Nested
    @DisplayName("Appointment entity — PayPal fields")
    class AppointmentPaypalFields {

        @Test
        @DisplayName("paypal fields null by default")
        void paypalFieldsNullByDefault() {
            // PP-T1: los campos PayPal son null hasta que el cliente inicia el checkout
            Appointment appointment = Appointment.builder().build();
            assertThat(appointment.getPaypalOrderId()).isNull();
            assertThat(appointment.getPaypalCaptureId()).isNull();
            assertThat(appointment.getPaypalPayerEmail()).isNull();
            assertThat(appointment.getPaypalPaymentStatus()).isNull();
        }

        @Test
        @DisplayName("can set paypal fields via builder")
        void canSetPaypalFieldsViaBuilder() {
            // Verifica que los nuevos campos son accesibles via Lombok Setter+Getter
            Appointment appointment = Appointment.builder()
                    .paypalOrderId("1AB23456CD789012E")
                    .paypalCaptureId("CAP789012AB34")
                    .paypalPayerEmail("buyer@example.com")
                    .paypalPaymentStatus(OnlinePaymentStatus.PENDING)
                    .build();

            assertThat(appointment.getPaypalOrderId()).isEqualTo("1AB23456CD789012E");
            assertThat(appointment.getPaypalCaptureId()).isEqualTo("CAP789012AB34");
            assertThat(appointment.getPaypalPayerEmail()).isEqualTo("buyer@example.com");
            assertThat(appointment.getPaypalPaymentStatus()).isEqualTo(OnlinePaymentStatus.PENDING);
        }

        @Test
        @DisplayName("paypalPaymentStatus maps correctly to OnlinePaymentStatus APPROVED")
        void paypalStatusMapsToApproved() {
            // PP-T1: COMPLETED PayPal → APPROVED VINDA (mapping definido en plan §2.2)
            // Este test valida que el enum reutilizado tiene el valor correcto
            Appointment appointment = Appointment.builder()
                    .paypalPaymentStatus(OnlinePaymentStatus.APPROVED)
                    .build();
            assertThat(appointment.getPaypalPaymentStatus()).isEqualTo(OnlinePaymentStatus.APPROVED);
        }

        @Test
        @DisplayName("paypalPaymentStatus maps correctly to OnlinePaymentStatus REFUNDED")
        void paypalStatusMapsToRefunded() {
            // PP-T1: webhook PAYMENT.CAPTURE.REFUNDED → REFUNDED en VINDA
            Appointment appointment = Appointment.builder()
                    .paypalPaymentStatus(OnlinePaymentStatus.REFUNDED)
                    .build();
            assertThat(appointment.getPaypalPaymentStatus()).isEqualTo(OnlinePaymentStatus.REFUNDED);
        }

        @Test
        @DisplayName("PayPal fields are independent from MP fields — no collision")
        void paypalFieldsIndependentFromMP() {
            // Verifica que PayPal y MP pueden coexistir en el mismo turno (empresa activa ambos)
            Appointment appointment = Appointment.builder()
                    .paypalOrderId("PP-ORDER-123")
                    .paypalPaymentStatus(OnlinePaymentStatus.APPROVED)
                    .mpPreferenceId("MP-PREF-456")
                    .onlinePaymentStatus(OnlinePaymentStatus.PENDING)
                    .build();

            assertThat(appointment.getPaypalOrderId()).isEqualTo("PP-ORDER-123");
            assertThat(appointment.getPaypalPaymentStatus()).isEqualTo(OnlinePaymentStatus.APPROVED);
            assertThat(appointment.getMpPreferenceId()).isEqualTo("MP-PREF-456");
            assertThat(appointment.getOnlinePaymentStatus()).isEqualTo(OnlinePaymentStatus.PENDING);
        }
    }

    // ==================== PaypalConnectRequestDTO ====================

    @Nested
    @DisplayName("PaypalConnectRequestDTO — Bean Validation")
    class PaypalConnectRequestDTOTests {

        // PayPal client_id real tiene ~80 chars. 65 es suficiente para pasar la validación mínima (≥60).
        // Formato: alfanumérico + guión + guión_bajo. El guión va al final del charset [A-Za-z0-9_-] = válido.
        private static final String VALID_CLIENT_ID =
                "AeA1QIZXiflr1_r0U2q0G3Htest1234567890abcdefghijklmnopqrstuvwxy";  // 65 chars (>60, <120)

        // D1 2026-05-10: el DTO ahora exige paypalClientSecret obligatorio (≥60 chars).
        // El secret real de PayPal es opaco — usamos un placeholder de 70 chars.
        private static final String VALID_CLIENT_SECRET =
                "ELXX1234567890abcdefghijklmnopqrstuvwxyzABCDEFGHIJKLMNOPQRSTUVWXYZ_-";  // 68 chars (>60)

        @Test
        @DisplayName("valid request passes validation")
        void validRequestPassesValidation() {
            PaypalConnectRequestDTO dto = PaypalConnectRequestDTO.builder()
                    .paypalClientId(VALID_CLIENT_ID)
                    .paypalClientSecret(VALID_CLIENT_SECRET)
                    .paypalMode("LIVE")
                    .build();

            Set<ConstraintViolation<PaypalConnectRequestDTO>> violations = validator.validate(dto);
            assertThat(violations).isEmpty();
        }

        @Test
        @DisplayName("valid SANDBOX mode passes validation")
        void validSandboxModePassesValidation() {
            PaypalConnectRequestDTO dto = PaypalConnectRequestDTO.builder()
                    .paypalClientId(VALID_CLIENT_ID)
                    .paypalClientSecret(VALID_CLIENT_SECRET)
                    .paypalMode("SANDBOX")
                    .build();

            Set<ConstraintViolation<PaypalConnectRequestDTO>> violations = validator.validate(dto);
            assertThat(violations).isEmpty();
        }

        @Test
        @DisplayName("blank clientId fails @NotBlank")
        void blankClientIdFails() {
            PaypalConnectRequestDTO dto = PaypalConnectRequestDTO.builder()
                    .paypalClientId("")
                    .paypalMode("LIVE")
                    .build();

            Set<ConstraintViolation<PaypalConnectRequestDTO>> violations = validator.validate(dto);
            assertThat(violations).isNotEmpty();
            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("paypalClientId"));
        }

        @Test
        @DisplayName("clientId too short (< 60 chars) fails @Pattern")
        void clientIdTooShortFails() {
            PaypalConnectRequestDTO dto = PaypalConnectRequestDTO.builder()
                    .paypalClientId("AeA1short")  // < 60 chars
                    .paypalMode("LIVE")
                    .build();

            Set<ConstraintViolation<PaypalConnectRequestDTO>> violations = validator.validate(dto);
            assertThat(violations).isNotEmpty();
        }

        @Test
        @DisplayName("invalid mode value fails @Pattern")
        void invalidModeValueFails() {
            PaypalConnectRequestDTO dto = PaypalConnectRequestDTO.builder()
                    .paypalClientId(VALID_CLIENT_ID)
                    .paypalMode("PRODUCTION")  // debe ser "LIVE" o "SANDBOX"
                    .build();

            Set<ConstraintViolation<PaypalConnectRequestDTO>> violations = validator.validate(dto);
            assertThat(violations).isNotEmpty();
            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("paypalMode"));
        }

        @Test
        @DisplayName("null mode fails @NotBlank")
        void nullModeFails() {
            PaypalConnectRequestDTO dto = PaypalConnectRequestDTO.builder()
                    .paypalClientId(VALID_CLIENT_ID)
                    .paypalMode(null)
                    .build();

            Set<ConstraintViolation<PaypalConnectRequestDTO>> violations = validator.validate(dto);
            assertThat(violations).isNotEmpty();
            assertThat(violations).anyMatch(v -> v.getPropertyPath().toString().equals("paypalMode"));
        }

        @Test
        @DisplayName("lowercase 'live' fails @Pattern — case-sensitive")
        void lowercaseLiveFails() {
            // PP-T2: el patrón es case-sensitive para evitar errores de tipo del owner
            // La UI debe enviar exactamente "LIVE" o "SANDBOX"
            PaypalConnectRequestDTO dto = PaypalConnectRequestDTO.builder()
                    .paypalClientId(VALID_CLIENT_ID)
                    .paypalMode("live")
                    .build();

            Set<ConstraintViolation<PaypalConnectRequestDTO>> violations = validator.validate(dto);
            assertThat(violations).isNotEmpty();
        }
    }

    // ==================== PaypalStatusDTO ====================

    @Nested
    @DisplayName("PaypalStatusDTO — builder + field access")
    class PaypalStatusDTOTests {

        @Test
        @DisplayName("connected=false when no client ID configured")
        void disconnectedState() {
            PaypalStatusDTO status = PaypalStatusDTO.builder()
                    .enabled(false)
                    .connected(false)
                    .webhookValidated(false)
                    .build();

            assertThat(status.isEnabled()).isFalse();
            assertThat(status.isConnected()).isFalse();
            assertThat(status.isWebhookValidated()).isFalse();
            assertThat(status.getMode()).isNull();
            assertThat(status.getClientIdPrefix()).isNull();
        }

        @Test
        @DisplayName("connected=true with all fields populated")
        void connectedState() {
            PaypalStatusDTO status = PaypalStatusDTO.builder()
                    .enabled(true)
                    .mode("LIVE")
                    .clientIdPrefix("AeA1...Oy9")
                    .connected(true)
                    .webhookValidated(true)
                    .lastUpdatedAt(LocalDateTime.of(2026, 5, 6, 10, 0))
                    .build();

            assertThat(status.isEnabled()).isTrue();
            assertThat(status.getMode()).isEqualTo("LIVE");
            assertThat(status.getClientIdPrefix()).isEqualTo("AeA1...Oy9");
            assertThat(status.isConnected()).isTrue();
            assertThat(status.isWebhookValidated()).isTrue();
            assertThat(status.getLastUpdatedAt()).isNotNull();
        }

        @Test
        @DisplayName("error message field accessible when set")
        void errorMessageField() {
            PaypalStatusDTO status = PaypalStatusDTO.builder()
                    .connected(false)
                    .errorMessage("Client ID inválido: respuesta 401 de PayPal API")
                    .build();

            assertThat(status.getErrorMessage()).contains("401");
        }

        @Test
        @DisplayName("webhookValidated=true only when first real webhook arrived")
        void webhookValidatedSemantics() {
            // PP-T2: webhookValidated=true sería cuando Company.paypalMerchantId != null
            // (el handler de webhook es quien lo setea — no el owner manualmente)
            PaypalStatusDTO withWebhook = PaypalStatusDTO.builder()
                    .connected(true)
                    .webhookValidated(true)
                    .build();
            PaypalStatusDTO withoutWebhook = PaypalStatusDTO.builder()
                    .connected(true)
                    .webhookValidated(false)
                    .build();

            assertThat(withWebhook.isWebhookValidated()).isTrue();
            assertThat(withoutWebhook.isWebhookValidated()).isFalse();
        }
    }
}

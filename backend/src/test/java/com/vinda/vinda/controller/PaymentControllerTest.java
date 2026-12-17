package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.payment.CreatePaymentPreferenceRequestDTO;
import com.vinda.vinda.model.dto.payment.PaymentPreferenceResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.MercadoPagoPaymentService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.impl.MercadoPagoWebhookVerifier;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.Map;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for PaymentController.
 *
 * Critical: Controls access to MercadoPago payment flows.
 * Tests: preference creation, webhook verification, IDOR protection (client paying own appointment).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PaymentController — Payment Endpoint Security")
class PaymentControllerTest {

    private MockMvc mockMvc;

    @Mock private MercadoPagoPaymentService mercadoPagoPaymentService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;
    @Mock private MercadoPagoWebhookVerifier webhookVerifier;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ClientProfileService clientProfileService;
    @Spy  private ObjectMapper objectMapper = new ObjectMapper();

    @InjectMocks private PaymentController controller;

    private UserAccount clientUser;
    private Company company;
    private ClientProfile clientProfile;
    private Appointment appointment;
    private PaymentPreferenceResponseDTO preferenceResponse;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ReflectionTestUtils.setField(controller, "publicWebBaseUrl", "https://vinda.app");

        clientUser = UserAccount.builder().id(1L).email("client@test.com").role(com.vinda.vinda.model.enums.AccountRole.USER).build();
        company = Company.builder().id(10L).name("Gym Test").isActive(true).build();
        clientProfile = ClientProfile.builder().id(5L).userAccount(clientUser).build();
        appointment = Appointment.builder().id(100L).build();

        preferenceResponse = PaymentPreferenceResponseDTO.builder()
                .preferenceId("pref-123")
                .initPoint("https://mp.com/checkout/123")
                .build();

        lenient().when(securityUtils.getCurrentUserId()).thenReturn(1L);
        lenient().when(userAccountService.findById(1L)).thenReturn(clientUser);
    }

    // ──── POST /api/payments/create-preference ─────────────────────────────────

    @Nested
    @DisplayName("POST /create-preference")
    class CreatePreference {

        @Test
        @DisplayName("CLIENT can create preference for their own appointment — returns 200 with preference")
        void clientCreatesPreferenceForOwnAppointment_returns200() throws Exception {
            // Appointment belongs to this client, company derived from appointment
            appointment = Appointment.builder()
                    .id(100L).client(clientProfile).company(company).build();

            when(appointmentRepository.findById(100L))
                    .thenReturn(Optional.of(appointment));
            when(clientProfileService.findByUserAccountOptional(clientUser))
                    .thenReturn(Optional.of(clientProfile));
            when(mercadoPagoPaymentService.createPreference(eq(100L), any(Company.class), anyString()))
                    .thenReturn(preferenceResponse);

            String body = """
                    {"appointmentId": 100, "companyId": 10}
                    """;

            mockMvc.perform(post("/api/payments/create-preference")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.preferenceId").value("pref-123"))
                    .andExpect(jsonPath("$.initPoint").value("https://mp.com/checkout/123"));
        }

        @Test
        @DisplayName("CLIENT cannot create preference for another client's appointment — returns 401 (UnauthorizedException maps to UNAUTHORIZED)")
        void clientCreatesPreferenceForOtherAppointment_returns401() throws Exception {
            // Appointment belongs to a different client
            ClientProfile otherClient = ClientProfile.builder().id(999L).build();
            appointment = Appointment.builder().id(100L).client(otherClient).company(company).build();

            when(appointmentRepository.findById(100L))
                    .thenReturn(Optional.of(appointment));
            when(clientProfileService.findByUserAccountOptional(clientUser))
                    .thenReturn(Optional.of(clientProfile)); // this client is NOT the appointment client

            String body = """
                    {"appointmentId": 100, "companyId": 10}
                    """;

            // NOTE: UnauthorizedException is mapped to 401 UNAUTHORIZED in GlobalExceptionHandler.
            // See GlobalExceptionHandler.handleUnauthorized().
            mockMvc.perform(post("/api/payments/create-preference")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("BUG-5: MP upstream rejects preference creation → 502 BAD_GATEWAY (not 422)")
        void mpApiException_returns502() throws Exception {
            // BUG-5 regression guard: before fix, MPApiException was wrapped in IllegalStateException
            // which GlobalExceptionHandler mapped to 422 UNPROCESSABLE_ENTITY. After fix, service
            // throws ResponseStatusException(502) directly — must reach the client as 502.
            Appointment appt = Appointment.builder().id(100L).client(null).company(company).build();
            when(appointmentRepository.findById(100L)).thenReturn(Optional.of(appt));
            when(mercadoPagoPaymentService.createPreference(eq(100L), any(Company.class), anyString()))
                    .thenThrow(new ResponseStatusException(HttpStatus.BAD_GATEWAY,
                            "No pudimos procesar el pago en Mercado Pago. Intentá de nuevo en unos minutos."));

            String body = """
                    {"appointmentId": 100, "companyId": 10}
                    """;

            mockMvc.perform(post("/api/payments/create-preference")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadGateway());
        }

        @Test
        @DisplayName("Group appointment (no client) — any authenticated client can pay")
        void groupAppointment_anyClientCanPay() throws Exception {
            // Appointment with no client assigned (group slot), company derived from appointment
            Appointment groupAppt = Appointment.builder().id(100L).client(null).company(company).build();

            when(appointmentRepository.findById(100L))
                    .thenReturn(Optional.of(groupAppt));
            when(mercadoPagoPaymentService.createPreference(eq(100L), any(Company.class), anyString()))
                    .thenReturn(preferenceResponse);

            String body = """
                    {"appointmentId": 100, "companyId": 10}
                    """;

            mockMvc.perform(post("/api/payments/create-preference")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk());
        }
    }

    // ──── POST /api/payments/webhook ───────────────────────────────────────────

    @Nested
    @DisplayName("POST /webhook")
    class Webhook {

        @Test
        @DisplayName("Valid signature — processes webhook and returns 200")
        void validSignature_returns200() throws Exception {
            when(webhookVerifier.verify(anyString(), anyString(), any()))
                    .thenReturn(true);

            mockMvc.perform(post("/api/payments/webhook")
                            .param("topic", "payment")
                            .param("id", "12345678")
                            .header("x-signature", "ts=12345,v1=abc123")
                            .header("x-request-id", "req-001")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk());

            verify(mercadoPagoPaymentService).processWebhook("payment", "12345678");
        }

        @Test
        @DisplayName("Invalid signature — rejects webhook and returns 401")
        void invalidSignature_returns401() throws Exception {
            when(webhookVerifier.verify(any(), any(), any())).thenReturn(false);

            mockMvc.perform(post("/api/payments/webhook")
                            .param("topic", "payment")
                            .param("id", "12345678")
                            .header("x-signature", "ts=12345,v1=INVALID")
                            .header("x-request-id", "req-001")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isUnauthorized());

            verify(mercadoPagoPaymentService, never()).processWebhook(any(), any());
        }

        @Test
        @DisplayName("Valid webhook from body (MP sends body notification) — processes correctly")
        void validBodyWebhook_returns200() throws Exception {
            when(webhookVerifier.verify(anyString(), any(), any())).thenReturn(true);

            // MP sends body with type and data.id instead of query params
            String body = """
                    {"type": "payment", "data": {"id": "99887766"}}
                    """;

            mockMvc.perform(post("/api/payments/webhook")
                            .header("x-signature", "ts=12345,v1=abc123")
                            .header("x-request-id", "req-002")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk());

            verify(mercadoPagoPaymentService).processWebhook("payment", "99887766");
        }
    }
}

package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.payment.paypal.CreatePaypalOrderRequestDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalCaptureResultDTO;
import com.vinda.vinda.model.dto.payment.paypal.PaypalOrderDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AccountRole;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.PaypalPaymentService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Unit tests for {@link PaypalOrderController}.
 *
 * <p>LF-7 plumbing 2026-05-17: endpoints HTTP que faltaban para arrancar el flujo de checkout
 * PayPal Smart Button desde el frontend. Validan multi-tenant (R-04) + ownership cliente
 * (R2-IDOR-02) + match estricto paypalOrderId↔appointmentId (defense-in-depth contra IDOR cross-order).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PaypalOrderController — createOrder + captureOrder")
class PaypalOrderControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private PaypalPaymentService paypalPaymentService;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private UserAccountService userAccountService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private ClientProfileService clientProfileService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private PaypalOrderController controller;

    private UserAccount clientUser;
    private ClientProfile clientProfile;
    private Company company;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        clientUser = new UserAccount();
        clientUser.setId(50L);
        clientUser.setRole(AccountRole.USER); // USER plano, sin rol intra-empresa

        clientProfile = new ClientProfile();
        clientProfile.setId(500L);
        clientProfile.setUserAccount(clientUser);

        company = Company.builder().id(10L).name("Clinica Test").build();
    }

    private Appointment buildAppointment(Long apptId, ClientProfile client, String paypalOrderId) {
        Appointment apt = Appointment.builder()
                .id(apptId)
                .company(company)
                .client(client)
                .build();
        if (paypalOrderId != null) {
            apt.setPaypalOrderId(paypalOrderId);
        }
        return apt;
    }

    // ==================== POST /api/paypal/orders ====================

    @Test
    @DisplayName("POST /api/paypal/orders → 200 + paypalOrderId cuando cliente owns appointment")
    void createOrder_clientOwnsAppointment_returns200() throws Exception {
        Long appointmentId = 100L;
        Appointment appointment = buildAppointment(appointmentId, clientProfile, null);

        when(securityUtils.getCurrentUserId()).thenReturn(50L);
        when(userAccountService.findById(50L)).thenReturn(clientUser);
        when(appointmentRepository.findById(appointmentId)).thenReturn(Optional.of(appointment));
        // Cliente NO es staff de la company → cae al validate ownership
        when(userCompanyContextService.hasRole(clientUser, company, UserRole.OWNER)).thenReturn(false);
        when(userCompanyContextService.hasRole(clientUser, company, UserRole.SUPERVISOR)).thenReturn(false);
        when(userCompanyContextService.hasRole(clientUser, company, UserRole.PROFESSIONAL)).thenReturn(false);
        when(clientProfileService.findByUserAccountOptional(clientUser)).thenReturn(Optional.of(clientProfile));

        PaypalOrderDTO expected = PaypalOrderDTO.builder()
                .paypalOrderId("ORDER-XYZ-123")
                .approveUrl("https://paypal.com/checkoutnow?token=ORDER-XYZ-123")
                .status("CREATED")
                .build();
        when(paypalPaymentService.createOrder(appointmentId, 10L, false)).thenReturn(expected);

        CreatePaypalOrderRequestDTO body = CreatePaypalOrderRequestDTO.builder()
                .appointmentId(appointmentId)
                .isRemainingPayment(false)
                .build();

        mockMvc.perform(post("/api/paypal/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paypalOrderId").value("ORDER-XYZ-123"))
                .andExpect(jsonPath("$.status").value("CREATED"));

        // Verificamos que el service recibió companyId derivado del appointment, NO del body input
        verify(paypalPaymentService).createOrder(eq(appointmentId), eq(10L), eq(false));
    }

    @Test
    @DisplayName("POST /api/paypal/orders → 401 cuando cliente intenta pagar appointment ajeno (IDOR)")
    void createOrder_clientOnAnotherClientsAppointment_returns401() throws Exception {
        Long appointmentId = 100L;
        // Appointment pertenece a OTRO cliente (id distinto a 500)
        ClientProfile victimClient = new ClientProfile();
        victimClient.setId(999L);
        Appointment appointment = buildAppointment(appointmentId, victimClient, null);

        when(securityUtils.getCurrentUserId()).thenReturn(50L);
        when(userAccountService.findById(50L)).thenReturn(clientUser);
        when(appointmentRepository.findById(appointmentId)).thenReturn(Optional.of(appointment));
        when(userCompanyContextService.hasRole(any(), any(), any())).thenReturn(false);
        when(clientProfileService.findByUserAccountOptional(clientUser)).thenReturn(Optional.of(clientProfile));

        CreatePaypalOrderRequestDTO body = CreatePaypalOrderRequestDTO.builder()
                .appointmentId(appointmentId)
                .isRemainingPayment(false)
                .build();

        mockMvc.perform(post("/api/paypal/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isUnauthorized());

        // CRÍTICO: NUNCA se llamó al service — el guard cortó antes de tocar PayPal API.
        // Si esta verify falla, el IDOR está abierto y un atacante puede crear órdenes ajenas.
        verify(paypalPaymentService, never()).createOrder(any(Long.class), any(Long.class), anyBoolean());
    }

    // ==================== POST /api/paypal/orders/{id}/capture ====================

    @Test
    @DisplayName("POST /api/paypal/orders/{id}/capture → 200 cuando paypalOrderId matchea el del appointment")
    void captureOrder_paypalOrderIdMatches_returns200() throws Exception {
        Long appointmentId = 100L;
        String paypalOrderId = "ORDER-CAP-123";
        Appointment appointment = buildAppointment(appointmentId, clientProfile, paypalOrderId);

        when(securityUtils.getCurrentUserId()).thenReturn(50L);
        when(userAccountService.findById(50L)).thenReturn(clientUser);
        when(appointmentRepository.findById(appointmentId)).thenReturn(Optional.of(appointment));
        when(userCompanyContextService.hasRole(any(), any(), any())).thenReturn(false);
        when(clientProfileService.findByUserAccountOptional(clientUser)).thenReturn(Optional.of(clientProfile));

        PaypalCaptureResultDTO captured = PaypalCaptureResultDTO.builder()
                .captureId("CAPTURE-CAP-123")
                .status("COMPLETED")
                .payerEmail("buyer@test.com")
                .build();
        when(paypalPaymentService.captureOrder(paypalOrderId, appointmentId)).thenReturn(captured);

        PaypalOrderController.CapturePaypalOrderRequest body =
                new PaypalOrderController.CapturePaypalOrderRequest(appointmentId);

        mockMvc.perform(post("/api/paypal/orders/{id}/capture", paypalOrderId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.captureId").value("CAPTURE-CAP-123"))
                .andExpect(jsonPath("$.status").value("COMPLETED"));
    }

    @Test
    @DisplayName("POST /api/paypal/orders/{id}/capture → 401 si paypalOrderId NO matchea el del appointment (anti-IDOR cross-order)")
    void captureOrder_paypalOrderIdMismatch_returns401() throws Exception {
        Long appointmentId = 100L;
        // Appointment tiene order-A, pero el path trae order-B → mismatch → bloquear.
        Appointment appointment = buildAppointment(appointmentId, clientProfile, "ORDER-MIO-A");

        when(securityUtils.getCurrentUserId()).thenReturn(50L);
        when(userAccountService.findById(50L)).thenReturn(clientUser);
        when(appointmentRepository.findById(appointmentId)).thenReturn(Optional.of(appointment));

        PaypalOrderController.CapturePaypalOrderRequest body =
                new PaypalOrderController.CapturePaypalOrderRequest(appointmentId);

        // Atacante pasa orderId AJENO con su propio appointmentId
        mockMvc.perform(post("/api/paypal/orders/{id}/capture", "ORDER-VICTIMA-B")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(body)))
                .andExpect(status().isUnauthorized());

        // CRÍTICO: el service NUNCA se invocó. Sin este guard, atacante podría capturar órdenes
        // de víctimas si conoce su orderId (la víctima ya aprobó en PayPal pop-up pero falta el capture).
        verify(paypalPaymentService, never()).captureOrder(any(), any());
    }

    // ==================== GET /api/paypal/orders/public-config ====================
    // LF-7 plumbing 2026-05-17: endpoint que entrega clientId + currency + mode al frontend
    // para inicializar el JS SDK PayPal antes de renderizar el Smart Button.
    // Mismo patrón anti-IDOR que createOrder/captureOrder (deriva company desde appointmentId).

    @Test
    @DisplayName("GET /public-config → 200 con clientId+currency+mode cuando cliente owns appointment y PayPal configurado")
    void getPublicConfig_consumerOwnsAppointmentAndPaypalConfigured_returns200() throws Exception {
        Long appointmentId = 200L;
        // Setea credenciales PayPal en la company: clientId completo (público), mode SANDBOX.
        company.setPaypalClientId("PAYPAL-PUBLIC-CLIENT-XYZ-123");
        company.setPaypalMode("SANDBOX");
        Appointment appointment = buildAppointment(appointmentId, clientProfile, null);

        when(securityUtils.getCurrentUserId()).thenReturn(50L);
        when(userAccountService.findById(50L)).thenReturn(clientUser);
        when(appointmentRepository.findById(appointmentId)).thenReturn(Optional.of(appointment));
        // Cliente NO es staff → cae a validateClientOwnsAppointment
        when(userCompanyContextService.hasRole(clientUser, company, UserRole.OWNER)).thenReturn(false);
        when(userCompanyContextService.hasRole(clientUser, company, UserRole.SUPERVISOR)).thenReturn(false);
        when(userCompanyContextService.hasRole(clientUser, company, UserRole.PROFESSIONAL)).thenReturn(false);
        when(clientProfileService.findByUserAccountOptional(clientUser)).thenReturn(Optional.of(clientProfile));

        mockMvc.perform(get("/api/paypal/orders/public-config")
                        .param("appointmentId", appointmentId.toString()))
                .andExpect(status().isOk())
                // clientId COMPLETO (NO ofuscado) — público by design del SDK PayPal
                .andExpect(jsonPath("$.clientId").value("PAYPAL-PUBLIC-CLIENT-XYZ-123"))
                // Currency hardcoded USD (PP-T0 confirmó ARS = 422)
                .andExpect(jsonPath("$.currency").value("USD"))
                .andExpect(jsonPath("$.mode").value("SANDBOX"));

        // Defense-in-depth: el service de PayPal NO debe invocarse en este endpoint de lectura.
        verify(paypalPaymentService, never()).createOrder(any(Long.class), any(Long.class), anyBoolean());
    }

    @Test
    @DisplayName("GET /public-config → 401 cuando cliente intenta leer config de appointment ajeno (IDOR)")
    void getPublicConfig_consumerOnAnotherClientsAppointment_returns401() throws Exception {
        Long appointmentId = 200L;
        company.setPaypalClientId("PAYPAL-PUBLIC-CLIENT-XYZ-123");
        company.setPaypalMode("LIVE");
        // Appointment pertenece a OTRO cliente (id distinto a 500)
        ClientProfile victimClient = new ClientProfile();
        victimClient.setId(999L);
        Appointment appointment = buildAppointment(appointmentId, victimClient, null);

        when(securityUtils.getCurrentUserId()).thenReturn(50L);
        when(userAccountService.findById(50L)).thenReturn(clientUser);
        when(appointmentRepository.findById(appointmentId)).thenReturn(Optional.of(appointment));
        when(userCompanyContextService.hasRole(any(), any(), any())).thenReturn(false);
        when(clientProfileService.findByUserAccountOptional(clientUser)).thenReturn(Optional.of(clientProfile));

        mockMvc.perform(get("/api/paypal/orders/public-config")
                        .param("appointmentId", appointmentId.toString()))
                .andExpect(status().isUnauthorized());

        // CRÍTICO: sin este guard, atacante podría enumerar clientIds de TODAS las empresas
        // (info disclosure leve, pero combinable con otros vectores). El guard cierra el IDOR.
    }

    @Test
    @DisplayName("GET /public-config → 400 cuando la empresa NO tiene PayPal configurado")
    void getPublicConfig_companyWithoutPaypalConfig_returns400() throws Exception {
        Long appointmentId = 200L;
        // Company NO tiene paypalClientId — el endpoint debe rechazar con mensaje criollo
        company.setPaypalClientId(null);
        Appointment appointment = buildAppointment(appointmentId, clientProfile, null);

        when(securityUtils.getCurrentUserId()).thenReturn(50L);
        when(userAccountService.findById(50L)).thenReturn(clientUser);
        when(appointmentRepository.findById(appointmentId)).thenReturn(Optional.of(appointment));
        when(userCompanyContextService.hasRole(any(), any(), any())).thenReturn(false);
        when(clientProfileService.findByUserAccountOptional(clientUser)).thenReturn(Optional.of(clientProfile));

        // InvalidEntityException → 400 BAD_REQUEST vía GlobalExceptionHandler.
        // Por qué 400 y no 404: el TURNO existe, lo que falta es la CONFIGURACIÓN de PayPal en la empresa.
        mockMvc.perform(get("/api/paypal/orders/public-config")
                        .param("appointmentId", appointmentId.toString()))
                .andExpect(status().isBadRequest());
    }

    @Test
    @DisplayName("GET /public-config → 404 cuando el appointment NO existe")
    void getPublicConfig_appointmentDoesNotExist_returns404() throws Exception {
        Long appointmentId = 999L;

        when(securityUtils.getCurrentUserId()).thenReturn(50L);
        when(userAccountService.findById(50L)).thenReturn(clientUser);
        when(appointmentRepository.findById(appointmentId)).thenReturn(Optional.empty());

        // EntityNotFoundException → 404 NOT_FOUND vía GlobalExceptionHandler. NO se llama al service.
        mockMvc.perform(get("/api/paypal/orders/public-config")
                        .param("appointmentId", appointmentId.toString()))
                .andExpect(status().isNotFound());
    }
}

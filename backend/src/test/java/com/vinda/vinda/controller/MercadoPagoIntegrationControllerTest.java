package com.vinda.vinda.controller;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.payment.PaymentIntegrationStatusDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.service.MercadoPagoPaymentService;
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
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link MercadoPagoIntegrationController}.
 *
 * Wave B5b#2 (2026-04-25): MP OAuth flow + status + disconnect. The /callback endpoint
 * is PUBLIC — must validate the state parameter (S-31 nonce check) before doing anything.
 * Invalid/replayed state → safe redirect, NEVER an error page that reveals state structure.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("MercadoPagoIntegrationController — OAuth + state validation")
class MercadoPagoIntegrationControllerTest {

    private MockMvc mockMvc;

    @Mock private MercadoPagoPaymentService mercadoPagoPaymentService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;
    @Mock private CompanyRepository companyRepository;

    @InjectMocks private MercadoPagoIntegrationController controller;

    private UserAccount ownerA;
    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        // @Value field is not injected by Mockito — set it manually.
        ReflectionTestUtils.setField(controller, "publicWebBaseUrl", "https://vinda.test");

        ownerA = new UserAccount();
        ownerA.setId(1L);
        ownerA.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment
        companyA = Company.builder().id(10L).owner(ownerA).build();
    }

    @Test
    @DisplayName("GET /connect — owner válido → 200 + URL de OAuth")
    void initiateConnect_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));
        when(mercadoPagoPaymentService.buildAuthorizationUrl(eq(companyA), anyString()))
                .thenReturn("https://auth.mercadopago.com/authorization?client_id=xx&state=company_10_NONCE");

        mockMvc.perform(get("/api/integrations/mercadopago/connect"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authUrl").exists());
    }

    @Test
    @DisplayName("GET /callback — state inválido (nonce mismatch) → redirect a error page, sin handleOAuthCallback")
    void handleCallback_invalidState_redirectsToError() throws Exception {
        // S-31: validateOAuthState returns null when state is invalid/expired/replayed.
        when(mercadoPagoPaymentService.validateOAuthState("malicious_state")).thenReturn(null);

        mockMvc.perform(get("/api/integrations/mercadopago/callback")
                        .param("code", "AUTH_CODE")
                        .param("state", "malicious_state"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location",
                        "https://vinda.test/owner/company-settings?tab=integrations&mp_error=invalid_state"));

        // Critical: invalid state MUST NOT trigger token exchange — prevents auth-code injection attack.
        verify(mercadoPagoPaymentService, never()).handleOAuthCallback(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("GET /callback — state válido pero company no existe → redirect error, sin token exchange")
    void handleCallback_validStateButCompanyMissing_redirectsToError() throws Exception {
        when(mercadoPagoPaymentService.validateOAuthState("company_10_xxx")).thenReturn(10L);
        when(companyRepository.existsById(10L)).thenReturn(false); // company deleted between request and callback

        mockMvc.perform(get("/api/integrations/mercadopago/callback")
                        .param("code", "AUTH_CODE")
                        .param("state", "company_10_xxx"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location",
                        "https://vinda.test/owner/company-settings?tab=integrations&mp_error=invalid_state"));

        verify(mercadoPagoPaymentService, never()).handleOAuthCallback(anyString(), any(), anyString());
    }

    @Test
    @DisplayName("GET /callback — state válido + company existe → redirect success + token exchange invocado")
    void handleCallback_happyPath_redirectsSuccess() throws Exception {
        when(mercadoPagoPaymentService.validateOAuthState("company_10_xxx")).thenReturn(10L);
        when(companyRepository.existsById(10L)).thenReturn(true);

        mockMvc.perform(get("/api/integrations/mercadopago/callback")
                        .param("code", "AUTH_CODE")
                        .param("state", "company_10_xxx"))
                .andExpect(status().is3xxRedirection())
                .andExpect(header().string("Location",
                        "https://vinda.test/owner/company-settings?tab=integrations&mp_connected=true"));

        verify(mercadoPagoPaymentService, times(1))
                .handleOAuthCallback("AUTH_CODE", 10L, "https://vinda.test");
    }

    @Test
    @DisplayName("GET /status — owner consulta estado MP → 200 + DTO")
    void getStatus_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));
        PaymentIntegrationStatusDTO dto = PaymentIntegrationStatusDTO.builder()
                .connected(true).mpUserId("1234567890").publicKey("APP_USR-test").build();
        when(mercadoPagoPaymentService.getStatus(companyA)).thenReturn(dto);

        mockMvc.perform(get("/api/integrations/mercadopago/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.connected").value(true));
    }

    @Test
    @DisplayName("DELETE /disconnect — owner desconecta MP → 204 + service.disconnect llamado")
    void disconnect_returns204() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));

        mockMvc.perform(delete("/api/integrations/mercadopago/disconnect"))
                .andExpect(status().isNoContent());

        verify(mercadoPagoPaymentService, times(1)).disconnect(companyA);
    }
}

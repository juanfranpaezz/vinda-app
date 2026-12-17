package com.vinda.vinda.controller.client;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.mapper.CreditMapper;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.CreditPackageManagementService;
import com.vinda.vinda.service.CreditService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MT-02 cross-tenant regression test.
 * Verifies that getTransactions returns 404 when client A attempts to read
 * transaction history of a package belonging to client B.
 * 404 (not 403) is intentional: avoids confirming the existence of the resource.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ClientCreditController — MT-02 cross-client getTransactions")
class ClientCreditControllerCrossTenantTest {

    private MockMvc mockMvc;

    @Mock private CreditService creditService;
    @Mock private CreditPackageManagementService creditPackageManagementService;
    @Mock private CreditMapper creditMapper;
    @Mock private CompanyService companyService;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;

    @InjectMocks private ClientCreditController controller;

    private UserAccount clientA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        clientA = new UserAccount();
        clientA.setId(5L);
        clientA.setRole(com.vinda.vinda.model.enums.AccountRole.USER);
    }

    @Test
    @DisplayName("MT-02: cliente A solicita transacciones de paquete de cliente B → 404")
    void getTransactions_crossClient_returns404() throws Exception {
        // Client A is authenticated (userId=5)
        when(securityUtils.getCurrentUserId()).thenReturn(5L);
        when(userAccountService.findById(5L)).thenReturn(clientA);

        // Service throws EntityNotFoundException because packageId=55 belongs to client B
        // R-MT-02: 404 to avoid confirming existence of the package to the attacker
        when(creditService.getTransactionHistory(eq(55L), eq(5L)))
                .thenThrow(new EntityNotFoundException("ClientCreditPackage", 55L));

        mockMvc.perform(get("/api/client/credits/my/55/transactions"))
                .andExpect(status().isNotFound());

        // Verify ownership check was invoked with caller's userId
        verify(creditService).getTransactionHistory(eq(55L), eq(5L));
    }

    @Test
    @DisplayName("MT-02: cliente A solicita transacciones de su propio paquete → 200")
    void getTransactions_ownPackage_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(5L);
        when(userAccountService.findById(5L)).thenReturn(clientA);

        when(creditService.getTransactionHistory(eq(10L), eq(5L)))
                .thenReturn(java.util.List.of());

        mockMvc.perform(get("/api/client/credits/my/10/transactions"))
                .andExpect(status().isOk());
    }
}

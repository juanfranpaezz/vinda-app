package com.vinda.vinda.controller;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.mapper.StrikeMapper;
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
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * MT-01 cross-tenant regression test.
 * Verifies that annulStrikeEvent rejects attempts by owner of company A
 * to annul strike events belonging to company B.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("StrikeController — MT-01 cross-tenant annulStrikeEvent")
class StrikeControllerCrossTenantTest {

    private MockMvc mockMvc;

    @Mock private StrikeService strikeService;
    @Mock private StrikeMapper strikeMapper;
    @Mock private ClientProfileService clientProfileService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private StrikeController controller;

    private Company companyA;
    private UserAccount ownerA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerA = new UserAccount();
        ownerA.setId(1L);
        ownerA.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

        companyA = Company.builder().id(10L).owner(ownerA).build();
    }

    @Test
    @DisplayName("MT-01: owner empresa A intenta anular strike de empresa B → 403")
    void annulStrikeEvent_crossTenant_returns403() throws Exception {
        // Owner A is authenticated and resolved to companyA (id=10)
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);

        // Service throws AccessDeniedException because eventId=999 belongs to company B
        // R-MT-01: companyId is now forwarded to the service for tenant validation
        doThrow(new AccessDeniedException("No tenés permiso para anular este strike"))
                .when(strikeService).annulStrikeEvent(eq(999L), any(), eq(10L));

        mockMvc.perform(patch("/api/strikes/events/999/annul")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"test cross-tenant\"}"))
                .andExpect(status().isForbidden());

        // Verify tenant check was invoked with caller's companyId
        verify(strikeService).annulStrikeEvent(eq(999L), any(), eq(10L));
    }

    @Test
    @DisplayName("MT-01: owner empresa A anula strike de su propia empresa → 204")
    void annulStrikeEvent_sameCompany_returns204() throws Exception {
        when(securityUtils.getCurrentOwnerCompany()).thenReturn(companyA);
        // Service does nothing (event belongs to companyA)
        doNothing().when(strikeService).annulStrikeEvent(eq(42L), any(), eq(10L));

        mockMvc.perform(patch("/api/strikes/events/42/annul")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"corrección legítima\"}"))
                .andExpect(status().isNoContent());
    }
}

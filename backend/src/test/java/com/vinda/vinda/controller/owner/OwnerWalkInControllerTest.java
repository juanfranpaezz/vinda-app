package com.vinda.vinda.controller.owner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.walkin.WalkInClientCreateDTO;
import com.vinda.vinda.model.dto.walkin.WalkInClientResponseDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.RoomRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.repository.WalkInClientRepository;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.DynamicSlotsService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.WalkInClientService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link OwnerWalkInController}.
 *
 * Wave B5b#2 (2026-04-25): walk-in client management. Critical: companyId always
 * resolved from user, never from request param — prevents creating walk-ins in
 * other tenants' companies.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerWalkInController — walk-in CRUD")
class OwnerWalkInControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private WalkInClientService walkInClientService;
    @Mock private UserAccountService userAccountService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private DynamicSlotsService dynamicSlotsService;
    @Mock private AppointmentService appointmentService;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private ServiceRepository serviceRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private RoomRepository roomRepository;
    @Mock private WalkInClientRepository walkInClientRepository;

    @InjectMocks private OwnerWalkInController controller;

    private UserAccount owner;
    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        owner = UserAccount.builder().id(1L).email("owner@test.com").build();
        companyA = Company.builder().id(10L).owner(owner).build();
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    private void givenAuthOwner() {
        when(userAccountService.findByEmail("owner@test.com")).thenReturn(owner);
        when(userCompanyContextService.getOwnerCompany(owner)).thenReturn(Optional.of(companyA));
    }

    @Test
    @DisplayName("GET /clients — owner lista walk-ins de su empresa → 200 + array")
    void listWalkIns_returns200() throws Exception {
        givenAuthOwner();
        WalkInClientResponseDTO dto = WalkInClientResponseDTO.builder().id(1L).fullName("Walk In").build();
        when(walkInClientService.listAll(10L)).thenReturn(List.of(dto));

        mockMvc.perform(get("/api/owner/walk-in/clients").principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].fullName").value("Walk In"));
    }

    @Test
    @DisplayName("GET /clients?q=foo — owner busca walk-ins → 200 + service.search llamado")
    void searchWalkIns_returns200() throws Exception {
        givenAuthOwner();
        when(walkInClientService.search(10L, "foo")).thenReturn(List.of());

        mockMvc.perform(get("/api/owner/walk-in/clients").param("q", "foo").principal(ownerAuth()))
                .andExpect(status().isOk());

        // search route taken when q is non-blank — verifies the branching logic.
        verify(walkInClientService, times(1)).search(10L, "foo");
        verify(walkInClientService, never()).listAll(any());
    }

    @Test
    @DisplayName("POST /clients — owner crea walk-in → 200 + service.create con companyId resolved")
    void createWalkIn_returns200() throws Exception {
        givenAuthOwner();
        WalkInClientResponseDTO created = WalkInClientResponseDTO.builder()
                .id(99L).fullName("Nuevo").build();
        when(walkInClientService.create(any(WalkInClientCreateDTO.class), eq(10L), eq(1L)))
                .thenReturn(created);

        WalkInClientCreateDTO req = WalkInClientCreateDTO.builder()
                .fullName("Nuevo").phone("+5491100000000").build();

        mockMvc.perform(post("/api/owner/walk-in/clients")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(99));

        // R-04: companyId comes from RESOLVED owner.company, not from request body — security.
        verify(walkInClientService, times(1)).create(any(WalkInClientCreateDTO.class), eq(10L), eq(1L));
    }
}

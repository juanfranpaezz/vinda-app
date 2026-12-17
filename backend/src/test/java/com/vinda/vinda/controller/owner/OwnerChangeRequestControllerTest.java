package com.vinda.vinda.controller.owner;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.assignment.ChangeRequestResponseDTO;
import com.vinda.vinda.model.dto.assignment.ChangeRequestReviewDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.RoomAssignmentChangeRequestRepository;
import com.vinda.vinda.service.AccessControlService;
import com.vinda.vinda.service.ProfessionalRoomAssignmentService;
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
 * Unit tests for {@link OwnerChangeRequestController}.
 *
 * Wave B5b#3 (2026-04-25): room-assignment change request workflow. Owner can approve/reject
 * professional schedule change requests. Cross-tenant guard validated per request via
 * the embedded company chain (assignment→room→branch→company).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerChangeRequestController — pending list + approve/reject")
class OwnerChangeRequestControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private ProfessionalRoomAssignmentService assignmentService;
    @Mock private AccessControlService accessControlService;
    @Mock private SecurityUtils securityUtils;
    @Mock private UserAccountService userAccountService;
    @Mock private CompanyRepository companyRepository;
    @Mock private RoomAssignmentChangeRequestRepository changeRequestRepository;
    @Mock private TenantFilterManager tenantFilterManager;

    @InjectMocks private OwnerChangeRequestController controller;

    private Company company;
    private UserAccount owner;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        company = Company.builder().id(10L).name("Studio A").build();
        owner = UserAccount.builder().id(1L).email("owner@test.com").build();
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner@test.com", "n/a");
    }

    private void stubCompanyAccess(Long companyId) {
        when(companyRepository.findById(companyId)).thenReturn(Optional.of(company));
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(owner);
        // accessControlService.validateAnyRoleInCompany does nothing (no throw) by default.
    }

    @Test
    @DisplayName("GET / — owner lists pending change requests for company → 200 + list")
    void getPendingChangeRequests_returns200() throws Exception {
        stubCompanyAccess(10L);
        ChangeRequestResponseDTO dto = ChangeRequestResponseDTO.builder()
                .id(5L)
                .professionalName("Juan")
                .build();
        when(assignmentService.getPendingChangeRequestsByCompany(10L))
                .thenReturn(List.of()); // list of entities — controller maps via AssignmentMapper
        // Return empty: enough to verify 200 + empty array.

        mockMvc.perform(get("/api/owner/change-requests")
                        .param("companyId", "10")
                        .principal(ownerAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").isArray());
    }

    @Test
    @DisplayName("GET / — company not found → 404")
    void getPendingChangeRequests_companyNotFound() throws Exception {
        // Entity lookup failure → EntityNotFoundException → GlobalExceptionHandler maps to 404.
        when(companyRepository.findById(99L))
                .thenThrow(new EntityNotFoundException("Company", 99L));

        mockMvc.perform(get("/api/owner/change-requests")
                        .param("companyId", "99")
                        .principal(ownerAuth()))
                .andExpect(status().isNotFound());

        verify(assignmentService, never()).getPendingChangeRequestsByCompany(any());
    }

    @Test
    @DisplayName("POST /{requestId}/approve — owner approves request → 200 + response DTO")
    void approveChangeRequest_returns200() throws Exception {
        // changeRequestRepository lookup used by validateChangeRequestAccess
        com.vinda.vinda.model.entity.RoomAssignmentChangeRequest req = mockRequest(company, 7L);
        when(changeRequestRepository.findById(7L)).thenReturn(Optional.of(req));
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(owner);

        // After approve, controller calls getPendingChangeRequests — return list with the updated req
        when(assignmentService.getPendingChangeRequests(7L)).thenReturn(List.of(req));

        ChangeRequestReviewDTO review = ChangeRequestReviewDTO.builder()
                .responseReason("Aprobado")
                .build();

        mockMvc.perform(post("/api/owner/change-requests/7/approve")
                        .principal(ownerAuth())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(review)))
                .andExpect(status().isOk());

        // Approve must be called exactly once with correct requestId and userId.
        verify(assignmentService, times(1)).approveChangeRequest(eq(7L), eq(1L), eq("Aprobado"));
    }

    /**
     * Builds a minimal RoomAssignmentChangeRequest whose assignment→room→branch→company chain
     * resolves to the given company. Populates requestedBy so AssignmentMapper.toResponseDTO()
     * can traverse getRequestedBy().getId() / .getFullName() / .getUserAccount().getEmail().
     */
    private com.vinda.vinda.model.entity.RoomAssignmentChangeRequest mockRequest(
            Company targetCompany, Long requestId) {
        com.vinda.vinda.model.entity.Branch branch = com.vinda.vinda.model.entity.Branch.builder()
                .id(1L).name("Sucursal Centro").company(targetCompany).build();
        com.vinda.vinda.model.entity.Room room = com.vinda.vinda.model.entity.Room.builder()
                .id(1L).name("Sala A").branch(branch).build();
        com.vinda.vinda.model.entity.ProfessionalRoomAssignment assignment =
                com.vinda.vinda.model.entity.ProfessionalRoomAssignment.builder()
                        .id(1L).room(room).build();

        // requestedBy needed by AssignmentMapper.toResponseDTO — id/fullName/email accessed.
        UserAccount proUserAccount = UserAccount.builder().id(5L).email("pro@test.com").build();
        com.vinda.vinda.model.entity.ProfessionalProfile requestedBy =
                com.vinda.vinda.model.entity.ProfessionalProfile.builder()
                        .id(2L)
                        .fullName("Juan Profesional")
                        .userAccount(proUserAccount)
                        .build();

        return com.vinda.vinda.model.entity.RoomAssignmentChangeRequest.builder()
                .id(requestId)
                .assignment(assignment)
                .requestedBy(requestedBy)
                .build();
    }
}

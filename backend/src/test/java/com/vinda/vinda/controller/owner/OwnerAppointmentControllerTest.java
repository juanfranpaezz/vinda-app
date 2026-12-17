package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.LoyaltyService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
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

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Unit tests for {@link OwnerAppointmentController}.
 *
 * Wave B5b#2 (2026-04-25): owner-facing appointment lifecycle controls (no-show,
 * cancel, payment, approve/reject pending) — high impact since paid users hit these
 * daily. Multi-tenant validation tested via cross-company access denial (R-04).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerAppointmentController — lifecycle + tenant guard")
class OwnerAppointmentControllerTest {

    private MockMvc mockMvc;

    @Mock private AppointmentService appointmentService;
    @Mock private StrikeService strikeService;
    @Mock private ClientProfileService clientProfileService;
    @Mock private UserAccountService userAccountService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private LoyaltyService loyaltyService;

    @InjectMocks private OwnerAppointmentController controller;

    private UserAccount ownerA;
    private Company companyA;
    private Company companyB;
    private Appointment apptInCompanyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerA = new UserAccount();
        ownerA.setId(1L);
        ownerA.setEmail("owner-a@test.com");
        ownerA.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

        companyA = Company.builder().id(10L).owner(ownerA).build();
        companyB = Company.builder().id(20L).build();

        apptInCompanyA = Appointment.builder()
                .id(100L)
                .company(companyA)
                .status(AppointmentStatus.CONFIRMED)
                .date(LocalDate.now().plusDays(1))
                .startTime(LocalTime.of(10, 0))
                .build();
    }

    // Owner is authenticated and resolves into companyA. Used by happy paths.
    private void givenOwnerOfCompanyA() {
        when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner-a@test.com", "n/a");
    }

    @Test
    @DisplayName("PATCH /{id}/no-show — owner de la empresa con turno CONFIRMED → 200 OK + status NO_SHOW")
    void markNoShow_happyPath_returns200() throws Exception {
        givenOwnerOfCompanyA();
        // Attach a client so resolveStrikeTarget returns a non-null target (without it the controller
        // skips strike issuance — see OwnerAppointmentController.resolveStrikeTarget).
        com.vinda.vinda.model.entity.ClientProfile client =
                com.vinda.vinda.model.entity.ClientProfile.builder().id(50L).fullName("Pepe").build();
        apptInCompanyA.setClient(client);
        when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
        AppointmentResponseDTO dto = new AppointmentResponseDTO();
        dto.setId(100L);
        when(appointmentService.saveAndMap(apptInCompanyA)).thenReturn(dto);

        mockMvc.perform(patch("/api/owner/appointments/100/no-show")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"justified\":false,\"note\":\"no vino\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100));

        // Justified=false MUST trigger a strike (negative case) — verifies anti-no-show enforcement.
        verify(strikeService, times(1)).addNoShowStrike(any(), eq(companyA), any(), any());
    }

    @Test
    @DisplayName("PATCH /{id}/no-show — owner de empresa B intenta marcar turno de empresa A → 404 (cross-tenant)")
    void markNoShow_crossTenant_returns404() throws Exception {
        // Owner A authenticated, but appointment lives in companyB → access denied.
        when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
        Appointment apptInCompanyB = Appointment.builder().id(200L).company(companyB).build();
        when(appointmentService.findById(200L)).thenReturn(apptInCompanyB);
        // Owner A is owner of companyA only — NOT companyB.
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.SUPERVISOR))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(patch("/api/owner/appointments/200/no-show")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isNotFound());

        // Critical: must NOT issue a strike if cross-tenant access fails.
        verify(strikeService, never()).addNoShowStrike(any(), any(), any(), any());
    }

    @Test
    @DisplayName("PATCH /{id}/no-show — turno en estado AVAILABLE (no CONFIRMED ni COMPLETED) → 422")
    void markNoShow_invalidStatus_returns422() throws Exception {
        // Controller throws IllegalStateException when status is invalid; GlobalExceptionHandler
        // maps that to 422 UNPROCESSABLE_ENTITY (not 400) — business rule violation, not malformed input.
        givenOwnerOfCompanyA();
        apptInCompanyA.setStatus(AppointmentStatus.AVAILABLE);
        when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);

        mockMvc.perform(patch("/api/owner/appointments/100/no-show")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("PATCH /{id}/cancel — owner cancela turno propio → 200 + service.cancelAppointment llamado")
    void cancel_happyPath_returns200() throws Exception {
        givenOwnerOfCompanyA();
        when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
        AppointmentResponseDTO dto = new AppointmentResponseDTO();
        dto.setId(100L);
        when(appointmentService.cancelAppointment(eq(100L), eq("Cliente avisó"), eq(com.vinda.vinda.model.enums.AppointmentActor.OWNER)))
                .thenReturn(dto);

        mockMvc.perform(patch("/api/owner/appointments/100/cancel")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"reason\":\"Cliente avisó\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100));
    }

    @Test
    @DisplayName("POST /{id}/approve-pending — turno PENDING_APPROVAL → 200 + status pasa a CONFIRMED")
    void approvePending_happyPath_returns200() throws Exception {
        givenOwnerOfCompanyA();
        apptInCompanyA.setStatus(AppointmentStatus.PENDING_APPROVAL);
        when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
        AppointmentResponseDTO dto = new AppointmentResponseDTO();
        dto.setId(100L);
        when(appointmentService.saveAndMap(apptInCompanyA)).thenReturn(dto);

        mockMvc.perform(post("/api/owner/appointments/100/approve-pending")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk());

        // Status MUST be CONFIRMED after approval — controller mutates the entity directly.
        // The test asserts via the saveAndMap interaction (controller calls it AFTER mutation).
        verify(appointmentService, times(1)).saveAndMap(argThat((Appointment a) ->
                a.getStatus() == AppointmentStatus.CONFIRMED));
    }

    @Test
    @DisplayName("POST /{id}/approve-pending — turno CONFIRMED (no PENDING) → 400 Bad Request")
    void approvePending_notPending_returns400() throws Exception {
        givenOwnerOfCompanyA();
        // Already CONFIRMED — controller should reject the approval.
        when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);

        mockMvc.perform(post("/api/owner/appointments/100/approve-pending")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        // No mutation should happen when status precondition fails.
        verify(appointmentService, never()).saveAndMap(any());
    }

    // ─── FIX-UX2 (F2 ANDY-HIGH-02 2026-05-22): unconfirm-manual endpoint ─────

    @Test
    @DisplayName("FIX-UX2 UC1: POST /unconfirm-manual happy path → 200 OK + service llamado con companyId")
    void unconfirmManual_happyPath_returns200() throws Exception {
        givenOwnerOfCompanyA();
        when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
        AppointmentResponseDTO dto = new AppointmentResponseDTO();
        dto.setId(100L);
        when(appointmentService.unconfirmManualAppointment(eq(100L), eq(10L)))
                .thenReturn(dto);

        mockMvc.perform(post("/api/owner/appointments/100/unconfirm-manual")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100));

        // El service recibe el companyId derivado del appointment (NO un companyId del request,
        // que sería vulnerable a tenant confusion).
        verify(appointmentService, times(1)).unconfirmManualAppointment(100L, 10L);
    }

    @Test
    @DisplayName("FIX-UX2 UC2: POST /unconfirm-manual cross-tenant → 404 (validateOwnerAccess fail)")
    void unconfirmManual_crossTenant_returns404() throws Exception {
        // Owner A intenta deshacer turno de empresa B → validateOwnerAccess rechaza
        when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
        Appointment apptInCompanyB = Appointment.builder().id(200L).company(companyB).build();
        when(appointmentService.findById(200L)).thenReturn(apptInCompanyB);
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.SUPERVISOR))
                .thenReturn(Collections.emptyList());

        mockMvc.perform(post("/api/owner/appointments/200/unconfirm-manual")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound());

        // Critical: NO debe invocar el service si el ownership check falla
        verify(appointmentService, never()).unconfirmManualAppointment(anyLong(), anyLong());
    }

    @Test
    @DisplayName("FIX-UX2 UC3: POST /unconfirm-manual con ventana expirada → 422 (IllegalStateException del service)")
    void unconfirmManual_windowExpired_returns422() throws Exception {
        // Simula que el service lanza IllegalStateException ("Ya pasó el tiempo para deshacer").
        // GlobalExceptionHandler mapea a 422 UNPROCESSABLE_ENTITY.
        givenOwnerOfCompanyA();
        when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
        when(appointmentService.unconfirmManualAppointment(eq(100L), eq(10L)))
                .thenThrow(new IllegalStateException("Ya pasó el tiempo para deshacer (límite 5min). Tiempo transcurrido: 12min."));

        mockMvc.perform(post("/api/owner/appointments/100/unconfirm-manual")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnprocessableEntity());
    }

    @Test
    @DisplayName("FIX-UX2 UC4: POST /unconfirm-manual turno huérfano (company=null) → 403 (PENTEST-OFF-03 fail-closed)")
    void unconfirmManual_orphanAppointment_returns403() throws Exception {
        when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
        Appointment orphan = Appointment.builder()
                .id(999L)
                .company(null)
                .status(AppointmentStatus.CONFIRMED)
                .build();
        when(appointmentService.findById(999L)).thenReturn(orphan);

        mockMvc.perform(post("/api/owner/appointments/999/unconfirm-manual")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON))
                .andExpect(status().isForbidden());

        verify(appointmentService, never()).unconfirmManualAppointment(anyLong(), anyLong());
    }

    // ─── PENTEST-OFF-03: turno huérfano (company == null) — fail-closed ──────

    @Test
    @DisplayName("PENTEST-OFF-03 — PATCH no-show con turno huérfano (company=null) → 403 FORBIDDEN")
    void markNoShow_orphanAppointment_companNull_returns403() throws Exception {
        // PENTEST-OFF-03: antes del fix, validateOwnerAccess hacía "if (company == null) return"
        // (fail-open), permitiendo que cualquier owner acceda a turnos huérfanos.
        // Después del fix, debe lanzar AccessDeniedException → GlobalExceptionHandler → 403.
        when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
        Appointment orphanAppointment = Appointment.builder()
                .id(999L)
                .company(null) // turno huérfano — sin empresa asociada
                .status(AppointmentStatus.CONFIRMED)
                .build();
        when(appointmentService.findById(999L)).thenReturn(orphanAppointment);

        mockMvc.perform(patch("/api/owner/appointments/999/no-show")
                        .principal(ownerAuth())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden()); // fail-closed, no fail-open

        // Critical: con company==null el owner NO debe poder mutar el turno
        verify(appointmentService, never()).saveAndMap(any());
        verify(strikeService, never()).addNoShowStrike(any(), any(), any(), any());
    }
}

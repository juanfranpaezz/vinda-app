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
import org.junit.jupiter.api.Nested;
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

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * MT-APPT-01..MT-APPT-07 — cross-tenant regression suite para {@link OwnerAppointmentController}.
 *
 * Cubre los endpoints que NO tenían tests de cross-tenant en {@link OwnerAppointmentControllerTest}:
 * - mark-attended (PATCH /{id}/mark-attended)
 * - reject-pending (POST /{id}/reject-pending)
 * - confirm-manual (POST /{id}/confirm-manual)
 * - update-payment (PATCH /{id}/payment)
 * - pending-manual list (GET /pending-manual)
 *
 * Invariante R-04: ningún endpoint debe devolver datos ni mutar estado de un turno
 * perteneciente a una empresa distinta a la del caller.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("OwnerAppointmentController — cross-tenant + lifecycle (endpoints faltantes)")
class OwnerAppointmentControllerCrossTenantTest {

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
    private Appointment apptInCompanyB;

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
        ownerA.setRole(com.vinda.vinda.model.enums.AccountRole.USER);

        companyA = Company.builder().id(10L).owner(ownerA).build();
        companyB = Company.builder().id(20L).build(); // empresa AJENA

        apptInCompanyA = Appointment.builder()
                .id(100L)
                .company(companyA)
                .status(AppointmentStatus.CONFIRMED)
                .date(LocalDate.now().plusDays(1))
                .startTime(LocalTime.of(10, 0))
                .build();

        apptInCompanyB = Appointment.builder()
                .id(200L)
                .company(companyB)
                .status(AppointmentStatus.CONFIRMED)
                .date(LocalDate.now().plusDays(1))
                .startTime(LocalTime.of(14, 0))
                .build();
    }

    /** Owner A autenticado, mapeado a companyA (caso non-cross-tenant). */
    private void givenOwnerOfCompanyA() {
        when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));
    }

    /** Owner A autenticado, intenta acceder a turno de companyB. */
    private void givenOwnerAAccessingCompanyB() {
        when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
        when(appointmentService.findById(200L)).thenReturn(apptInCompanyB);
        when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.SUPERVISOR))
                .thenReturn(Collections.emptyList());
    }

    private Authentication ownerAuth() {
        return new UsernamePasswordAuthenticationToken("owner-a@test.com", "n/a");
    }

    // ─── mark-attended ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("PATCH /{id}/mark-attended")
    class MarkAttended {

        @Test
        @DisplayName("MT-APPT-01: owner empresa A intenta mark-attended turno de empresa B → 404, service NO mutado")
        void crossTenant_returns404_noServiceCall() throws Exception {
            givenOwnerAAccessingCompanyB();

            mockMvc.perform(patch("/api/owner/appointments/200/mark-attended")
                            .principal(ownerAuth()))
                    .andExpect(status().isNotFound());

            // R-04: el turno de companyB NO debe ser mutado ni leído por service
            verify(appointmentService, never()).saveAndMap(any());
            // El strike removal tampoco debe ejecutarse — turno ajeno
            verify(strikeService, never()).removeLastNoShowStrike(any(), any());
            verify(loyaltyService, never()).grantStampForCompletedAppointment(any());
        }

        @Test
        @DisplayName("MT-APPT-02: mark-attended happy path CONFIRMED → 200 + status=COMPLETED + loyaltyStamp otorgado")
        void happyPath_confirmed_returns200_statusCompleted() throws Exception {
            // turno CONFIRMED (no era NO_SHOW) → wasNoShowWithStrike=false → no strike removal
            givenOwnerOfCompanyA();
            when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);
            when(appointmentService.saveAndMap(apptInCompanyA)).thenReturn(dto);

            mockMvc.perform(patch("/api/owner/appointments/100/mark-attended")
                            .principal(ownerAuth()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // El controller muta el appointment a COMPLETED antes de llamar saveAndMap
            verify(appointmentService, times(1)).saveAndMap(argThat((Appointment a) ->
                    a.getStatus() == AppointmentStatus.COMPLETED));

            // No era NO_SHOW unjustified → NO debe quitar strike
            verify(strikeService, never()).removeLastNoShowStrike(any(), any());

            // loyaltyService.grantStamp SIEMPRE se llama (aunque falle con catch)
            verify(loyaltyService, times(1)).grantStampForCompletedAppointment(apptInCompanyA);
        }

        @Test
        @DisplayName("MT-APPT-03: mark-attended turno NO_SHOW unjustified + client → 200 + strike removido")
        void noShowUnjustified_returnsOk_andRemovesStrike() throws Exception {
            // Turno que estaba en NO_SHOW (no-justified) — al marcar attended debe remover el strike
            givenOwnerOfCompanyA();
            com.vinda.vinda.model.entity.ClientProfile client =
                    com.vinda.vinda.model.entity.ClientProfile.builder().id(50L).fullName("Pepe").build();
            apptInCompanyA.setStatus(AppointmentStatus.NO_SHOW);
            apptInCompanyA.setNoShowJustified(false); // unjustified → debería haber generado strike
            apptInCompanyA.setClient(client);

            when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);
            when(appointmentService.saveAndMap(apptInCompanyA)).thenReturn(dto);

            mockMvc.perform(patch("/api/owner/appointments/100/mark-attended")
                            .principal(ownerAuth()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // Status debe quedar COMPLETED
            verify(appointmentService, times(1)).saveAndMap(argThat((Appointment a) ->
                    a.getStatus() == AppointmentStatus.COMPLETED));

            // El strike debe removerse — era NO_SHOW unjustified con cliente
            verify(strikeService, times(1)).removeLastNoShowStrike(client, companyA);
        }

        @Test
        @DisplayName("MT-APPT-04: mark-attended turno AVAILABLE (no CONFIRMED/NO_SHOW) → 422")
        void invalidStatus_returns422() throws Exception {
            givenOwnerOfCompanyA();
            apptInCompanyA.setStatus(AppointmentStatus.AVAILABLE);
            when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);

            mockMvc.perform(patch("/api/owner/appointments/100/mark-attended")
                            .principal(ownerAuth()))
                    .andExpect(status().isUnprocessableEntity());

            verify(appointmentService, never()).saveAndMap(any());
        }
    }

    // ─── reject-pending ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("POST /{id}/reject-pending")
    class RejectPending {

        @Test
        @DisplayName("MT-APPT-05: owner empresa A rechaza turno PENDING de empresa B → 404, no mutación")
        void crossTenant_returns404_noMutation() throws Exception {
            givenOwnerAAccessingCompanyB();
            apptInCompanyB.setStatus(AppointmentStatus.PENDING_APPROVAL);

            mockMvc.perform(post("/api/owner/appointments/200/reject-pending")
                            .principal(ownerAuth())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"no puedo\"}"))
                    .andExpect(status().isNotFound());

            // R-04: turno ajeno NO debe ser mutado
            verify(appointmentService, never()).saveAndMap(any());
        }

        @Test
        @DisplayName("MT-APPT-06: reject-pending PENDING_APPROVAL → 200 + slot liberado (status=AVAILABLE, client=null)")
        void happyPath_pendingApproval_slotReleased() throws Exception {
            // El controller hace appointment.cancel() + setStatus(AVAILABLE) + setClient(null)
            // Esto libera el slot para que otro cliente pueda reservar
            givenOwnerOfCompanyA();
            apptInCompanyA.setStatus(AppointmentStatus.PENDING_APPROVAL);
            com.vinda.vinda.model.entity.ClientProfile client =
                    com.vinda.vinda.model.entity.ClientProfile.builder().id(50L).fullName("Pepe").build();
            apptInCompanyA.setClient(client);

            when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);
            when(appointmentService.saveAndMap(apptInCompanyA)).thenReturn(dto);

            mockMvc.perform(post("/api/owner/appointments/100/reject-pending")
                            .principal(ownerAuth())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"reason\":\"No hay lugar\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // El slot debe quedar liberado: status=AVAILABLE, client=null, participants=0
            verify(appointmentService, times(1)).saveAndMap(argThat((Appointment a) ->
                    a.getStatus() == AppointmentStatus.AVAILABLE
                    && a.getClient() == null
                    && a.getCurrentParticipants() == 0));
        }

        @Test
        @DisplayName("MT-APPT-07: reject-pending turno CONFIRMED (no PENDING) → 400 (precondición falla)")
        void notPending_returns400() throws Exception {
            givenOwnerOfCompanyA();
            // apptInCompanyA.status = CONFIRMED (default en setUp), no PENDING_APPROVAL
            when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);

            mockMvc.perform(post("/api/owner/appointments/100/reject-pending")
                            .principal(ownerAuth())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isBadRequest());

            // No debe mutar el turno si la precondición no se cumple
            verify(appointmentService, never()).saveAndMap(any());
        }
    }

    // ─── confirm-manual ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("POST /{id}/confirm-manual")
    class ConfirmManual {

        @Test
        @DisplayName("MT-APPT-08: owner empresa A intenta confirm-manual turno de empresa B → 404")
        void crossTenant_returns404() throws Exception {
            givenOwnerAAccessingCompanyB();

            mockMvc.perform(post("/api/owner/appointments/200/confirm-manual")
                            .principal(ownerAuth()))
                    .andExpect(status().isNotFound());

            // R-04: service NO debe ejecutarse para turno ajeno
            verify(appointmentService, never()).confirmManualAppointment(anyLong(), anyLong());
        }

        @Test
        @DisplayName("MT-APPT-09: confirm-manual happy path → 200 + service llamado con (id, companyId) correctos")
        void happyPath_returns200_serviceCalledWithCorrectIds() throws Exception {
            // Verifica que el companyId pasado al service proviene del appointment (no del request),
            // evitando la vulnerabilidad de tenant confusion donde el caller puede inyectar companyId ajeno.
            givenOwnerOfCompanyA();
            when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);
            when(appointmentService.confirmManualAppointment(eq(100L), eq(10L))).thenReturn(dto);

            mockMvc.perform(post("/api/owner/appointments/100/confirm-manual")
                            .principal(ownerAuth()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // companyId=10 viene del appointment.company.id, NO del request body
            // Esto es crítico: si viniera del body, un atacante podría pasar companyId=1 (empresa de otro)
            verify(appointmentService, times(1)).confirmManualAppointment(100L, 10L);
        }

        @Test
        @DisplayName("MT-APPT-10: confirm-manual turno huérfano (company=null) → 403 fail-closed")
        void orphanAppointment_returns403() throws Exception {
            // PENTEST-OFF-03: turno sin empresa → fail-closed (no fail-open)
            when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
            Appointment orphan = Appointment.builder()
                    .id(999L)
                    .company(null)
                    .status(AppointmentStatus.CONFIRMED)
                    .build();
            when(appointmentService.findById(999L)).thenReturn(orphan);

            mockMvc.perform(post("/api/owner/appointments/999/confirm-manual")
                            .principal(ownerAuth()))
                    .andExpect(status().isForbidden());

            verify(appointmentService, never()).confirmManualAppointment(anyLong(), anyLong());
        }
    }

    // ─── update-payment ───────────────────────────────────────────────────────

    @Nested
    @DisplayName("PATCH /{id}/payment")
    class UpdatePayment {

        @Test
        @DisplayName("MT-APPT-11: owner empresa A intenta actualizar pago de turno empresa B → 404")
        void crossTenant_returns404_noPaymentUpdate() throws Exception {
            // Vulnerabilidad de data exfiltration via payment mark:
            // sin este test no había forma de verificar que el payment endpoint respeta R-04
            givenOwnerAAccessingCompanyB();

            mockMvc.perform(patch("/api/owner/appointments/200/payment")
                            .principal(ownerAuth())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"paid\":true,\"paymentMethod\":\"CASH\"}"))
                    .andExpect(status().isNotFound());

            // R-04: NO debe procesarse el pago de un turno ajeno
            verify(appointmentService, never()).updatePayment(anyLong(), any(), any());
        }

        @Test
        @DisplayName("MT-APPT-12: update payment happy path paid=true + CASH → 200 + service con company del appointment")
        void happyPath_paid_returns200() throws Exception {
            givenOwnerOfCompanyA();
            when(appointmentService.findById(100L)).thenReturn(apptInCompanyA);
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);
            when(appointmentService.updatePayment(eq(100L), any(), eq(companyA))).thenReturn(dto);

            mockMvc.perform(patch("/api/owner/appointments/100/payment")
                            .principal(ownerAuth())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"paid\":true,\"paymentMethod\":\"CASH\"}"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));

            // El service recibe la Company del appointment (not del request) — R-04 anti-confusion
            verify(appointmentService, times(1)).updatePayment(eq(100L), any(), eq(companyA));
        }

        @Test
        @DisplayName("MT-APPT-13: update payment sin paid → 400 (validación @NotNull en MarkAppointmentPaymentRequestDTO)")
        void missingPaid_returns400() throws Exception {
            // La validación @NotNull en paid falla en Spring MVC ANTES de que el método del
            // controller se ejecute — por lo tanto validateOwnerAccess nunca se llama y
            // los stubs de auth no son necesarios aquí. Separado de givenOwnerOfCompanyA()
            // intencionalmente para no registrar stubs innecesarios (Mockito STRICT mode).
            mockMvc.perform(patch("/api/owner/appointments/100/payment")
                            .principal(ownerAuth())
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"paymentMethod\":\"CASH\"}")) // paid ausente → @NotNull falla
                    .andExpect(status().isBadRequest());

            // Spring MVC rechaza antes del controller → service nunca se ejecuta
            verify(appointmentService, never()).updatePayment(anyLong(), any(), any());
        }
    }

    // ─── pending-manual list ──────────────────────────────────────────────────

    @Nested
    @DisplayName("GET /pending-manual")
    class PendingManual {

        @Test
        @DisplayName("MT-APPT-14: owner autenticado con empresa → 200 + lista de DTOs del endpoint")
        void happyPath_returns200_withList() throws Exception {
            // El endpoint resuelve la empresa via getOwnerCompany(user) — NO via path param
            // Esto ya garantiza R-04 (no hay companyId en el path para confundir)
            when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
            when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));

            AppointmentResponseDTO pendingDto = new AppointmentResponseDTO();
            pendingDto.setId(300L);
            when(appointmentService.getManualPendingAppointments(10L))
                    .thenReturn(List.of(pendingDto));

            mockMvc.perform(get("/api/owner/appointments/pending-manual")
                            .principal(ownerAuth()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(1))
                    .andExpect(jsonPath("$[0].id").value(300)); // asserta el body, no solo 200

            // El companyId que llega al service debe ser el de la empresa del caller autenticado
            verify(appointmentService, times(1)).getManualPendingAppointments(10L);
        }

        @Test
        @DisplayName("MT-APPT-15: owner sin empresa asociada → 403 AccessDenied")
        void noCompany_returns403() throws Exception {
            // Si el owner no tiene empresa (error de setup) el endpoint rechaza con AccessDenied
            when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
            when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.empty());

            mockMvc.perform(get("/api/owner/appointments/pending-manual")
                            .principal(ownerAuth()))
                    .andExpect(status().isForbidden());

            // Sin empresa → NO debe consultar ningún dato
            verify(appointmentService, never()).getManualPendingAppointments(anyLong());
        }

        @Test
        @DisplayName("MT-APPT-16: pending-manual empresa con 0 turnos → 200 + array vacío")
        void emptyList_returns200_emptyArray() throws Exception {
            when(userAccountService.findByEmail("owner-a@test.com")).thenReturn(ownerA);
            when(userCompanyContextService.getOwnerCompany(ownerA)).thenReturn(Optional.of(companyA));
            when(appointmentService.getManualPendingAppointments(10L))
                    .thenReturn(Collections.emptyList());

            mockMvc.perform(get("/api/owner/appointments/pending-manual")
                            .principal(ownerAuth()))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$").isArray())
                    .andExpect(jsonPath("$.length()").value(0));
        }
    }
}

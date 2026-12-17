package com.vinda.vinda.controller.owner;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.owner.OwnerClientNotesSummaryDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.repository.ClientBlockRepository;
import com.vinda.vinda.repository.ClientCreditPackageRepository;
import com.vinda.vinda.repository.ClientMembershipRepository;
import com.vinda.vinda.repository.ClientStrikeRepository;
import com.vinda.vinda.service.ClientNoteService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.core.env.Environment;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Collections;
import java.util.List;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * MT-CLI-01..MT-CLI-06 — cross-tenant regression suite para {@link OwnerClientsController}.
 *
 * {@link OwnerClientsControllerTest} ya cubre el happy path del list y el cross-tenant básico
 * del list. Esta clase cubre los endpoints que FALTABAN:
 * - GET /{clientId}/detail  (datos completos de un cliente — PII sensible)
 * - GET /{clientId}/notes   (notas profesionales — confidencial)
 *
 * Invariante R-04: un owner de empresa A NO puede ver historial de clientes,
 * notas clínicas ni datos PII de empresa B, aunque conozca el clientId numérico.
 */
@ExtendWith(MockitoExtension.class)
// LENIENT: los helpers de setup registran stubs que varían en uso según el path del controller
// (ej: resolveAndValidate solo consulta SUPERVISOR si OWNER list está vacía). Sin lenient,
// Mockito lanzaría UnnecessaryStubbingException en los tests cross-tenant donde el SUPERVISOR
// check nunca se ejecuta. Los stubs son correctos — el error sería no hacer el check.
@MockitoSettings(strictness = Strictness.LENIENT)
@DisplayName("OwnerClientsController — cross-tenant getClientDetail + getClientNotes")
class OwnerClientsControllerCrossTenantTest {

    private MockMvc mockMvc;

    @Mock private AppointmentRepository appointmentRepository;
    @Mock private ClientMembershipRepository clientMembershipRepository;
    @Mock private ClientCreditPackageRepository clientCreditPackageRepository;
    @Mock private ClientStrikeRepository clientStrikeRepository;
    @Mock private ClientBlockRepository clientBlockRepository;
    @Mock private ClientNoteService clientNoteService;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private OwnerClientsController controller;

    private UserAccount ownerA;
    private Company companyA;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        ownerA = new UserAccount();
        ownerA.setId(1L);
        ownerA.setRole(com.vinda.vinda.model.enums.AccountRole.USER);
        companyA = Company.builder().id(10L).owner(ownerA).build();
    }

    /** Owner A autenticado con companyA (caso same-tenant). */
    private void givenOwnerOfCompanyA() {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA));
    }

    /** Owner A autenticado pero solicitando companyId=99 (empresa ajena). */
    private void givenOwnerAAccessingForeignCompany() {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerA);
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.OWNER))
                .thenReturn(List.of(companyA)); // solo tiene companyA(id=10)
        when(userCompanyContextService.getCompaniesByRole(ownerA, UserRole.SUPERVISOR))
                .thenReturn(Collections.emptyList());
    }

    // ─── GET /{clientId}/detail ───────────────────────────────────────────────

    @Nested
    @DisplayName("GET /{companyId}/clients/{clientId}/detail")
    class ClientDetail {

        @Test
        @DisplayName("MT-CLI-01: owner empresa A pide detalle de cliente de empresa B → 403, sin query PII")
        void crossTenant_returns403_noPiiQuery() throws Exception {
            // CRÍTICO: datos de detalle incluyen historial completo, membresías, créditos, notas.
            // Un owner de empresa A NO debe poder ver estos datos de empresa B, aunque
            // tenga el clientId (enumeración por ID numérico).
            givenOwnerAAccessingForeignCompany();

            // companyId=99 es empresa ajena → resolveAndValidate debe rechazar antes de any query
            mockMvc.perform(get("/api/owner/companies/99/clients/50/detail"))
                    .andExpect(status().isForbidden());

            // R-04: ningún dato del cliente de empresa 99 debe ser leído
            verify(appointmentRepository, never()).findClientHistoryByCompany(anyLong(), anyLong(), any());
            verify(appointmentRepository, never()).countAppointmentsByStatusForClient(anyLong(), anyLong());
            verify(clientMembershipRepository, never()).findByCompanyIdAndClientIdAndStatus(anyLong(), anyLong(), any());
            verify(clientCreditPackageRepository, never()).findByClientIdAndCompanyIdAndIsActive(anyLong(), anyLong(), anyBoolean());
        }

        @Test
        @DisplayName("MT-CLI-02: owner empresa A pide detalle de cliente propio con historial → 200 + campos del DTO")
        void sameCompany_returns200_withClientData() throws Exception {
            givenOwnerOfCompanyA();

            // Simular historial de appointments del cliente en companyA
            com.vinda.vinda.model.entity.ClientProfile clientProfile =
                    com.vinda.vinda.model.entity.ClientProfile.builder()
                            .id(50L)
                            .fullName("Ana García")
                            .phone("1122334455")
                            .build();
            Appointment appt = Appointment.builder()
                    .id(300L)
                    .company(companyA)
                    .status(AppointmentStatus.COMPLETED)
                    .date(LocalDate.of(2026, 5, 1))
                    .startTime(LocalTime.of(10, 0))
                    .endTime(LocalTime.of(11, 0))
                    .client(clientProfile)
                    .build();

            Page<Appointment> historyPage = new PageImpl<>(List.of(appt));
            when(appointmentRepository.findClientHistoryByCompany(eq(10L), eq(50L), any(PageRequest.class)))
                    .thenReturn(historyPage);
            // List.of(new Object[]{...}) retorna List<Object> por type-erasure. Se usa ArrayList
            // con generics explícitos para satisfacer el return type List<Object[]> del repositorio.
            List<Object[]> statusCounts = new java.util.ArrayList<>();
            statusCounts.add(new Object[]{AppointmentStatus.COMPLETED, 1L});
            when(appointmentRepository.countAppointmentsByStatusForClient(eq(10L), eq(50L)))
                    .thenReturn(statusCounts);
            when(clientStrikeRepository.findByClientIdAndCompanyId(eq(50L), eq(10L)))
                    .thenReturn(java.util.Optional.empty());
            when(clientBlockRepository.isClientBlocked(eq(50L), eq(10L))).thenReturn(false);

            mockMvc.perform(get("/api/owner/companies/10/clients/50/detail"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.clientId").value(50))
                    .andExpect(jsonPath("$.fullName").value("Ana García"))
                    .andExpect(jsonPath("$.totalAppointments").value(1))
                    .andExpect(jsonPath("$.completedAppointments").value(1))
                    .andExpect(jsonPath("$.strikeCount").value(0))
                    .andExpect(jsonPath("$.isBlocked").value(false))
                    .andExpect(jsonPath("$.appointments").isArray())
                    .andExpect(jsonPath("$.appointments.length()").value(1))
                    .andExpect(jsonPath("$.appointments[0].appointmentId").value(300))
                    .andExpect(jsonPath("$.appointments[0].status").value("COMPLETED"));
        }

        @Test
        @DisplayName("MT-CLI-03: cliente sin appointments en esta empresa → 403 AccessDenied (no data leak via 404)")
        void clientNotInCompany_returns403() throws Exception {
            // Si el clientId no tiene turnos en esta empresa, el controller hace
            // throw AccessDeniedException("Cliente no encontrado en esta empresa")
            // IMPORTANTE: devuelve 403 (no 404) para no confirmar existencia de IDs ajenos
            givenOwnerOfCompanyA();
            when(appointmentRepository.findClientHistoryByCompany(eq(10L), eq(999L), any(PageRequest.class)))
                    .thenReturn(Page.empty());

            mockMvc.perform(get("/api/owner/companies/10/clients/999/detail"))
                    .andExpect(status().isForbidden()); // no 404 — previene enumeración de clientIds
        }

        @Test
        @DisplayName("MT-CLI-04: visitedOnly (sin UserAccount) → 200 + email y phone son null (privacidad)")
        void visitedOnlyClient_emailAndPhoneAreNull() throws Exception {
            // R-04 de privacidad: cliente sin cuenta VINDA (solo visitó) → no exponer email/phone
            givenOwnerOfCompanyA();

            // ClientProfile sin userAccount = "visitedOnly"
            com.vinda.vinda.model.entity.ClientProfile visitedProfile =
                    com.vinda.vinda.model.entity.ClientProfile.builder()
                            .id(51L)
                            .fullName("Sin Cuenta")
                            .phone("0000000000")
                            .userAccount(null) // NO tiene cuenta VINDA
                            .build();
            Appointment appt = Appointment.builder()
                    .id(301L)
                    .company(companyA)
                    .status(AppointmentStatus.COMPLETED)
                    .date(LocalDate.of(2026, 5, 2))
                    .startTime(LocalTime.of(9, 0))
                    .client(visitedProfile)
                    .build();

            Page<Appointment> historyPage = new PageImpl<>(List.of(appt));
            when(appointmentRepository.findClientHistoryByCompany(eq(10L), eq(51L), any(PageRequest.class)))
                    .thenReturn(historyPage);
            when(appointmentRepository.countAppointmentsByStatusForClient(eq(10L), eq(51L)))
                    .thenReturn(Collections.emptyList());
            when(clientStrikeRepository.findByClientIdAndCompanyId(eq(51L), eq(10L)))
                    .thenReturn(java.util.Optional.empty());
            when(clientBlockRepository.isClientBlocked(eq(51L), eq(10L))).thenReturn(false);

            mockMvc.perform(get("/api/owner/companies/10/clients/51/detail"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.visitedOnly").value(true))
                    // Jackson serializa null como "email":null (no omite el campo).
                    // El assert correcto es que el valor sea null — no que el campo no exista.
                    // Esto verifica la regla de privacidad: email y phone NO se exponen para visitedOnly.
                    .andExpect(jsonPath("$.email").isEmpty())  // null serializado == isEmpty() en jsonPath
                    .andExpect(jsonPath("$.phone").isEmpty()); // idem
        }
    }

    // ─── GET /{clientId}/notes ────────────────────────────────────────────────

    @Nested
    @DisplayName("GET /{companyId}/clients/{clientId}/notes")
    class ClientNotes {

        @Test
        @DisplayName("MT-CLI-05: owner empresa A pide notas de cliente de empresa B → 403, sin query notas")
        void crossTenant_returns403_noNotesQuery() throws Exception {
            // Notas de profesionales son confidenciales — NUNCA deben cruzar tenants
            givenOwnerAAccessingForeignCompany();

            mockMvc.perform(get("/api/owner/companies/99/clients/50/notes"))
                    .andExpect(status().isForbidden());

            // R-04: el service de notas NO debe ser invocado con datos de empresa ajena
            verify(clientNoteService, never()).getOwnerClientNotes(anyLong(), anyLong());
        }

        @Test
        @DisplayName("MT-CLI-06: owner empresa A pide notas de su propio cliente → 200 + DTO con totalNotesCount")
        void sameCompany_returns200_withNotesSummary() throws Exception {
            givenOwnerOfCompanyA();

            OwnerClientNotesSummaryDTO summaryDTO = OwnerClientNotesSummaryDTO.builder()
                    .clientId(50L)
                    .clientName("Ana García")
                    .totalNotesCount(3)
                    .notes(null) // ownerCanReadNotes=false para este test → solo conteo
                    .build();
            when(clientNoteService.getOwnerClientNotes(eq(50L), eq(10L))).thenReturn(summaryDTO);

            mockMvc.perform(get("/api/owner/companies/10/clients/50/notes"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.clientId").value(50))
                    .andExpect(jsonPath("$.clientName").value("Ana García"))
                    .andExpect(jsonPath("$.totalNotesCount").value(3));

            // Verifica que el service recibió los IDs correctos del path (no hardcoded)
            verify(clientNoteService, times(1)).getOwnerClientNotes(50L, 10L);
        }
    }
}

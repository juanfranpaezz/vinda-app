package com.vinda.vinda.controller;

import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.waitlist.WaitlistResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.Service;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.repository.AppointmentRepository;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.ServiceService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.WaitlistService;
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
import java.util.List;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link WaitlistController}.
 *
 * Wave B5b#2 (2026-04-25): client-facing waitlist ops. Authentication required (CLIENT
 * role enforced at class level by @PreAuthorize, but tested here against the user-id
 * resolution path inside the controller).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("WaitlistController — join + accept/reject + cancel")
class WaitlistControllerTest {

    private MockMvc mockMvc;

    @Mock private WaitlistService waitlistService;
    @Mock private ServiceService serviceService;
    @Mock private ProfessionalProfileService professionalService;
    @Mock private AppointmentRepository appointmentRepository;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private WaitlistController controller;

    private UserAccount client;
    private Company companyA;
    private Service service;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();

        client = new UserAccount();
        client.setId(5L);
        client.setEmail("client@test.com");

        companyA = Company.builder().id(10L).name("Test Co").build();
        service = Service.builder().id(20L).name("Yoga").company(companyA).build();
    }

    private void givenAuthenticatedClient() {
        when(securityUtils.getCurrentUserId()).thenReturn(5L);
        when(userAccountService.findById(5L)).thenReturn(client);
    }

    @Test
    @DisplayName("POST / — cliente se anota a waitlist con service válido → 201 Created + DTO")
    void joinWaitlist_returns201() throws Exception {
        givenAuthenticatedClient();
        when(serviceService.getServiceById(20L)).thenReturn(service);

        WaitlistResponseDTO resp = new WaitlistResponseDTO(
                1L, 5L, "Cliente Test", 10L, "Test Co",
                20L, "Yoga", null, null,
                com.vinda.vinda.model.entity.Waitlist.WaitlistType.NEW_SLOT,
                null, null, true, null, null, null);
        when(waitlistService.joinWaitlist(any(com.vinda.vinda.model.entity.Waitlist.class)))
                .thenReturn(resp);

        mockMvc.perform(post("/api/waitlist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceId\":20,\"waitlistType\":\"NEW_SLOT\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.serviceName").value("Yoga"));
    }

    @Test
    @DisplayName("POST / — service inexistente → 400 Bad Request, sin joinWaitlist")
    void joinWaitlist_serviceNotFound_returns400() throws Exception {
        givenAuthenticatedClient();
        when(serviceService.getServiceById(999L)).thenReturn(null);

        mockMvc.perform(post("/api/waitlist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceId\":999,\"waitlistType\":\"NEW_SLOT\"}"))
                .andExpect(status().isBadRequest());

        verify(waitlistService, never()).joinWaitlist(any());
    }

    @Test
    @DisplayName("GET /my — cliente lista sus waitlists → 200 + array")
    void getMyWaitlists_returns200() throws Exception {
        givenAuthenticatedClient();
        WaitlistResponseDTO entry = new WaitlistResponseDTO(
                1L, 5L, "Cliente", 10L, "Co", 20L, "Yoga", null, null,
                com.vinda.vinda.model.entity.Waitlist.WaitlistType.NEW_SLOT,
                null, null, true, null, null, null);
        when(waitlistService.getUserWaitlists(5L)).thenReturn(List.of(entry));

        mockMvc.perform(get("/api/waitlist/my"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].id").value(1));
    }

    @Test
    @DisplayName("DELETE /{id} — cliente cancela su waitlist → 204 + service.cancel con su userId")
    void cancelWaitlist_returns204() throws Exception {
        givenAuthenticatedClient();

        mockMvc.perform(delete("/api/waitlist/42"))
                .andExpect(status().isNoContent());

        // Critical: cancel must receive the AUTHENTICATED user's id, not a path/query param —
        // prevents user A from cancelling user B's waitlist.
        verify(waitlistService, times(1)).cancelWaitlist(eq(42L), eq(5L));
    }

    // ─── PENTEST-OFF-06: IDOR en currentAppointmentId ────────────────────────

    @Test
    @DisplayName("PENTEST-OFF-06 — POST / con currentAppointmentId ajeno → 403 FORBIDDEN")
    void joinWaitlist_currentAppointmentBelongsToOtherUser_returns403() throws Exception {
        // PENTEST-OFF-06: cliente A intenta crear una waitlist con un turno del cliente B.
        // El turno existe en la DB pero su bookedByUser.id es 99 (no el 5 del usuario logueado).
        givenAuthenticatedClient();
        when(serviceService.getServiceById(20L)).thenReturn(service);

        UserAccount otherUser = new UserAccount();
        otherUser.setId(99L); // distinto al cliente autenticado (id=5)

        Appointment appointmentOfOtherUser = Appointment.builder()
                .id(77L)
                .bookedByUser(otherUser)
                .build();
        when(appointmentRepository.findById(77L)).thenReturn(Optional.of(appointmentOfOtherUser));

        mockMvc.perform(post("/api/waitlist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceId\":20,\"waitlistType\":\"CANCELLATION\",\"currentAppointmentId\":77}"))
                .andExpect(status().isForbidden()); // IDOR bloqueado

        verify(waitlistService, never()).joinWaitlist(any());
    }

    @Test
    @DisplayName("PENTEST-OFF-06 — POST / con currentAppointmentId propio → 201 Created (happy path CANCELLATION)")
    void joinWaitlist_currentAppointmentBelongsToCurrentUser_returns201() throws Exception {
        // Caso espejo: el mismo turno del usuario autenticado → debe funcionar correctamente.
        givenAuthenticatedClient();
        when(serviceService.getServiceById(20L)).thenReturn(service);

        // bookedByUser.id = 5 (mismo que el usuario logueado)
        Appointment ownAppointment = Appointment.builder()
                .id(88L)
                .bookedByUser(client)  // client.id = 5
                .build();
        when(appointmentRepository.findById(88L)).thenReturn(Optional.of(ownAppointment));

        WaitlistResponseDTO resp = new WaitlistResponseDTO(
                2L, 5L, "Cliente Test", 10L, "Test Co",
                20L, "Yoga", null, null,
                com.vinda.vinda.model.entity.Waitlist.WaitlistType.CANCELLATION,
                null, null, true, null, null, null);
        when(waitlistService.joinWaitlist(any(com.vinda.vinda.model.entity.Waitlist.class)))
                .thenReturn(resp);

        mockMvc.perform(post("/api/waitlist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceId\":20,\"waitlistType\":\"CANCELLATION\",\"currentAppointmentId\":88}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(2));

        verify(waitlistService, times(1)).joinWaitlist(any());
    }

    @Test
    @DisplayName("PENTEST-OFF-06 — POST / con currentAppointmentId cuyo bookedByUser es null → 403")
    void joinWaitlist_currentAppointmentBookedByUserNull_returns403() throws Exception {
        // Turno legacy sin bookedByUser (campo nullable por retrocompat) — debe bloquear por precaución.
        // R-46: fail-closed: si no podemos verificar la pertenencia, rechazamos.
        givenAuthenticatedClient();
        when(serviceService.getServiceById(20L)).thenReturn(service);

        Appointment legacyAppointment = Appointment.builder()
                .id(55L)
                .bookedByUser(null) // sin bookedByUser — ambiguo, fail-closed
                .build();
        when(appointmentRepository.findById(55L)).thenReturn(Optional.of(legacyAppointment));

        mockMvc.perform(post("/api/waitlist")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"serviceId\":20,\"waitlistType\":\"CANCELLATION\",\"currentAppointmentId\":55}"))
                .andExpect(status().isForbidden());

        verify(waitlistService, never()).joinWaitlist(any());
    }
}

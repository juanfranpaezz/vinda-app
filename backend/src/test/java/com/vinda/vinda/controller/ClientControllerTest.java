package com.vinda.vinda.controller;

import com.vinda.vinda.controller.client.ClientController;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.client.ClientResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.ClientProfileResolver;
import com.vinda.vinda.service.PersonalEventService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.utils.SecurityUtils;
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
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ClientController")
class ClientControllerTest {

    private MockMvc mockMvc;

    @Mock private ClientProfileService clientProfileService;
    @Mock private AppointmentService appointmentService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ClientProfileResolver clientProfileResolver;
    @Mock private UserAccountService userAccountService;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private FamilyMemberService familyMemberService;
    @Mock private PersonalEventService personalEventService;

    @InjectMocks private ClientController controller;

    private UserAccount userAccount;
    private ClientProfile clientProfile;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(Collections.emptyList(), org.mockito.Mockito.mock(Environment.class)))
                .build();

        userAccount = new UserAccount();
        userAccount.setId(1L);
        // Refactor 2026-04-27: com.vinda.vinda.model.enums.AccountRole.USER eliminado → AccountRole.USER.
        userAccount.setRole(com.vinda.vinda.model.enums.AccountRole.USER);

        clientProfile = ClientProfile.builder()
                .id(10L).fullName("Test Client").userAccount(userAccount).build();

        lenient().when(securityUtils.getCurrentUserId()).thenReturn(1L);
        lenient().when(userAccountService.findById(1L)).thenReturn(userAccount);
        lenient().when(clientProfileResolver.resolveClientProfile(userAccount)).thenReturn(clientProfile);
        lenient().when(personalEventService.buildAgendaEvents(anyLong(), any(), any()))
                .thenReturn(Collections.emptyList());
    }

    @Nested
    @DisplayName("Profile")
    class Profile {

        @Test
        @DisplayName("GET /api/client/me → retorna perfil del cliente")
        void getMyProfile_returnsOk() throws Exception {
            ClientResponseDTO dto = new ClientResponseDTO();
            dto.setId(10L);
            dto.setFullName("Test Client");
            when(clientProfileService.getProfile(10L)).thenReturn(dto);

            mockMvc.perform(get("/api/client/me"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullName").value("Test Client"));
        }

        @Test
        @DisplayName("PUT /api/client/me → actualiza perfil")
        void updateMyProfile_returnsOk() throws Exception {
            ClientResponseDTO dto = new ClientResponseDTO();
            dto.setId(10L);
            dto.setFullName("Updated Name");
            when(clientProfileService.updateProfile(eq(10L), any())).thenReturn(dto);

            String body = """
                    {"fullName":"Updated Name","phone":"+541155551234"}
                    """;

            mockMvc.perform(put("/api/client/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullName").value("Updated Name"));
        }
    }

    @Nested
    @DisplayName("Booking")
    class Booking {

        @Test
        @DisplayName("POST /appointments/{id}/book — turno AVAILABLE → 200")
        void bookAppointment_available_returnsOk() throws Exception {
            Appointment appointment = Appointment.builder()
                    .id(100L).status(AppointmentStatus.AVAILABLE).build();
            AppointmentResponseDTO responseDTO = new AppointmentResponseDTO();
            responseDTO.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(appointment);
            when(appointmentService.joinAppointment(100L, clientProfile)).thenReturn(responseDTO);

            mockMvc.perform(post("/api/client/appointments/100/book"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));
        }

        @Test
        @DisplayName("POST /appointments/{id}/book — turno CONFIRMED → 422")
        void bookAppointment_notAvailable_throwsError() throws Exception {
            Appointment appointment = Appointment.builder()
                    .id(100L).status(AppointmentStatus.CONFIRMED).build();

            when(appointmentService.findById(100L)).thenReturn(appointment);

            mockMvc.perform(post("/api/client/appointments/100/book"))
                    .andExpect(status().isUnprocessableEntity());
        }
    }

    @Nested
    @DisplayName("Cancel")
    class Cancel {

        @Test
        @DisplayName("PATCH /appointments/{id}/cancel — turno propio → 200")
        void cancelAppointment_ownAppointment_returnsOk() throws Exception {
            Appointment appointment = Appointment.builder()
                    .id(100L).client(clientProfile).status(AppointmentStatus.CONFIRMED).build();
            AppointmentResponseDTO responseDTO = new AppointmentResponseDTO();
            responseDTO.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(appointment);
            when(appointmentService.cancelAppointment(eq(100L), any(), eq(com.vinda.vinda.model.enums.AppointmentActor.CLIENT)))
                    .thenReturn(responseDTO);

            String body = """
                    {"cancellationReason":"No puedo asistir"}
                    """;

            mockMvc.perform(patch("/api/client/appointments/100/cancel")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("PATCH /appointments/{id}/cancel — turno ajeno → 404")
        void cancelAppointment_notOwner_returns404() throws Exception {
            ClientProfile otherClient = ClientProfile.builder().id(99L).build();
            Appointment appointment = Appointment.builder()
                    .id(100L).client(otherClient).build();

            when(appointmentService.findById(100L)).thenReturn(appointment);

            mockMvc.perform(patch("/api/client/appointments/100/cancel")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isNotFound());
        }
    }

    @Nested
    @DisplayName("Request Appointment")
    class RequestAppointment {

        @Test
        @DisplayName("POST /appointments — profesional distinto → 201")
        void requestAppointment_returnsCreated() throws Exception {
            UserAccount profAccount = new UserAccount();
            profAccount.setId(50L);
            ProfessionalProfile professional = ProfessionalProfile.builder()
                    .id(20L).userAccount(profAccount).build();

            AppointmentResponseDTO responseDTO = new AppointmentResponseDTO();
            responseDTO.setId(100L);

            when(professionalProfileService.findById(20L)).thenReturn(professional);
            when(appointmentService.createAppointment(any(), any(), any(), any(), any(), any(), any(), any()))
                    .thenReturn(responseDTO);

            String body = """
                    {"patientId":10,"startAt":"2026-03-15T10:00:00","endAt":"2026-03-15T11:00:00","modality":"IN_PERSON"}
                    """;

            mockMvc.perform(post("/api/client/appointments")
                            .param("professionalId", "20")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated());
        }

        @Test
        @DisplayName("POST /appointments — mismo usuario → 422")
        void requestAppointment_selfBooking_throwsError() throws Exception {
            ProfessionalProfile professional = ProfessionalProfile.builder()
                    .id(20L).userAccount(userAccount).build();

            when(professionalProfileService.findById(20L)).thenReturn(professional);

            String body = """
                    {"patientId":10,"startAt":"2026-03-15T10:00:00","endAt":"2026-03-15T11:00:00","modality":"IN_PERSON"}
                    """;

            mockMvc.perform(post("/api/client/appointments")
                            .param("professionalId", "20")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnprocessableEntity());
        }
    }
}

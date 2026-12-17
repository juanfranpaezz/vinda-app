package com.vinda.vinda.controller;

import com.vinda.vinda.controller.professional.ProfessionalController;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.AppointmentStatus;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.ProfessionalCompanyAssignmentRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.service.*;
import com.vinda.vinda.service.finder.ClientFinderService;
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
import java.util.Optional;

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("ProfessionalController")
class ProfessionalControllerTest {

    private MockMvc mockMvc;

    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private ProfessionalClientLinkService clientLinkService;
    @Mock private ProfessionalScheduleService scheduleService;
    @Mock private AppointmentService appointmentService;
    @Mock private StrikeService strikeService;
    @Mock private ClientProfileService clientProfileService;
    @Mock private ClientFinderService clientFinderService;
    @Mock private ScheduleExceptionService scheduleExceptionService;
    @Mock private AvailabilityService availabilityService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ScheduleManagementService scheduleManagementService;
    @Mock private CompanyRepository companyRepository;
    @Mock private ProfessionalCompanyAssignmentRepository assignmentRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;

    @InjectMocks private ProfessionalController controller;

    private UserAccount userAccount;
    private ProfessionalProfile professional;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(Collections.emptyList(), org.mockito.Mockito.mock(Environment.class)))
                .build();

        userAccount = new UserAccount();
        userAccount.setId(1L);
        userAccount.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; PROFESSIONAL intra-empresa via assignment

        professional = ProfessionalProfile.builder()
                .id(10L).fullName("Dr. Test").userAccount(userAccount)
                .defaultSlotMinutes(45).build();

        lenient().when(securityUtils.getCurrentUserId()).thenReturn(1L);
        lenient().when(professionalProfileRepository.findByUserAccountId(1L))
                .thenReturn(Optional.of(professional));
    }

    @Nested
    @DisplayName("Profile")
    class Profile {

        @Test
        @DisplayName("GET /api/professional/me → retorna perfil")
        void getMyProfile_returnsOk() throws Exception {
            ProfessionalResponseDTO dto = new ProfessionalResponseDTO();
            dto.setId(10L);
            dto.setFullName("Dr. Test");
            when(professionalProfileService.getProfile(10L)).thenReturn(dto);

            mockMvc.perform(get("/api/professional/me"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullName").value("Dr. Test"));
        }

        @Test
        @DisplayName("PUT /api/professional/me → actualiza perfil")
        void updateMyProfile_returnsOk() throws Exception {
            ProfessionalResponseDTO dto = new ProfessionalResponseDTO();
            dto.setId(10L);
            dto.setFullName("Dr. Updated");
            when(professionalProfileService.updateProfile(eq(10L), any())).thenReturn(dto);

            String body = """
                    {"fullName":"Dr. Updated","bio":"Especialista"}
                    """;

            mockMvc.perform(put("/api/professional/me")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.fullName").value("Dr. Updated"));
        }
    }

    @Nested
    @DisplayName("Appointments")
    class Appointments {

        @Test
        @DisplayName("GET /appointments/{id} — turno propio → 200")
        void getAppointment_own_returnsOk() throws Exception {
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);
            dto.setProfessionalId(10L);

            when(appointmentService.getAppointmentById(100L, professional, null)).thenReturn(dto);

            mockMvc.perform(get("/api/professional/appointments/100"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.id").value(100));
        }

        @Test
        @DisplayName("GET /appointments/{id} — turno ajeno → 401")
        void getAppointment_notOwner_returns401() throws Exception {
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);
            dto.setProfessionalId(99L);

            when(appointmentService.getAppointmentById(100L, professional, null)).thenReturn(dto);

            // UnauthorizedException maps to 401 UNAUTHORIZED in GlobalExceptionHandler.
            mockMvc.perform(get("/api/professional/appointments/100"))
                    .andExpect(status().isUnauthorized());
        }

        @Test
        @DisplayName("PATCH /appointments/{id}/confirm — turno propio → 200")
        void confirmAppointment_own_returnsOk() throws Exception {
            Appointment appointment = Appointment.builder()
                    .id(100L).professional(professional).build();
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(appointment);
            when(appointmentService.confirmAppointment(100L)).thenReturn(dto);

            mockMvc.perform(patch("/api/professional/appointments/100/confirm"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("PATCH /appointments/{id}/cancel — turno propio → 200")
        void cancelAppointment_own_returnsOk() throws Exception {
            Appointment appointment = Appointment.builder()
                    .id(100L).professional(professional).build();
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(appointment);
            when(appointmentService.cancelAppointment(eq(100L), any(), eq(com.vinda.vinda.model.enums.AppointmentActor.PROFESSIONAL)))
                    .thenReturn(dto);

            mockMvc.perform(patch("/api/professional/appointments/100/cancel")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{}"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("PATCH /appointments/{id}/no-show — turno CONFIRMED → 200")
        void markNoShow_confirmed_returnsOk() throws Exception {
            Appointment appointment = Appointment.builder()
                    .id(100L).professional(professional)
                    .status(AppointmentStatus.CONFIRMED).build();
            AppointmentResponseDTO dto = new AppointmentResponseDTO();
            dto.setId(100L);

            when(appointmentService.findById(100L)).thenReturn(appointment);
            when(appointmentService.saveAndMap(any())).thenReturn(dto);

            mockMvc.perform(patch("/api/professional/appointments/100/no-show"))
                    .andExpect(status().isOk());
        }

        @Test
        @DisplayName("PATCH /appointments/{id}/no-show — turno AVAILABLE → 422")
        void markNoShow_notConfirmed_throwsError() throws Exception {
            Appointment appointment = Appointment.builder()
                    .id(100L).professional(professional)
                    .status(AppointmentStatus.AVAILABLE).build();

            when(appointmentService.findById(100L)).thenReturn(appointment);

            mockMvc.perform(patch("/api/professional/appointments/100/no-show"))
                    .andExpect(status().isUnprocessableEntity());
        }
    }

    @Nested
    @DisplayName("Clients")
    class Clients {

        @Test
        @DisplayName("POST /clients/link → vincula cliente → 201")
        void linkClient_returnsCreated() throws Exception {
            var client = com.vinda.vinda.model.entity.ClientProfile.builder().id(5L).build();
            when(clientFinderService.findClientByEmail("test@email.com")).thenReturn(client);
            when(clientLinkService.createOrReactivate(any(), any(), any())).thenReturn(null);

            String body = """
                    {"clientEmail":"test@email.com","internalNotes":"Paciente derivado"}
                    """;

            mockMvc.perform(post("/api/professional/clients/link")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isCreated());
        }
    }

    @Nested
    @DisplayName("No ProfessionalProfile")
    class NoProfessionalProfile {

        @Test
        @DisplayName("GET /me — sin perfil profesional → 404")
        void getProfile_noProfessionalProfile_returns404() throws Exception {
            when(professionalProfileRepository.findByUserAccountId(1L))
                    .thenReturn(Optional.empty());

            mockMvc.perform(get("/api/professional/me"))
                    .andExpect(status().isNotFound());
        }
    }
}

package com.vinda.vinda.controller;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.UnauthorizedException;
import com.vinda.vinda.model.dto.appointment.AppointmentResponseDTO;
import com.vinda.vinda.model.entity.Appointment;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.ProfessionalProfile;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.AppointmentService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.mapper.AppointmentMapper;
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

import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("AppointmentController")
class AppointmentControllerTest {

    private MockMvc mockMvc;

    @Mock private AppointmentService appointmentService;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private ClientProfileService clientProfileService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;
    @Mock private AppointmentMapper appointmentMapper;

    @InjectMocks private AppointmentController controller;

    private UserAccount ownerAccount;
    private Company company;
    private Appointment appointment;
    private AppointmentResponseDTO responseDTO;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(Collections.emptyList(), org.mockito.Mockito.mock(Environment.class)))
                .build();

        ownerAccount = new UserAccount();
        ownerAccount.setId(1L);
        ownerAccount.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

        company = Company.builder().id(10L).owner(ownerAccount).build();

        ProfessionalProfile professional = ProfessionalProfile.builder()
                .id(20L).userAccount(ownerAccount).build();

        appointment = Appointment.builder()
                .id(100L).company(company).professional(professional).build();

        responseDTO = new AppointmentResponseDTO();
        responseDTO.setId(100L);
    }

    @Test
    @DisplayName("GET /{id} — owner de la empresa → 200")
    void getAppointment_ownerAccess_returnsOk() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerAccount);
        when(appointmentService.findById(100L)).thenReturn(appointment);
        doNothing().when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        when(appointmentMapper.toDTO(appointment)).thenReturn(responseDTO);

        mockMvc.perform(get("/api/appointments/100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100));
    }

    @Test
    @DisplayName("GET /{id} — usuario no autenticado (userId null) → 401")
    void getAppointment_noUserId_returns401() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(null);

        mockMvc.perform(get("/api/appointments/100"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @DisplayName("GET /{id} — appointment no existe → 404")
    void getAppointment_notFound_returns404() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(1L);
        when(userAccountService.findById(1L)).thenReturn(ownerAccount);
        when(appointmentService.findById(100L))
                .thenThrow(new EntityNotFoundException("Appointment", 100L));

        mockMvc.perform(get("/api/appointments/100"))
                .andExpect(status().isNotFound());
    }

    @Test
    @DisplayName("GET /{id} — sin acceso company ni directo → 403")
    void getAppointment_noAccess_returns403() throws Exception {
        UserAccount stranger = new UserAccount();
        stranger.setId(99L);
        stranger.setRole(com.vinda.vinda.model.enums.AccountRole.USER);

        when(securityUtils.getCurrentUserId()).thenReturn(99L);
        when(userAccountService.findById(99L)).thenReturn(stranger);
        when(appointmentService.findById(100L)).thenReturn(appointment);
        doThrow(new UnauthorizedException("No access"))
                .when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        when(clientProfileService.findByUserAccount(stranger))
                .thenThrow(new EntityNotFoundException("ClientProfile not found"));
        when(professionalProfileService.findByUserAccount(stranger))
                .thenThrow(new EntityNotFoundException("ProfessionalProfile not found"));

        mockMvc.perform(get("/api/appointments/100"))
                .andExpect(status().isForbidden());
    }

    @Test
    @DisplayName("GET /{id} — acceso directo como cliente del turno → 200")
    void getAppointment_directClientAccess_returnsOk() throws Exception {
        UserAccount clientAccount = new UserAccount();
        clientAccount.setId(5L);
        clientAccount.setRole(com.vinda.vinda.model.enums.AccountRole.USER);

        ClientProfile clientProfile = ClientProfile.builder()
                .id(50L).userAccount(clientAccount).build();

        appointment.setClient(clientProfile);

        when(securityUtils.getCurrentUserId()).thenReturn(5L);
        when(userAccountService.findById(5L)).thenReturn(clientAccount);
        when(appointmentService.findById(100L)).thenReturn(appointment);
        doThrow(new UnauthorizedException("No company access"))
                .when(securityUtils).validateCompanyAccess(any(UserAccount.class), any(Company.class));
        when(clientProfileService.findByUserAccount(clientAccount)).thenReturn(clientProfile);
        when(appointmentService.getAppointmentById(eq(100L), isNull(), eq(clientProfile)))
                .thenReturn(responseDTO);

        mockMvc.perform(get("/api/appointments/100"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(100));
    }
}

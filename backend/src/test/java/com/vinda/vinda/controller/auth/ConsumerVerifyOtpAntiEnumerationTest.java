package com.vinda.vinda.controller.auth;

import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.exception.InvalidEntityException;
import com.vinda.vinda.monitoring.BusinessMetricsService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.CompanyConfigurationService;
import com.vinda.vinda.service.CompanyService;
import com.vinda.vinda.service.ConsumerAuthService;
import com.vinda.vinda.service.EmailNotificationService;
import com.vinda.vinda.service.EmployeeScheduleService;
import com.vinda.vinda.service.FamilyMemberService;
import com.vinda.vinda.service.JwtService;
import com.vinda.vinda.service.LoginAttemptService;
import com.vinda.vinda.service.PasswordResetService;
import com.vinda.vinda.service.ProfessionalCompanyAssignmentService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.RefreshTokenService;
import com.vinda.vinda.service.TokenBlacklistService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.service.facade.AuthenticationFacade;
import com.vinda.vinda.service.facade.GoogleAuthFacade;
import com.vinda.vinda.service.EmailVerificationService;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.RoomService;
import com.vinda.vinda.service.ServiceService;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.ProfessionalRoomAssignmentRepository;
import com.vinda.vinda.repository.UserAccountRepository;
import com.vinda.vinda.service.registration.impl.UserRegistrationStrategy;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * PENTEST-OFF-01 — Anti-enumeración de usuarios en /consumer-verify-otp.
 *
 * Antes del fix: EntityNotFoundException (teléfono inexistente) → 404, e
 * InvalidEntityException (OTP malo) → 400. Un atacante podía iterar teléfonos
 * y distinguir "cuenta existe" de "cuenta no existe" por el HTTP status.
 *
 * Después del fix: AMBAS excepciones retornan 400 con el mismo mensaje genérico
 * "Código inválido o expirado". El atacante no puede enumerar cuentas por status code.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PENTEST-OFF-01 — /consumer-verify-otp anti-enumeración de usuarios")
class ConsumerVerifyOtpAntiEnumerationTest {

    private MockMvc mockMvc;

    // Dependencias reales del AuthController (muchas — no se puede evitar)
    @Mock private UserAccountService userAccountService;
    @Mock private UserAccountRepository userAccountRepository;
    @Mock private ProfessionalProfileService professionalProfileService;
    @Mock private ClientProfileService clientProfileService;
    @Mock private JwtService jwtService;
    @Mock private RefreshTokenService refreshTokenService;
    @Mock private TokenBlacklistService tokenBlacklistService;
    @Mock private AuthenticationFacade authenticationFacade;
    @Mock private GoogleAuthFacade googleAuthFacade;
    @Mock private UserRegistrationStrategy userRegistrationStrategy;
    @Mock private CompanyConfigurationService companyConfigurationService;
    @Mock private CompanyService companyService;
    @Mock private UserRoleAssignmentService userRoleAssignmentService;
    @Mock private ProfessionalCompanyAssignmentService professionalCompanyAssignmentService;
    @Mock private EmployeeScheduleService employeeScheduleService;
    @Mock private ServiceService serviceService;
    @Mock private SecurityUtils securityUtils;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private BusinessMetricsService businessMetricsService;
    @Mock private FamilyMemberService familyMemberService;
    @Mock private PasswordResetService passwordResetService;
    @Mock private EmailVerificationService emailVerificationService;
    @Mock private BranchService branchService;
    @Mock private RoomService roomService;
    @Mock private ProfessionalRoomAssignmentRepository professionalRoomAssignmentRepository;
    @Mock private LoginAttemptService loginAttemptService;
    @Mock private ConsumerAuthService consumerAuthService;
    @Mock private EmailNotificationService emailNotificationService;

    @InjectMocks private AuthController controller;

    // R-46: phone en E.164, otpCode exactamente 6 dígitos — requeridos por @Valid en el DTO
    private static final String VALID_OTP_REQUEST =
            "{\"phone\":\"+5491112345678\",\"otpCode\":\"123456\"}";

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    @Test
    @DisplayName("EntityNotFoundException (teléfono inexistente) → 400 con mensaje genérico (no 404)")
    void verifyOtp_phoneNotFound_returns400NotFound() throws Exception {
        // PENTEST-OFF-01 core: antes retornaba 404 → atacante sabía que el teléfono no existe.
        // Después del fix: mismo 400 que si el OTP fuese incorrecto.
        when(consumerAuthService.verifyOtp(any())).thenThrow(
                new EntityNotFoundException("UserAccount", 0L));

        mockMvc.perform(post("/api/auth/consumer-verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_OTP_REQUEST))
                .andExpect(status().isBadRequest())                        // ← 400, no 404
                .andExpect(jsonPath("$.error").value("Código inválido o expirado"));
    }

    @Test
    @DisplayName("InvalidEntityException (OTP incorrecto) → 400 con el mismo mensaje genérico")
    void verifyOtp_invalidOtp_returns400() throws Exception {
        // Ruta original: InvalidEntityException → 400. Después del fix también → 400 mismo msg.
        when(consumerAuthService.verifyOtp(any())).thenThrow(
                new InvalidEntityException("OTP incorrecto o expirado"));

        mockMvc.perform(post("/api/auth/consumer-verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_OTP_REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Código inválido o expirado"));
    }

    @Test
    @DisplayName("EntityNotFoundException → 400 con 'Código inválido o expirado' (igual que OTP malo)")
    void verifyOtp_entityNotFound_sameBodyAsInvalidOtp() throws Exception {
        // Regresión anti-enumeración: EntityNotFoundException debe producir exactamente
        // el mismo mensaje que InvalidEntityException. Si algún refactor rompe la
        // uniformidad, este test falla — un atacante podría volver a enumerar.
        when(consumerAuthService.verifyOtp(any())).thenThrow(
                new EntityNotFoundException("UserAccount", 99L));

        mockMvc.perform(post("/api/auth/consumer-verify-otp")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(VALID_OTP_REQUEST))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.error").value("Código inválido o expirado"));
    }
}

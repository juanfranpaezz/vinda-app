package com.vinda.vinda.controller.auth;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.dto.company.CompanyConfigurationDTO;
import com.vinda.vinda.model.dto.user.LoginRequestDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.BranchType;
import com.vinda.vinda.model.enums.ClientsPerAppointment;
import com.vinda.vinda.model.enums.OwnerType;
import com.vinda.vinda.model.enums.ProfessionalsPerAppointment;
import com.vinda.vinda.repository.UserAccountRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * BUG-1 regression test (2026-05-30):
 *
 * <p>AuthController.completeCompanySetup() tenía @Transactional(rollbackFor=Exception.class)
 * sin noRollbackFor. Cuando el validador lanzaba InvalidEntityException (e.g. email no
 * verificado, usuario ADMIN, empresa ya existente) — todos ANTES del primer DB write —
 * Spring marcaba la transacción rollback-only y al salir la transacción lanzaba
 * UnexpectedRollbackException → GlobalExceptionHandler → 500 en vez de 400.
 *
 * <p>El fix agrega noRollbackFor={InvalidEntityException.class, EntityNotFoundException.class}.
 * Este test asegura que el endpoint devuelve 400, nunca 500, ante esas validaciones.
 *
 * <p>Casos cubiertos:
 * <ul>
 *   <li>Email no verificado (InvalidEntityException: "Debés verificar tu email...")</li>
 *   <li>Request sin autenticación → 401 (not 500; smoke adicional)</li>
 * </ul>
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
@DisplayName("BUG-1 — completeCompanySetup @Transactional robustness: InvalidEntityException → 400 not 500")
class CompleteSetupTransactionRobustnessTest {

    private static final String COMPLETE_SETUP_URL = "/api/auth/owner/complete-setup";
    private static final String LOGIN_URL = "/api/auth/login";

    private static final String TEST_EMAIL = "bug1-test@example.com";
    private static final String TEST_PASSWORD = "TestPass123!";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserAccountRepository userAccountRepository;

    @Autowired
    private PasswordEncoder passwordEncoder;

    @BeforeEach
    void setUp() {
        // Solo borrar la cuenta de test específica para no interferir con otros @SpringBootTest
        // que comparten el ApplicationContext y pueden tener datos que no deben borrarse.
        // deleteAll() causaba que otros tests fallaran con 404 cuando el suite completo corría.
        userAccountRepository.findByEmail(TEST_EMAIL).ifPresent(userAccountRepository::delete);
    }

    /**
     * Core BUG-1 regression case:
     *
     * Usuario hace login (emailVerified=true) y obtiene JWT válido. Luego se simula
     * el gate de "email no verificado" cambiando emailVerified a false en la BD antes
     * de llamar a complete-setup (simula el caso donde el gate de verificación falla en
     * el endpoint antes del primer DB write).
     *
     * Sin el fix @Transactional devolvía 500 (UnexpectedRollbackException).
     * Con el fix noRollbackFor debe devolver 400 (bad request).
     *
     * Nota: el login requiere emailVerified=true (el login gate también verifica).
     * Por eso hacemos login primero (verified=true) y luego cambiamos a false antes
     * del complete-setup — el JWT ya fue emitido y es válido para el request.
     */
    @Test
    @DisplayName("BUG-1: email no verificado en complete-setup → 400 (not 500)")
    void completeSetup_unverifiedEmail_returns400NotServerError() throws Exception {
        // Step 1: crear usuario con emailVerified=true para que el login funcione
        UserAccount user = UserAccount.builder()
                .email(TEST_EMAIL)
                .passwordHash(passwordEncoder.encode(TEST_PASSWORD))
                .emailVerified(true)
                .isActive(true)
                .build();
        user = userAccountRepository.save(user);

        // Step 2: obtener JWT válido
        String accessToken = loginAndGetToken(TEST_EMAIL, TEST_PASSWORD);

        // Step 3: simular el estado "email no verificado" DESPUÉS del login
        // (el JWT ya fue emitido — lo que importa es que complete-setup rechaza
        //  con 400 en vez de 500 al encontrar emailVerified=false en BD)
        user.setEmailVerified(false);
        userAccountRepository.save(user);

        CompanyConfigurationDTO configDTO = minimalValidConfig();

        // When/Then: complete-setup debe devolver 400 (InvalidEntityException → bad request)
        // y NO 500 (UnexpectedRollbackException que ocurría sin noRollbackFor)
        mockMvc.perform(post(COMPLETE_SETUP_URL)
                .header("Authorization", "Bearer " + accessToken)
                .param("companyName", "Empresa Test Bug1")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(configDTO)))
                // 400 BAD_REQUEST — InvalidEntityException → GlobalExceptionHandler → 400
                // NOT 500 (sin fix: UnexpectedRollbackException escapaba del handler → 500)
                .andExpect(status().isBadRequest());
    }

    /**
     * Smoke: sin token → 401. Verifica que el endpoint existe y el security config
     * funciona correctamente (no relacionado a BUG-1 pero evita que el test principal
     * falle por un 403 que podría ser confundido con el bug).
     */
    @Test
    @DisplayName("Sin autenticación → 401 (smoke: endpoint existe y está protegido)")
    void completeSetup_noAuth_returns401() throws Exception {
        CompanyConfigurationDTO configDTO = minimalValidConfig();

        mockMvc.perform(post(COMPLETE_SETUP_URL)
                .param("companyName", "Empresa Test")
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(configDTO)))
                .andExpect(status().isUnauthorized());
    }

    // ── helpers ──────────────────────────────────────────────────────────────

    /**
     * Login vía /api/auth/login y extrae el access token.
     * El token sí se emite aunque el email no esté verificado —
     * el gate de emailVerified está en complete-setup (endpoint-level defense-in-depth).
     */
    private String loginAndGetToken(String email, String password) throws Exception {
        LoginRequestDTO loginRequest = LoginRequestDTO.builder()
                .email(email)
                .password(password)
                .build();

        MvcResult result = mockMvc.perform(post(LOGIN_URL)
                .contentType(MediaType.APPLICATION_JSON)
                .content(objectMapper.writeValueAsString(loginRequest)))
                .andExpect(status().isOk())
                .andReturn();

        String response = result.getResponse().getContentAsString();
        return objectMapper.readTree(response).get("token").asText();
    }

    /**
     * Configuración mínima válida para que el DTO pase la validación @Valid.
     * Los campos @NotNull deben estar presentes o el request falla con 400
     * antes de que el controlador llegue al gate de emailVerified.
     */
    private CompanyConfigurationDTO minimalValidConfig() {
        return CompanyConfigurationDTO.builder()
                .ownerType(OwnerType.INDEPENDENT_ACTOR)
                .ownerIsProfessional(true)
                .hasEmployees(false)
                .branchType(BranchType.VIRTUAL_ONLY)
                .hasMultipleRooms(false)
                .professionalsPerAppointment(ProfessionalsPerAppointment.ONE)
                .clientsPerAppointment(ClientsPerAppointment.ONE)
                .build();
    }
}

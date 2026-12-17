package com.vinda.vinda.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.repository.BranchRepository;
import com.vinda.vinda.repository.CompanyRepository;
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
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.math.BigDecimal;
import java.util.Collections;
import java.util.Optional;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@ExtendWith(MockitoExtension.class)
@DisplayName("CompanySettingsController")
class CompanySettingsControllerTest {

    private MockMvc mockMvc;

    @Mock private CompanyRepository companyRepository;
    @Mock private BranchRepository branchRepository;
    @Mock private UserCompanyContextService userCompanyContextService;
    @Mock private UserAccountService userAccountService;
    @Mock private SecurityUtils securityUtils;
    @Spy  private ObjectMapper objectMapper = new ObjectMapper();
    // Q-Coordinator-Verify 2026-05-29: nuevas dependencies del controller.
    @Mock private com.vinda.vinda.repository.UserRoleAssignmentRepository userRoleAssignmentRepository;
    @Mock private com.vinda.vinda.service.CoordinatorWhatsappVerifyService coordinatorWhatsappVerifyService;

    @InjectMocks private CompanySettingsController controller;

    private UserAccount owner;
    private Company company;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(Collections.emptyList(), org.mockito.Mockito.mock(Environment.class)))
                .build();

        owner = new UserAccount();
        owner.setId(1L);
        owner.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

        company = Company.builder()
                .id(10L)
                .owner(owner)
                .minHoursBeforeBooking(24)
                .maxDaysBeforeBooking(30)
                .allowEmergencyBooking(false)
                .emergencySurcharge(BigDecimal.ZERO)
                .emergencyAutoApprove(false)
                .isTemporarilyClosed(false)
                .build();

        lenient().when(securityUtils.getCurrentUserId()).thenReturn(1L);
        lenient().when(userAccountService.findById(1L)).thenReturn(owner);
        lenient().when(companyRepository.findById(10L)).thenReturn(Optional.of(company));
        when(companyRepository.findByIdWithOwnerAndDefaultBranch(10L)).thenReturn(Optional.of(company));
    }

    @Nested
    @DisplayName("Booking Config")
    class BookingConfig {

        @Test
        @DisplayName("GET /booking → 200 con config actual")
        void getBookingConfig_returnsOk() throws Exception {
            mockMvc.perform(get("/api/owner/companies/10/settings/booking"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.minHoursBeforeBooking").value(24))
                    .andExpect(jsonPath("$.maxDaysBeforeBooking").value(30))
                    .andExpect(jsonPath("$.allowEmergencyBooking").value(false));
        }

        @Test
        @DisplayName("PUT /booking → actualiza y retorna 200")
        void updateBookingConfig_returnsOk() throws Exception {
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {"minHoursBeforeBooking": 12, "maxDaysBeforeBooking": 60, "allowEmergencyBooking": true}
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/booking")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.minHoursBeforeBooking").value(12))
                    .andExpect(jsonPath("$.maxDaysBeforeBooking").value(60));

            verify(companyRepository).save(any(Company.class));
        }

        @Test
        @DisplayName("PUT /booking — minHours negativo → se clampea a 0")
        void updateBookingConfig_negativeMinHours_clampedToZero() throws Exception {
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {"minHoursBeforeBooking": -5}
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/booking")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.minHoursBeforeBooking").value(0));
        }
    }

    @Nested
    @DisplayName("Closure Status")
    class ClosureStatus {

        @Test
        @DisplayName("GET /closure → 200")
        void getClosureStatus_returnsOk() throws Exception {
            mockMvc.perform(get("/api/owner/companies/10/settings/closure"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.isTemporarilyClosed").value(false));
        }

        @Test
        @DisplayName("PUT /closure → cierra empresa temporalmente")
        void updateClosure_closesCompany() throws Exception {
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {"isTemporarilyClosed": true, "closureMessage": "Vacaciones"}
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/closure")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.isTemporarilyClosed").value(true))
                    .andExpect(jsonPath("$.closureMessage").value("Vacaciones"));
        }
    }

    @Nested
    @DisplayName("Default Branch")
    class DefaultBranch {

        @Test
        @DisplayName("GET /default-branch → 200 con null si no configurado")
        void getDefaultBranch_noneSet_returnsNull() throws Exception {
            mockMvc.perform(get("/api/owner/companies/10/settings/default-branch"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.branchId").isEmpty());
        }

        @Test
        @DisplayName("PUT /default-branch → asigna sucursal predeterminada")
        void updateDefaultBranch_setsDefault() throws Exception {
            Branch branch = Branch.builder().id(5L).name("Sede Centro").company(company).build();
            when(branchRepository.findById(5L)).thenReturn(Optional.of(branch));
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {"branchId": 5}
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/default-branch")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.branchId").value(5))
                    .andExpect(jsonPath("$.branchName").value("Sede Centro"));
        }

        @Test
        @DisplayName("PUT /default-branch — sucursal de otra empresa → 422")
        void updateDefaultBranch_wrongCompany_throwsError() throws Exception {
            Company otherCompany = Company.builder().id(99L).build();
            Branch foreignBranch = Branch.builder().id(5L).company(otherCompany).build();
            when(branchRepository.findById(5L)).thenReturn(Optional.of(foreignBranch));

            String body = """
                    {"branchId": 5}
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/default-branch")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnprocessableEntity());
        }
    }

    @Nested
    @DisplayName("Authorization")
    class Authorization {

        @Test
        @DisplayName("Owner de otra empresa → 403 (AccessDeniedException)")
        void wrongOwner_throwsError() throws Exception {
            UserAccount otherOwner = new UserAccount();
            otherOwner.setId(99L);
            otherOwner.setRole(com.vinda.vinda.model.enums.AccountRole.USER); // refactor 2026-04-27: USER global; OWNER intra-empresa via assignment

            when(securityUtils.getCurrentUserId()).thenReturn(99L);
            when(userAccountService.findById(99L)).thenReturn(otherOwner);

            mockMvc.perform(get("/api/owner/companies/10/settings/booking"))
                    .andExpect(status().isForbidden());
        }
    }

    @Nested
    @DisplayName("Payment Deadline Settings")
    class PaymentDeadlineSettings {

        @Test
        @DisplayName("PUT /payment-deadline — hours=47 → 400 (R-46: min 48hs)")
        // R-46 (CEO directive 2026-05-08): backend must reject any value below 48 hours.
        // Test exists to prevent regression to the old hours <= 0 check.
        void updatePaymentDeadline_47hours_returnsBadRequest() throws Exception {
            String body = """
                    {"preChargeHoursBeforeAppointment": 47}
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/payment-deadline")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.error").value(
                            "El cobro restante debe configurarse al menos 48 horas antes del turno"));
        }

        @Test
        @DisplayName("PUT /payment-deadline — hours=48 → 200 (límite mínimo válido)")
        void updatePaymentDeadline_48hours_returnsOk() throws Exception {
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {"preChargeHoursBeforeAppointment": 48}
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/payment-deadline")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.preChargeHoursBeforeAppointment").value(48));
        }

        @Test
        @DisplayName("PUT /payment-deadline — null → 200 (deshabilita la feature)")
        void updatePaymentDeadline_null_disablesFeature() throws Exception {
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {"preChargeHoursBeforeAppointment": null}
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/payment-deadline")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.preChargeHoursBeforeAppointment").isEmpty());
        }
    }

    // ═══════════════════════════════════════════════════════════════════════════
    //  Sub-G (2026-05-22): Manual confirm endpoints (V1.0 Flujo Laura)
    // ═══════════════════════════════════════════════════════════════════════════

    @Nested
    @DisplayName("Manual Confirm Config (V1.0 Laura)")
    class ManualConfirmConfig {

        @Test
        @DisplayName("MC1: GET /manual-confirm → 200 con defaults + coordinatorWhatsapp AUSENTE (SECURITY R1)")
        void getManualConfirm_returnsDefaultsWithoutWhatsapp() throws Exception {
            // company de setUp arranca con defaults: manualConfirmationRequired=false, pendingManualExpiryHours=0
            // (Builder.Default no se ejecuta cuando .builder() omite el campo). Aseguramos valores.
            company.setManualConfirmationRequired(false);
            company.setRequiresClientAccount(true);
            company.setPendingManualExpiryHours(48);
            company.setCoordinatorWhatsapp("+5491112345678"); // owner cargó número internamente

            mockMvc.perform(get("/api/owner/companies/10/settings/manual-confirm"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.manualConfirmationRequired").value(false))
                    // CEO 2026-05-29: requiresClientAccount eliminado del response. El campo
                    // Company.requiresClientAccount sigue existiendo defensive (Builder.Default true)
                    // pero ya no se serializa al frontend.
                    .andExpect(jsonPath("$.requiresClientAccount").doesNotExist())
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(48))
                    // SECURITY R1: coordinatorWhatsapp NUNCA en este endpoint para evitar
                    // scraping cross-tenant de números de coordinadores
                    .andExpect(jsonPath("$.coordinatorWhatsapp").doesNotExist());
        }

        @Test
        @DisplayName("MC2: PUT /manual-confirm activa flag + setea coordinator → persiste + responde 200")
        void putManualConfirm_activatesAndPersists() throws Exception {
            // Q-Coordinator-Verify 2026-05-29: el gate de activación ahora requiere que
            // coordinatorWhatsappVerified=true. Sin esto el PUT con manualConfirmationRequired=true
            // devuelve 400. Para que este test refleje el happy path de activación, precondición:
            // el WA del coordinador YA fue verificado previamente (otro flow, el endpoint dedicado
            // POST /coordinator-whatsapp/verify-code lo hizo).
            company.setCoordinatorWhatsappVerified(true);
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {
                      "manualConfirmationRequired": true,
                      "coordinatorName": "Andy",
                      "coordinatorWhatsapp": "+5491155555555",
                      "postBookingMessage": "Andy te confirma por WhatsApp en 24h",
                      "bookingWelcomeMessage": "Reservas sujetas a disponibilidad",
                      "pendingManualExpiryHours": 24
                    }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.manualConfirmationRequired").value(true))
                    .andExpect(jsonPath("$.coordinatorName").value("Andy"))
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(24))
                    // SECURITY R1: response NO incluye whatsapp aunque el body lo seteó
                    .andExpect(jsonPath("$.coordinatorWhatsapp").doesNotExist());

            verify(companyRepository).save(any(Company.class));
        }

        @Test
        @DisplayName("MC2b (Q-Coordinator-Verify): PUT activa con coordinatorWhatsappVerified=false → 400")
        void putManualConfirm_activate_withoutVerified_returns400() throws Exception {
            // Precondición: coordinator WA NO verificado (default false).
            company.setCoordinatorWhatsappVerified(false);
            company.setManualConfirmationRequired(false);

            String body = """
                    {
                      "manualConfirmationRequired": true
                    }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest());

            // Nunca persistió.
            verify(companyRepository, never()).save(any(Company.class));
        }

        @Test
        @DisplayName("MC2c (Q-Coordinator-Verify): PUT cambia coordinatorWhatsapp → invalida verified+userId")
        void putManualConfirm_changingWhatsapp_invalidatesVerified() throws Exception {
            company.setCoordinatorWhatsapp("+5491111111111");
            company.setCoordinatorWhatsappVerified(true);
            company.setCoordinatorUserId(42L);
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            // El owner cambia el número sin re-verificar (PATCH semántico — solo coordinatorWhatsapp).
            String body = """
                    {
                      "coordinatorWhatsapp": "+5491199999999"
                    }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    // Backend reseteó ambos campos a defaults inseguro.
                    .andExpect(jsonPath("$.coordinatorWhatsappVerified").value(false))
                    .andExpect(jsonPath("$.coordinatorUserId").doesNotExist());

            verify(companyRepository).save(any(Company.class));
        }

        @Test
        @DisplayName("MC3: PUT campos null → ignorados PATCH semantics (excepto pendingManualExpiryHours, ver MC7)")
        void putManualConfirm_nullFields_ignoredAsPatch() throws Exception {
            // Estado inicial: ya hay coordinator + flag activo
            company.setManualConfirmationRequired(true);
            company.setCoordinatorName("Andy");
            company.setPendingManualExpiryHours(48);
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            // PUT con TODOS los campos null → no debe cambiar nada (PATCH semantics intencional)
            // CM2 (2026-05-23): pendingManualExpiryHours NO se incluye acá — su semántica null ahora
            // es "explicit opt-out" (sin expiración). Para preservar PATCH semantics en ESE campo,
            // el frontend debe omitir la clave. Ver MC7 para el test del nuevo comportamiento.
            String body = """
                    {
                      "manualConfirmationRequired": null,
                      "coordinatorName": null,
                      "coordinatorWhatsapp": null,
                      "postBookingMessage": null
                    }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.manualConfirmationRequired").value(true))
                    .andExpect(jsonPath("$.coordinatorName").value("Andy"))
                    // pendingManualExpiryHours sigue siendo 48 (no se tocó porque la clave no estaba en body)
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(48));
        }

        @Test
        @DisplayName("MC4: PUT pendingManualExpiryHours fuera de rango → se clampea (defensive)")
        void putManualConfirm_clampsExpiryHoursOutOfRange() throws Exception {
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            // Owner manda 9999 horas (>720 = 30 días) → debe clampear a 720
            String bodyMax = """
                    { "pendingManualExpiryHours": 9999 }
                    """;
            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(bodyMax))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(720));

            // Owner manda 0 → debe clampear a 1 (mínimo 1h)
            String bodyMin = """
                    { "pendingManualExpiryHours": -5 }
                    """;
            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(bodyMin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(1));
        }

        @Test
        @DisplayName("MC5: PUT coordinatorWhatsapp blank → desetea (semantics 'limpiar')")
        void putManualConfirm_blankWhatsapp_clearsField() throws Exception {
            company.setCoordinatorWhatsapp("+5491111111111");
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> {
                Company arg = inv.getArgument(0);
                // Validar invariante: blank → null persistido
                org.assertj.core.api.Assertions.assertThat(arg.getCoordinatorWhatsapp()).isNull();
                return arg;
            });

            String body = """
                    { "coordinatorWhatsapp": "   " }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk());

            verify(companyRepository).save(any(Company.class));
        }

        // ─── FIX-UX3 (F3 LAURA-HIGH-01 2026-05-22): hasCoordinatorWhatsapp flag ──────

        @Test
        @DisplayName("FIX-UX3 MC6a: GET /manual-confirm con coordinatorWhatsapp configurado → hasCoordinatorWhatsapp=true (SIN exponer el número)")
        void getManualConfirm_withWhatsappConfigured_returnsHasFlagTrue() throws Exception {
            company.setCoordinatorWhatsapp("+5491112345678");
            company.setPendingManualExpiryHours(48);

            mockMvc.perform(get("/api/owner/companies/10/settings/manual-confirm"))
                    .andExpect(status().isOk())
                    // FIX-UX3: el flag es TRUE
                    .andExpect(jsonPath("$.hasCoordinatorWhatsapp").value(true))
                    // SECURITY R1 preservado: el VALOR del número NO se expone
                    .andExpect(jsonPath("$.coordinatorWhatsapp").doesNotExist());
        }

        @Test
        @DisplayName("FIX-UX3 MC6b: GET /manual-confirm sin coordinatorWhatsapp (null) → hasCoordinatorWhatsapp=false")
        void getManualConfirm_withoutWhatsapp_returnsHasFlagFalse() throws Exception {
            company.setCoordinatorWhatsapp(null);
            company.setPendingManualExpiryHours(48);

            mockMvc.perform(get("/api/owner/companies/10/settings/manual-confirm"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasCoordinatorWhatsapp").value(false))
                    .andExpect(jsonPath("$.coordinatorWhatsapp").doesNotExist());
        }

        @Test
        @DisplayName("FIX-UX3 MC6c: GET /manual-confirm con coordinatorWhatsapp blank (\"   \") → hasCoordinatorWhatsapp=false")
        void getManualConfirm_withBlankWhatsapp_returnsHasFlagFalse() throws Exception {
            // Edge case: si por algún motivo el campo persistido es blank (legacy data inconsistente),
            // tratarlo como "no configurado" — !blank check defensive.
            company.setCoordinatorWhatsapp("   ");
            company.setPendingManualExpiryHours(48);

            mockMvc.perform(get("/api/owner/companies/10/settings/manual-confirm"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.hasCoordinatorWhatsapp").value(false));
        }

        // ─── CM2 (CEO 2026-05-23 voto B): pendingManualExpiryHours opcional ──────

        @Test
        @DisplayName("CM2 MC7a: PUT con disablePendingManualExpiry=true → persiste null + GET muestra null")
        void putManualConfirm_disableExpiryTrue_persistsNull() throws Exception {
            company.setPendingManualExpiryHours(48); // estado inicial guardado
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {
                      "disablePendingManualExpiry": true
                    }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    // pendingManualExpiryHours en la response es null (Integer wrapper).
                    // jsonPath isEmpty matchea null/ausente; usamos doesNotExist sobre el valor.
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(org.hamcrest.Matchers.nullValue()));

            // Verificar que la entity quedó con null persistido (capturado por save)
            org.mockito.ArgumentCaptor<Company> captor = org.mockito.ArgumentCaptor.forClass(Company.class);
            verify(companyRepository).save(captor.capture());
            org.assertj.core.api.Assertions.assertThat(captor.getValue().getPendingManualExpiryHours()).isNull();
        }

        @Test
        @DisplayName("CM2 MC7b: PUT con disablePendingManualExpiry=true + valor numérico → gana el flag (null)")
        void putManualConfirm_disableExpiryTrueWithNumber_flagWins() throws Exception {
            // Edge case: si el frontend envía ambos campos por bug, el flag de disable gana.
            // Esto previene que un toggle ON + valor residual en el input persista el número.
            company.setPendingManualExpiryHours(48);
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {
                      "pendingManualExpiryHours": 100,
                      "disablePendingManualExpiry": true
                    }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(org.hamcrest.Matchers.nullValue()));
        }

        @Test
        @DisplayName("CM2 MC7c: PUT con disablePendingManualExpiry=false + valor 24 → persiste 24")
        void putManualConfirm_disableExpiryFalseWithNumber_persistsNumber() throws Exception {
            company.setPendingManualExpiryHours(48);
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {
                      "pendingManualExpiryHours": 24,
                      "disablePendingManualExpiry": false
                    }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(24));
        }

        @Test
        @DisplayName("CM2 MC7d: GET response soporta pendingManualExpiryHours=null sin error de mapping")
        void getManualConfirm_withNullExpiryHours_returnsNullInResponse() throws Exception {
            company.setPendingManualExpiryHours(null); // empresa con opt-out activado

            mockMvc.perform(get("/api/owner/companies/10/settings/manual-confirm"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(org.hamcrest.Matchers.nullValue()));
        }

        @Test
        @DisplayName("CM2 MC7e: PUT solo con disablePendingManualExpiry=false (sin valor) → NO toca pendingManualExpiryHours guardado")
        void putManualConfirm_disableFalseWithoutNumber_preservesExistingValue() throws Exception {
            // PATCH semantics preservado: si el owner desactiva el opt-out pero NO manda valor,
            // el campo guardado (48) sigue intacto.
            company.setPendingManualExpiryHours(48);
            when(companyRepository.save(any(Company.class))).thenAnswer(inv -> inv.getArgument(0));

            String body = """
                    {
                      "disablePendingManualExpiry": false
                    }
                    """;

            mockMvc.perform(put("/api/owner/companies/10/settings/manual-confirm")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.pendingManualExpiryHours").value(48));
        }
    }
}

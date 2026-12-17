package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.EntityNotFoundException;
import com.vinda.vinda.model.dto.form.BookingFormCreateDTO;
import com.vinda.vinda.model.dto.form.BookingFormResponseDTO;
import com.vinda.vinda.model.dto.form.FormSubmitDTO;
import com.vinda.vinda.model.dto.form.RoutingResultDTO;
import com.vinda.vinda.model.entity.BookingForm;
import com.vinda.vinda.model.entity.BookingFormSubmission;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.FormOption;
import com.vinda.vinda.model.entity.FormQuestion;
import com.vinda.vinda.model.entity.RoutingRule;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.FormQuestionType;
import com.vinda.vinda.repository.BookingFormRepository;
import com.vinda.vinda.repository.BookingFormSubmissionRepository;
import com.vinda.vinda.repository.ClientProfileRepository;
import com.vinda.vinda.repository.CompanyRepository;
import com.vinda.vinda.repository.FormOptionRepository;
import com.vinda.vinda.repository.FormQuestionRepository;
import com.vinda.vinda.repository.ProfessionalProfileRepository;
import com.vinda.vinda.repository.RoutingRuleRepository;
import com.vinda.vinda.repository.ServiceRepository;
import com.vinda.vinda.service.FormRoutingEngine;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Collections;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/**
 * Unit tests para BookingFormServiceImpl (LF-8 2026-04-28).
 *
 * Cubre:
 * S1: createForm — schema válido → guarda el form.
 * S2: createForm — schema inválido → lanza IllegalArgumentException.
 * S3: createForm — isEnabled=true sin schema → lanza IllegalArgumentException.
 * S4: activateForm — desactiva el form anterior.
 * S5: deleteForm — con submissions → lanza IllegalStateException.
 * S6: deleteForm — sin submissions → elimina.
 * S7: submitForm — empresa no encontrada → EntityNotFoundException.
 * S8: submitForm — form no pertenece a empresa → EntityNotFoundException (IDOR check).
 * S9: submitForm — form inactivo → IllegalStateException.
 * S10: getActiveFormForBooking — skipIfHasHistory + cliente con historial → null.
 * S11: getActiveFormForBooking — sin form activo → null.
 * S12: validateSchema — JSON roto → retorna error.
 * S13: validateSchema — JSON válido con properties → retorna vacío.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("BookingFormServiceImpl — owner CRUD + client submit")
class BookingFormServiceTest {

    @Mock private BookingFormRepository bookingFormRepository;
    @Mock private BookingFormSubmissionRepository submissionRepository;
    @Mock private CompanyRepository companyRepository;
    @Mock private ProfessionalProfileRepository professionalProfileRepository;
    @Mock private ServiceRepository serviceRepository;
    @Mock private ClientProfileRepository clientProfileRepository;
    @Mock private FormRoutingEngine formRoutingEngine;
    // EJE E10 (2026-05-22): 3 repos nuevos para wizard CRUD — necesarios en el constructor
    // @RequiredArgsConstructor del servicio después de agregar EJE E10.
    @Mock private FormQuestionRepository formQuestionRepository;
    @Mock private FormOptionRepository formOptionRepository;
    @Mock private RoutingRuleRepository routingRuleRepository;

    private BookingFormServiceImpl service;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        service = new BookingFormServiceImpl(
                bookingFormRepository,
                submissionRepository,
                companyRepository,
                professionalProfileRepository,
                serviceRepository,
                clientProfileRepository,
                objectMapper,
                formRoutingEngine,
                // EJE E10 (2026-05-22): nuevos repos requeridos por @RequiredArgsConstructor
                formQuestionRepository,
                formOptionRepository,
                routingRuleRepository
        );
    }

    private Company company(long id) {
        Company c = new Company();
        c.setId(id);
        c.setName("Test Company " + id);
        return c;
    }

    private BookingForm form(long id, Company c, boolean enabled, String schema) {
        return BookingForm.builder()
                .id(id)
                .company(c)
                .name("Test Form " + id)
                .isEnabled(enabled)
                .schemaJson(schema)
                .skipIfHasHistory(true)
                .routingRules(List.of())
                .build();
    }

    // ==================== Owner CRUD ====================

    @Nested
    @DisplayName("createForm")
    class CreateForm {

        private final String VALID_SCHEMA = """
            {
              "$schema": "http://json-schema.org/draft-07/schema#",
              "type": "object",
              "properties": {
                "question1": { "type": "string" }
              }
            }
            """;

        @Test
        @DisplayName("S1: schema válido → guarda el form")
        void validSchemaCreatesSaved() {
            Company c = company(1L);
            BookingFormCreateDTO dto = BookingFormCreateDTO.builder()
                    .name("Anamnesis")
                    .schemaJson(VALID_SCHEMA)
                    .isEnabled(false)
                    .build();

            BookingForm saved = form(1L, c, false, VALID_SCHEMA);
            // No stub for findByCompanyOrderByNameAsc — createForm only calls it when isEnabled=true
            // (to deactivate previous active forms). isEnabled=false here, so no call expected.
            when(bookingFormRepository.save(any())).thenReturn(saved);

            BookingFormResponseDTO result = service.createForm(dto, c);

            assertThat(result.getId()).isEqualTo(1L);
            verify(bookingFormRepository).save(any(BookingForm.class));
        }

        @Test
        @DisplayName("S2: schema inválido (JSON roto) → lanza IllegalArgumentException")
        void invalidSchemaThrows() {
            Company c = company(1L);
            BookingFormCreateDTO dto = BookingFormCreateDTO.builder()
                    .name("Form")
                    .schemaJson("{ not valid json !!!")
                    .isEnabled(false)
                    .build();

            assertThatThrownBy(() -> service.createForm(dto, c))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("inválido");
        }

        @Test
        @DisplayName("S3: isEnabled=true sin schema → lanza IllegalArgumentException")
        void enabledWithoutSchemaThrows() {
            Company c = company(1L);
            BookingFormCreateDTO dto = BookingFormCreateDTO.builder()
                    .name("Form")
                    .schemaJson(null)
                    .isEnabled(true)
                    .build();

            assertThatThrownBy(() -> service.createForm(dto, c))
                    .isInstanceOf(IllegalArgumentException.class)
                    .hasMessageContaining("schema");
        }
    }

    @Nested
    @DisplayName("activateForm")
    class ActivateForm {

        private final String VALID_SCHEMA = """
            { "type": "object", "properties": { "q": { "type": "string" } } }
            """;

        @Test
        @DisplayName("S4: activar form desactiva el form anterior")
        void activateDeactivatesPrevious() {
            Company c = company(1L);
            BookingForm oldActive = form(1L, c, true, VALID_SCHEMA);
            BookingForm newForm = form(2L, c, false, VALID_SCHEMA);

            when(bookingFormRepository.findByIdAndCompany(2L, c)).thenReturn(Optional.of(newForm));
            when(bookingFormRepository.findByCompanyOrderByNameAsc(c)).thenReturn(List.of(oldActive, newForm));
            when(bookingFormRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            service.activateForm(2L, c);

            // oldActive debe haber sido desactivado
            assertThat(oldActive.getIsEnabled()).isFalse();
            // newForm debe estar activo
            assertThat(newForm.getIsEnabled()).isTrue();
        }
    }

    @Nested
    @DisplayName("deleteForm")
    class DeleteForm {

        @Test
        @DisplayName("S5: form con submissions → lanza IllegalStateException")
        void deleteWithSubmissionsThrows() {
            Company c = company(1L);
            BookingForm f = form(1L, c, false, null);

            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(f));
            BookingFormSubmission dummySub = new BookingFormSubmission();
            dummySub.setId(1L);
            when(submissionRepository.findByFormIdAndCompanyId(1L, 1L))
                    .thenReturn(List.of(dummySub));

            assertThatThrownBy(() -> service.deleteForm(1L, c))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("respuesta");
        }

        @Test
        @DisplayName("S6: form sin submissions → elimina correctamente")
        void deleteWithoutSubmissionsOk() {
            Company c = company(1L);
            BookingForm f = form(1L, c, false, null);

            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(f));
            when(submissionRepository.findByFormIdAndCompanyId(1L, 1L)).thenReturn(List.of());

            service.deleteForm(1L, c);

            verify(bookingFormRepository).delete(f);
        }
    }

    // ==================== Client submit ====================

    @Nested
    @DisplayName("submitForm")
    class SubmitForm {

        @Test
        @DisplayName("S7: empresa no encontrada → EntityNotFoundException")
        void companyNotFoundThrows() {
            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("unknown"))
                    .thenReturn(Optional.empty());

            FormSubmitDTO dto = FormSubmitDTO.builder().formId(1L).answers(List.of()).build();

            assertThatThrownBy(() -> service.submitForm("unknown", dto, null))
                    .isInstanceOf(EntityNotFoundException.class);
        }

        @Test
        @DisplayName("S8: formId no pertenece a la empresa → EntityNotFoundException (IDOR check)")
        void formNotOwnedByCompanyThrows() {
            Company c = company(1L);
            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            // El form 999 NO pertenece a esta empresa
            when(bookingFormRepository.findByIdAndCompany(999L, c)).thenReturn(Optional.empty());

            FormSubmitDTO dto = FormSubmitDTO.builder().formId(999L).answers(List.of()).build();

            assertThatThrownBy(() -> service.submitForm("empresa1", dto, null))
                    .isInstanceOf(EntityNotFoundException.class);
        }

        @Test
        @DisplayName("S9: form inactivo → IllegalStateException")
        void inactiveFormThrows() {
            Company c = company(1L);
            BookingForm inactiveForm = form(1L, c, false, "{}");

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(inactiveForm));

            FormSubmitDTO dto = FormSubmitDTO.builder().formId(1L).answers(List.of()).build();

            assertThatThrownBy(() -> service.submitForm("empresa1", dto, null))
                    .isInstanceOf(IllegalStateException.class)
                    .hasMessageContaining("no está activo");
        }

        @Test
        @DisplayName("S10: submit con routing match → retorna matched=true con IDs")
        void submitWithRoutingMatch() {
            Company c = company(1L);
            BookingForm activeForm = form(1L, c, true, """
                { "type": "object", "properties": {} }
                """);

            com.vinda.vinda.model.entity.RoutingRule rule = com.vinda.vinda.model.entity.RoutingRule.builder()
                    .id(1L).priority(100).resolvedProfessionalId(10L).resolvedServiceId(5L)
                    .build();

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(activeForm));
            // EJE E9 (2026-05-22): servicio ahora llama resolveAll() para union de todas las reglas
            when(formRoutingEngine.resolveAll(anyList(), anyList())).thenReturn(List.of(rule));
            when(submissionRepository.save(any())).thenAnswer(inv -> {
                BookingFormSubmission s = inv.getArgument(0);
                s.setId(99L); // simular ID generado
                // setId no existe en la entidad directamente, usamos reflection-free approach
                return s;
            });
            when(professionalProfileRepository.findById(10L)).thenReturn(Optional.empty());
            when(serviceRepository.findById(5L)).thenReturn(Optional.empty());

            FormSubmitDTO dto = FormSubmitDTO.builder()
                    .formId(1L)
                    .answers(List.of(FormSubmitDTO.AnswerDTO.builder().questionId(1L).answer("si").build()))
                    .build();

            // No throw = OK; si hay error en serialización sería un bug
            // El resultado puede tener matched=true sin nombres (los repos retornan empty)
            RoutingResultDTO result = service.submitForm("empresa1", dto, null);

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getResolvedProfessionalId()).isEqualTo(10L);
            assertThat(result.getResolvedServiceId()).isEqualTo(5L);
        }

        // ========================== FIX F-01 (Agent C2 2026-05-22) ==========================
        // Tests para validación server-side de resolvedProfessionalId activo.
        // Bug: RoutingRule.resolvedProfessionalId sin FK constraint. Si el owner desactiva
        // al profesional, las rules siguen matcheando pero el cliente recibe dropdown vacío.

        @Test
        @DisplayName("S10-FIX-F-01a: rule apunta a profesional ACTIVO → filteredProfessionalIds incluye el ID")
        void submitForm_activeProfessionalIncluded() {
            Company c = company(1L);
            BookingForm activeForm = form(1L, c, true, """
                { "type": "object", "properties": {} }
                """);

            com.vinda.vinda.model.entity.RoutingRule rule = com.vinda.vinda.model.entity.RoutingRule.builder()
                    .id(1L).priority(100).resolvedProfessionalId(10L).build();

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(activeForm));
            when(formRoutingEngine.resolveAll(anyList(), anyList())).thenReturn(List.of(rule));
            when(submissionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            // FIX F-01: el filtro de profesionales activos devuelve el ID — está activo
            when(professionalProfileRepository.findActiveIdsByIdInAndCompany(
                    org.mockito.ArgumentMatchers.<java.util.Collection<Long>>any(), eq(c)))
                    .thenReturn(List.of(10L));

            FormSubmitDTO dto = FormSubmitDTO.builder()
                    .formId(1L)
                    .answers(List.of(FormSubmitDTO.AnswerDTO.builder().questionId(1L).answer("si").build()))
                    .build();

            RoutingResultDTO result = service.submitForm("empresa1", dto, null);

            assertThat(result.isMatched()).isTrue();
            assertThat(result.getFilteredProfessionalIds()).containsExactly(10L);
        }

        @Test
        @DisplayName("S10-FIX-F-01b: rule apunta a profesional DESACTIVADO → filteredProfessionalIds=null (no restrict)")
        void submitForm_inactiveProfessionalFiltered() {
            Company c = company(1L);
            BookingForm activeForm = form(1L, c, true, """
                { "type": "object", "properties": {} }
                """);

            com.vinda.vinda.model.entity.RoutingRule rule = com.vinda.vinda.model.entity.RoutingRule.builder()
                    .id(1L).priority(100).resolvedProfessionalId(10L).build();

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(activeForm));
            when(formRoutingEngine.resolveAll(anyList(), anyList())).thenReturn(List.of(rule));
            when(submissionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            // FIX F-01: el profesional está desactivado — el query no devuelve ningún ID activo
            when(professionalProfileRepository.findActiveIdsByIdInAndCompany(
                    org.mockito.ArgumentMatchers.<java.util.Collection<Long>>any(), eq(c)))
                    .thenReturn(List.of());

            FormSubmitDTO dto = FormSubmitDTO.builder()
                    .formId(1L)
                    .answers(List.of(FormSubmitDTO.AnswerDTO.builder().questionId(1L).answer("si").build()))
                    .build();

            RoutingResultDTO result = service.submitForm("empresa1", dto, null);

            // matched=true (la rule sigue siendo válida lógicamente — solo el target está OFF)
            assertThat(result.isMatched()).isTrue();
            // filteredProfessionalIds=null → frontend muestra TODOS los disponibles, NO dropdown vacío
            assertThat(result.getFilteredProfessionalIds()).isNull();
        }

        @Test
        @DisplayName("S10-FIX-F-01c: 2 rules, una activa una desactivada → solo la activa queda en lista filtrada")
        void submitForm_partialActive_filtersToActiveOnly() {
            Company c = company(1L);
            BookingForm activeForm = form(1L, c, true, """
                { "type": "object", "properties": {} }
                """);

            com.vinda.vinda.model.entity.RoutingRule rule1 = com.vinda.vinda.model.entity.RoutingRule.builder()
                    .id(1L).priority(100).resolvedProfessionalId(10L).build();
            com.vinda.vinda.model.entity.RoutingRule rule2 = com.vinda.vinda.model.entity.RoutingRule.builder()
                    .id(2L).priority(200).resolvedProfessionalId(20L).build();

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(activeForm));
            when(formRoutingEngine.resolveAll(anyList(), anyList())).thenReturn(List.of(rule1, rule2));
            when(submissionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));
            // FIX F-01: 10 está activo, 20 está desactivado — query devuelve solo 10
            when(professionalProfileRepository.findActiveIdsByIdInAndCompany(
                    org.mockito.ArgumentMatchers.<java.util.Collection<Long>>any(), eq(c)))
                    .thenReturn(List.of(10L));

            FormSubmitDTO dto = FormSubmitDTO.builder()
                    .formId(1L)
                    .answers(List.of(FormSubmitDTO.AnswerDTO.builder().questionId(1L).answer("si").build()))
                    .build();

            RoutingResultDTO result = service.submitForm("empresa1", dto, null);

            assertThat(result.isMatched()).isTrue();
            // Solo el ACTIVO queda; el inactivo (20) fue filtrado
            assertThat(result.getFilteredProfessionalIds()).containsExactly(10L);
        }
    }

    // ==================== getActiveFormForBooking ====================

    @Nested
    @DisplayName("getActiveFormForBooking")
    class GetActiveFormForBooking {

        @Test
        @DisplayName("S11: sin form activo → retorna null")
        void noActiveFormReturnsNull() {
            Company c = company(1L);
            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByCompanyAndIsEnabledTrue(c))
                    .thenReturn(Optional.empty());

            BookingFormResponseDTO result = service.getActiveFormForBooking("empresa1", null);

            assertThat(result).isNull();
        }

        @Test
        @DisplayName("S10: skipIfHasHistory=true + cliente con historial → retorna null (omite form)")
        void skipIfHasHistoryApplied() {
            Company c = company(1L);
            BookingForm activeForm = form(1L, c, true, "{}");
            UserAccount user = new UserAccount();
            user.setId(100L);

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByCompanyAndIsEnabledTrue(c))
                    .thenReturn(Optional.of(activeForm));

            // Cliente tiene ClientProfile
            com.vinda.vinda.model.entity.ClientProfile cp = new com.vinda.vinda.model.entity.ClientProfile();
            cp.setId(200L);
            when(clientProfileRepository.findByUserAccount(user)).thenReturn(Optional.of(cp));

            // Cliente tiene historial con la empresa
            when(submissionRepository.existsByCompanyAndClientWithConfirmedAppointment(eq(1L), eq(200L), any()))
                    .thenReturn(true);

            BookingFormResponseDTO result = service.getActiveFormForBooking("empresa1", user);

            assertThat(result).isNull();
        }
    }

    // ==================== validateSchema ====================

    @Nested
    @DisplayName("validateSchema")
    class ValidateSchema {

        @Test
        @DisplayName("S12: JSON roto → retorna error")
        void brokenJsonReturnsError() {
            List<String> errors = service.validateSchema("{ not valid !!!");

            assertThat(errors).isNotEmpty();
        }

        @Test
        @DisplayName("S13: JSON Schema draft-07 válido con properties → retorna vacío")
        void validSchemaReturnsEmpty() {
            String valid = """
                {
                  "$schema": "http://json-schema.org/draft-07/schema#",
                  "type": "object",
                  "properties": {
                    "nombre": { "type": "string" }
                  }
                }
                """;

            List<String> errors = service.validateSchema(valid);

            assertThat(errors).isEmpty();
        }

        @Test
        @DisplayName("S14: JSON vacío → retorna advertencia de utilidad")
        void emptyJsonReturnsWarning() {
            List<String> errors = service.validateSchema("{}");

            // {} es JSON válido pero sin properties/type → el service advierte
            assertThat(errors).isNotEmpty();
            assertThat(errors.get(0)).contains("properties");
        }

        // ── SEC-SSRF: bloquear $ref externos ─────────────────────────────────

        @Test
        @DisplayName("SEC-SSRF: schema con $ref remoto HTTP → rechazado con error (no SSRF outbound)")
        void externalRefHttpRejected() {
            // Vector de ataque: owner envía $ref a metadata de instancia cloud
            String ssrfPayload = "{\"$ref\": \"http://169.254.169.254/latest/meta-data/\"}";

            List<String> errors = service.validateSchema(ssrfPayload);

            assertThat(errors).isNotEmpty();
            // El mensaje debe indicar que las referencias externas no son permitidas
            assertThat(errors.get(0)).containsIgnoringCase("ref");
        }

        @Test
        @DisplayName("SEC-SSRF: schema con $ref interno (#/definitions/...) → permitido")
        void internalRefAllowed() {
            // $ref interno es válido y no causa SSRF
            String schemaWithInternalRef = """
                {
                  "type": "object",
                  "properties": {
                    "address": { "$ref": "#/definitions/Address" }
                  },
                  "definitions": {
                    "Address": { "type": "string" }
                  }
                }
                """;

            // No debe lanzar ni retornar error de $ref
            List<String> errors = service.validateSchema(schemaWithInternalRef);

            // El schema tiene "properties" así que no debe dar error de utilidad
            assertThat(errors).isEmpty();
        }
    }

    // ==================== SEC-FORM-XSS: sanitización de answers ==================

    @Nested
    @DisplayName("SEC-FORM-XSS: submitForm sanitiza answers")
    class SubmitFormXssSanitization {

        @Test
        @DisplayName("SEC-FORM-XSS: answer con HTML tags → guardado sin tags (Jsoup.clean Safelist.none)")
        void xssPayloadSanitizedBeforeSave() {
            Company c = company(1L);
            BookingForm activeForm = form(1L, c, true, """
                { "type": "object", "properties": {} }
                """);

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(activeForm));
            // EJE E9 (2026-05-22): resolveAll() sin match retorna lista vacía
            when(formRoutingEngine.resolveAll(anyList(), anyList())).thenReturn(List.of());

            // Capturar el argumento pasado a submissionRepository.save
            org.mockito.ArgumentCaptor<BookingFormSubmission> captor =
                    org.mockito.ArgumentCaptor.forClass(BookingFormSubmission.class);
            when(submissionRepository.save(captor.capture())).thenAnswer(inv -> inv.getArgument(0));

            // XSS payload en answer — ataque stored XSS
            FormSubmitDTO dto = FormSubmitDTO.builder()
                    .formId(1L)
                    .answers(List.of(
                            FormSubmitDTO.AnswerDTO.builder()
                                    .questionId(1L)
                                    .answer("<img src=x onerror=alert('xss')>texto")
                                    .build()
                    ))
                    .build();

            service.submitForm("empresa1", dto, null);

            // El answersJson persistido NO debe contener tags HTML
            String savedAnswersJson = captor.getValue().getAnswersJson();
            assertThat(savedAnswersJson).doesNotContain("<img");
            assertThat(savedAnswersJson).doesNotContain("onerror");
            // El texto plano sí debe quedar
            assertThat(savedAnswersJson).contains("texto");
        }

        @Test
        @DisplayName("SEC-FORM-XSS: answer null → no NullPointerException (defensivo)")
        void nullAnswerNotThrows() {
            Company c = company(1L);
            BookingForm activeForm = form(1L, c, true, """
                { "type": "object", "properties": {} }
                """);

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByIdAndCompany(1L, c)).thenReturn(Optional.of(activeForm));
            // EJE E9 (2026-05-22): resolveAll() sin match retorna lista vacía
            when(formRoutingEngine.resolveAll(anyList(), anyList())).thenReturn(List.of());
            when(submissionRepository.save(any())).thenAnswer(inv -> inv.getArgument(0));

            FormSubmitDTO dto = FormSubmitDTO.builder()
                    .formId(1L)
                    .answers(List.of(
                            FormSubmitDTO.AnswerDTO.builder()
                                    .questionId(1L)
                                    .answer(null) // null answer — cliente no contestó
                                    .build()
                    ))
                    .build();

            // Debe procesar sin NPE
            assertThatCode(() -> service.submitForm("empresa1", dto, null))
                    .doesNotThrowAnyException();
        }
    }

    // ==================== Sub-G EJE E14-FIX (2026-05-22) ==================
    // Gap crítico cerrado por Sub-G: cliente que recibe el form generado vía wizard.
    // Sin auto-gen, schemaJson queda vacío/legacy y BookingFormStep.jsx hace onSkip()
    // → form invisible al cliente → routing nunca matchea → flujo Laura roto silencioso.

    @Nested
    @DisplayName("Sub-G — Auto-gen schemaJson desde wizard entities (EJE E14-FIX)")
    class AutoGenSchemaJsonFromWizard {

        /** Helper para crear FormQuestion mínima vinculada al form. */
        private FormQuestion question(long id, String text, FormQuestionType type, int order, boolean required, BookingForm form) {
            FormQuestion q = FormQuestion.builder()
                    .id(id)
                    .questionText(text)
                    .questionType(type)
                    .displayOrder(order)
                    .isRequired(required)
                    .bookingForm(form)
                    .build();
            return q;
        }

        private FormOption option(long id, String text, String value, int order) {
            return FormOption.builder()
                    .id(id)
                    .optionText(text)
                    .optionValue(value)
                    .displayOrder(order)
                    .build();
        }

        @Test
        @DisplayName("G1: form con wizard SINGLE_CHOICE → schemaJson auto-generado con enum + enumLabels")
        void wizardSingleChoiceGeneratesSchemaWithEnum() throws Exception {
            Company c = company(1L);
            // Schema storage VACÍO — owner armó el form vía wizard.
            BookingForm activeForm = form(10L, c, true, null);

            FormQuestion q = question(100L, "¿Es tu primera consulta?", FormQuestionType.SINGLE_CHOICE, 1, true, activeForm);
            FormOption opt1 = option(1000L, "Sí, primera vez", "primera_vez", 1);
            FormOption opt2 = option(1001L, "No, ya estuve antes", "seguimiento", 2);

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByCompanyAndIsEnabledTrue(c))
                    .thenReturn(Optional.of(activeForm));
            when(formQuestionRepository.findByBookingFormOrderByDisplayOrderAscIdAsc(activeForm))
                    .thenReturn(List.of(q));
            when(formOptionRepository.findByFormQuestionOrderByDisplayOrderAscIdAsc(q))
                    .thenReturn(List.of(opt1, opt2));

            BookingFormResponseDTO result = service.getActiveFormForBooking("empresa1", null);

            assertThat(result).isNotNull();
            assertThat(result.getSchemaJson()).isNotNull().isNotBlank();
            // Parse + assertions estructurales para que el frontend BookingFormStep.parseSchemaToFields() lo entienda
            com.fasterxml.jackson.databind.JsonNode schema = objectMapper.readTree(result.getSchemaJson());
            assertThat(schema.get("type").asText()).isEqualTo("object");
            assertThat(schema.has("properties")).isTrue();
            // Key estable "q_{id}" — frontend extrae el id en serializeAnswers
            assertThat(schema.get("properties").has("q_100")).isTrue();
            com.fasterxml.jackson.databind.JsonNode prop = schema.get("properties").get("q_100");
            assertThat(prop.get("type").asText()).isEqualTo("string");
            assertThat(prop.get("title").asText()).isEqualTo("¿Es tu primera consulta?");
            assertThat(prop.has("enum")).isTrue();
            assertThat(prop.get("enum").size()).isEqualTo(2);
            assertThat(prop.get("enum").get(0).asText()).isEqualTo("primera_vez");
            assertThat(prop.get("enum").get(1).asText()).isEqualTo("seguimiento");
            // enumLabels permite al frontend mostrar el texto humano de cada valor
            assertThat(prop.has("enumLabels")).isTrue();
            assertThat(prop.get("enumLabels").get("primera_vez").asText()).isEqualTo("Sí, primera vez");
            // required[] incluye la pregunta — frontend muestra asterisco
            assertThat(schema.has("required")).isTrue();
            assertThat(schema.get("required").get(0).asText()).isEqualTo("q_100");
        }

        @Test
        @DisplayName("G2: form con wizard MULTI_CHOICE → items.enum con todas las opciones")
        void wizardMultiChoiceGeneratesArraySchema() throws Exception {
            Company c = company(1L);
            BookingForm activeForm = form(11L, c, true, null);

            FormQuestion q = question(200L, "¿Cuáles síntomas tenés?", FormQuestionType.MULTI_CHOICE, 1, false, activeForm);
            FormOption o1 = option(2000L, "Dolor de cabeza", "dolor_cabeza", 1);
            FormOption o2 = option(2001L, "Fatiga", "fatiga", 2);
            FormOption o3 = option(2002L, "Insomnio", "insomnio", 3);

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByCompanyAndIsEnabledTrue(c))
                    .thenReturn(Optional.of(activeForm));
            when(formQuestionRepository.findByBookingFormOrderByDisplayOrderAscIdAsc(activeForm))
                    .thenReturn(List.of(q));
            when(formOptionRepository.findByFormQuestionOrderByDisplayOrderAscIdAsc(q))
                    .thenReturn(List.of(o1, o2, o3));

            BookingFormResponseDTO result = service.getActiveFormForBooking("empresa1", null);

            com.fasterxml.jackson.databind.JsonNode schema = objectMapper.readTree(result.getSchemaJson());
            com.fasterxml.jackson.databind.JsonNode prop = schema.get("properties").get("q_200");
            assertThat(prop.get("type").asText()).isEqualTo("array");
            assertThat(prop.has("items")).isTrue();
            assertThat(prop.get("items").get("enum").size()).isEqualTo(3);
            // No required (isRequired=false) → required[] no debe contener q_200 (puede no existir el field)
            if (schema.has("required")) {
                for (com.fasterxml.jackson.databind.JsonNode req : schema.get("required")) {
                    assertThat(req.asText()).isNotEqualTo("q_200");
                }
            }
        }

        @Test
        @DisplayName("G3: form con wizard TEXT + BOOLEAN → mapping correcto (sin enum)")
        void wizardTextAndBooleanGenerateBasicSchema() throws Exception {
            Company c = company(1L);
            BookingForm activeForm = form(12L, c, true, null);

            FormQuestion qText = question(300L, "Contanos brevemente tu motivo de consulta", FormQuestionType.TEXT, 1, true, activeForm);
            FormQuestion qBool = question(301L, "¿Tomás algún medicamento actualmente?", FormQuestionType.BOOLEAN, 2, true, activeForm);

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByCompanyAndIsEnabledTrue(c))
                    .thenReturn(Optional.of(activeForm));
            when(formQuestionRepository.findByBookingFormOrderByDisplayOrderAscIdAsc(activeForm))
                    .thenReturn(List.of(qText, qBool));
            // Options no aplica a TEXT/BOOLEAN — pero el service llama findByFormQuestion igual; debe retornar vacío
            when(formOptionRepository.findByFormQuestionOrderByDisplayOrderAscIdAsc(qText))
                    .thenReturn(List.of());
            when(formOptionRepository.findByFormQuestionOrderByDisplayOrderAscIdAsc(qBool))
                    .thenReturn(List.of());

            BookingFormResponseDTO result = service.getActiveFormForBooking("empresa1", null);

            com.fasterxml.jackson.databind.JsonNode schema = objectMapper.readTree(result.getSchemaJson());
            assertThat(schema.get("properties").get("q_300").get("type").asText()).isEqualTo("string");
            assertThat(schema.get("properties").get("q_300").has("enum")).isFalse();
            assertThat(schema.get("properties").get("q_301").get("type").asText()).isEqualTo("boolean");
            // Order preserved: q_300 antes que q_301 (displayOrder 1 antes que 2)
            java.util.Iterator<String> fieldNames = schema.get("properties").fieldNames();
            assertThat(fieldNames.next()).isEqualTo("q_300");
            assertThat(fieldNames.next()).isEqualTo("q_301");
        }

        @Test
        @DisplayName("G4: form SIN wizard questions → preserva schemaJson storage legacy")
        void noWizardQuestionsKeepsLegacySchema() {
            Company c = company(1L);
            String legacySchema = "{\"type\":\"object\",\"properties\":{\"nombre\":{\"type\":\"string\",\"title\":\"Tu nombre\"}}}";
            BookingForm activeForm = form(13L, c, true, legacySchema);

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByCompanyAndIsEnabledTrue(c))
                    .thenReturn(Optional.of(activeForm));
            // Wizard query devuelve vacío → service debe preservar schemaJson storage
            when(formQuestionRepository.findByBookingFormOrderByDisplayOrderAscIdAsc(activeForm))
                    .thenReturn(List.of());

            BookingFormResponseDTO result = service.getActiveFormForBooking("empresa1", null);

            // Backward compat: si NO hay wizard questions, el storage legacy se sirve tal cual
            assertThat(result.getSchemaJson()).isEqualTo(legacySchema);
        }

        @Test
        @DisplayName("G5: orden displayOrder ASC respetado — wizard reordenado en panel se refleja en cliente")
        void wizardOrderRespected() throws Exception {
            Company c = company(1L);
            BookingForm activeForm = form(14L, c, true, null);

            // Inserto en orden 2, 1 — el repo debe retornar 1 primero (displayOrder ASC).
            // Acá el test mockea el orden real que devolvería el repo (ordenado),
            // pero confirmamos que el output del schema preserva ese orden.
            FormQuestion q1 = question(401L, "Pregunta A", FormQuestionType.TEXT, 1, false, activeForm);
            FormQuestion q2 = question(402L, "Pregunta B", FormQuestionType.TEXT, 2, false, activeForm);

            when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("empresa1"))
                    .thenReturn(Optional.of(c));
            when(bookingFormRepository.findByCompanyAndIsEnabledTrue(c))
                    .thenReturn(Optional.of(activeForm));
            when(formQuestionRepository.findByBookingFormOrderByDisplayOrderAscIdAsc(activeForm))
                    .thenReturn(List.of(q1, q2));
            when(formOptionRepository.findByFormQuestionOrderByDisplayOrderAscIdAsc(any()))
                    .thenReturn(List.of());

            BookingFormResponseDTO result = service.getActiveFormForBooking("empresa1", null);
            com.fasterxml.jackson.databind.JsonNode schema = objectMapper.readTree(result.getSchemaJson());
            java.util.Iterator<String> keys = schema.get("properties").fieldNames();
            assertThat(keys.next()).isEqualTo("q_401");
            assertThat(keys.next()).isEqualTo("q_402");
        }
    }
}

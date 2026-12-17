package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.form.BookingFormCreateDTO;
import com.vinda.vinda.model.dto.form.BookingFormResponseDTO;
import com.vinda.vinda.model.dto.form.FormOptionDTO;
import com.vinda.vinda.model.dto.form.FormQuestionDTO;
import com.vinda.vinda.model.dto.form.RoutingRuleDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.BookingFormService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;
import java.util.Map;

/**
 * Controller owner para gestión de formularios condicionales de pre-turno (LF-8 2026-04-28).
 *
 * Base URL: /api/owner/booking-forms
 *
 * Multi-tenant: todas las operaciones resuelven company del owner autenticado via SecurityUtils.
 * El owner solo puede operar sobre sus propios formularios (findByIdAndCompany en el service).
 *
 * Endpoints públicos del CLIENTE van en PublicBookingFormController.
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Slf4j
@RestController
@RequestMapping("/api/owner/booking-forms")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
public class OwnerBookingFormController {

    private final BookingFormService bookingFormService;
    private final SecurityUtils securityUtils;

    /**
     * Lista los formularios de la empresa del owner.
     * GET /api/owner/booking-forms
     */
    @GetMapping
    public ResponseEntity<List<BookingFormResponseDTO>> listForms() {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("GET /api/owner/booking-forms - company={}", company.getId());
        return ResponseEntity.ok(bookingFormService.listForms(company));
    }

    /**
     * Obtiene un formulario específico.
     * GET /api/owner/booking-forms/{formId}
     */
    @GetMapping("/{formId}")
    public ResponseEntity<BookingFormResponseDTO> getForm(@PathVariable Long formId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("GET /api/owner/booking-forms/{} - company={}", formId, company.getId());
        return ResponseEntity.ok(bookingFormService.getForm(formId, company));
    }

    /**
     * Crea un nuevo formulario.
     * POST /api/owner/booking-forms
     */
    @PostMapping
    public ResponseEntity<BookingFormResponseDTO> createForm(@Valid @RequestBody BookingFormCreateDTO dto) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("POST /api/owner/booking-forms - company={}", company.getId());
        BookingFormResponseDTO created = bookingFormService.createForm(dto, company);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Actualiza un formulario existente (parcial — solo campos enviados).
     * PUT /api/owner/booking-forms/{formId}
     */
    @PutMapping("/{formId}")
    public ResponseEntity<BookingFormResponseDTO> updateForm(
            @PathVariable Long formId,
            @Valid @RequestBody BookingFormCreateDTO dto) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("PUT /api/owner/booking-forms/{} - company={}", formId, company.getId());
        return ResponseEntity.ok(bookingFormService.updateForm(formId, dto, company));
    }

    /**
     * Activa un formulario (y desactiva el anterior si había).
     * POST /api/owner/booking-forms/{formId}/activate
     *
     * V1: solo 1 form activo por empresa.
     */
    @PostMapping("/{formId}/activate")
    public ResponseEntity<BookingFormResponseDTO> activateForm(@PathVariable Long formId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("POST /api/owner/booking-forms/{}/activate - company={}", formId, company.getId());
        return ResponseEntity.ok(bookingFormService.activateForm(formId, company));
    }

    /**
     * Desactiva un formulario.
     * POST /api/owner/booking-forms/{formId}/deactivate
     */
    @PostMapping("/{formId}/deactivate")
    public ResponseEntity<BookingFormResponseDTO> deactivateForm(@PathVariable Long formId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("POST /api/owner/booking-forms/{}/deactivate - company={}", formId, company.getId());
        return ResponseEntity.ok(bookingFormService.deactivateForm(formId, company));
    }

    /**
     * Elimina un formulario (solo si no tiene submissions).
     * DELETE /api/owner/booking-forms/{formId}
     */
    @DeleteMapping("/{formId}")
    public ResponseEntity<Void> deleteForm(@PathVariable Long formId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("DELETE /api/owner/booking-forms/{} - company={}", formId, company.getId());
        bookingFormService.deleteForm(formId, company);
        return ResponseEntity.noContent().build();
    }

    /**
     * Valida un schema JSON draft-07 sin guardarlo.
     * Permite al owner testear el schema antes de activar el formulario.
     * POST /api/owner/booking-forms/validate-schema
     *
     * Body: { "schemaJson": "..." }
     * Response: { "valid": true/false, "errors": [...] }
     */
    @PostMapping("/validate-schema")
    public ResponseEntity<Map<String, Object>> validateSchema(@RequestBody Map<String, String> body) {
        Company company = securityUtils.getCurrentOwnerCompany();
        String schemaJson = body.get("schemaJson");
        log.info("POST /api/owner/booking-forms/validate-schema - company={}", company.getId());

        List<String> errors = bookingFormService.validateSchema(schemaJson);
        boolean valid = errors.isEmpty();

        return ResponseEntity.ok(Map.of(
            "valid", valid,
            "errors", errors
        ));
    }

    // ==================== Wizard: CRUD de preguntas (EJE E10 2026-05-22) ====================

    /**
     * Lista las preguntas de un formulario ordenadas por displayOrder.
     * GET /api/owner/booking-forms/{formId}/questions
     */
    @GetMapping("/{formId}/questions")
    public ResponseEntity<List<FormQuestionDTO.Response>> listQuestions(@PathVariable Long formId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("GET /api/owner/booking-forms/{}/questions - company={}", formId, company.getId());
        return ResponseEntity.ok(bookingFormService.listQuestions(formId, company));
    }

    /**
     * Agrega una pregunta al formulario (con opciones opcionales).
     * POST /api/owner/booking-forms/{formId}/questions
     */
    @PostMapping("/{formId}/questions")
    public ResponseEntity<FormQuestionDTO.Response> addQuestion(
            @PathVariable Long formId,
            @Valid @RequestBody FormQuestionDTO.CreateRequest dto) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("POST /api/owner/booking-forms/{}/questions - company={}", formId, company.getId());
        FormQuestionDTO.Response created = bookingFormService.addQuestion(formId, dto, company);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Actualiza una pregunta existente.
     * PUT /api/owner/booking-forms/{formId}/questions/{questionId}
     */
    @PutMapping("/{formId}/questions/{questionId}")
    public ResponseEntity<FormQuestionDTO.Response> updateQuestion(
            @PathVariable Long formId,
            @PathVariable Long questionId,
            @Valid @RequestBody FormQuestionDTO.CreateRequest dto) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("PUT /api/owner/booking-forms/{}/questions/{} - company={}", formId, questionId, company.getId());
        return ResponseEntity.ok(bookingFormService.updateQuestion(formId, questionId, dto, company));
    }

    /**
     * Elimina una pregunta (y sus opciones por cascade).
     * DELETE /api/owner/booking-forms/{formId}/questions/{questionId}
     */
    @DeleteMapping("/{formId}/questions/{questionId}")
    public ResponseEntity<Void> deleteQuestion(
            @PathVariable Long formId,
            @PathVariable Long questionId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("DELETE /api/owner/booking-forms/{}/questions/{} - company={}", formId, questionId, company.getId());
        bookingFormService.deleteQuestion(formId, questionId, company);
        return ResponseEntity.noContent().build();
    }

    // ==================== Wizard: CRUD de opciones (EJE E10 2026-05-22) ====================

    /**
     * Agrega una opción a una pregunta.
     * POST /api/owner/booking-forms/{formId}/questions/{questionId}/options
     */
    @PostMapping("/{formId}/questions/{questionId}/options")
    public ResponseEntity<FormOptionDTO.Response> addOption(
            @PathVariable Long formId,
            @PathVariable Long questionId,
            @Valid @RequestBody FormOptionDTO.CreateRequest dto) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("POST /api/owner/booking-forms/{}/questions/{}/options - company={}", formId, questionId, company.getId());
        FormOptionDTO.Response created = bookingFormService.addOption(formId, questionId, dto, company);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Actualiza una opción existente.
     * PUT /api/owner/booking-forms/{formId}/questions/{questionId}/options/{optionId}
     */
    @PutMapping("/{formId}/questions/{questionId}/options/{optionId}")
    public ResponseEntity<FormOptionDTO.Response> updateOption(
            @PathVariable Long formId,
            @PathVariable Long questionId,
            @PathVariable Long optionId,
            @Valid @RequestBody FormOptionDTO.CreateRequest dto) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("PUT /api/owner/booking-forms/{}/questions/{}/options/{} - company={}", formId, questionId, optionId, company.getId());
        return ResponseEntity.ok(bookingFormService.updateOption(formId, questionId, optionId, dto, company));
    }

    /**
     * Elimina una opción.
     * DELETE /api/owner/booking-forms/{formId}/questions/{questionId}/options/{optionId}
     */
    @DeleteMapping("/{formId}/questions/{questionId}/options/{optionId}")
    public ResponseEntity<Void> deleteOption(
            @PathVariable Long formId,
            @PathVariable Long questionId,
            @PathVariable Long optionId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("DELETE /api/owner/booking-forms/{}/questions/{}/options/{} - company={}", formId, questionId, optionId, company.getId());
        bookingFormService.deleteOption(formId, questionId, optionId, company);
        return ResponseEntity.noContent().build();
    }

    // ==================== Wizard: CRUD de routing rules (EJE E10 2026-05-22) ====================

    /**
     * Lista las reglas de routing de un formulario, ordenadas por priority ASC.
     * GET /api/owner/booking-forms/{formId}/routing-rules
     */
    @GetMapping("/{formId}/routing-rules")
    public ResponseEntity<List<RoutingRuleDTO.Response>> listRoutingRules(@PathVariable Long formId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("GET /api/owner/booking-forms/{}/routing-rules - company={}", formId, company.getId());
        return ResponseEntity.ok(bookingFormService.listRoutingRules(formId, company));
    }

    /**
     * Agrega una regla de routing al formulario.
     * POST /api/owner/booking-forms/{formId}/routing-rules
     */
    @PostMapping("/{formId}/routing-rules")
    public ResponseEntity<RoutingRuleDTO.Response> addRoutingRule(
            @PathVariable Long formId,
            @Valid @RequestBody RoutingRuleDTO.CreateRequest dto) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("POST /api/owner/booking-forms/{}/routing-rules - company={}", formId, company.getId());
        RoutingRuleDTO.Response created = bookingFormService.addRoutingRule(formId, dto, company);
        return ResponseEntity.status(HttpStatus.CREATED).body(created);
    }

    /**
     * Actualiza una regla de routing existente.
     * PUT /api/owner/booking-forms/{formId}/routing-rules/{ruleId}
     */
    @PutMapping("/{formId}/routing-rules/{ruleId}")
    public ResponseEntity<RoutingRuleDTO.Response> updateRoutingRule(
            @PathVariable Long formId,
            @PathVariable Long ruleId,
            @Valid @RequestBody RoutingRuleDTO.CreateRequest dto) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("PUT /api/owner/booking-forms/{}/routing-rules/{} - company={}", formId, ruleId, company.getId());
        return ResponseEntity.ok(bookingFormService.updateRoutingRule(formId, ruleId, dto, company));
    }

    /**
     * Elimina una regla de routing.
     * DELETE /api/owner/booking-forms/{formId}/routing-rules/{ruleId}
     */
    @DeleteMapping("/{formId}/routing-rules/{ruleId}")
    public ResponseEntity<Void> deleteRoutingRule(
            @PathVariable Long formId,
            @PathVariable Long ruleId) {
        Company company = securityUtils.getCurrentOwnerCompany();
        log.info("DELETE /api/owner/booking-forms/{}/routing-rules/{} - company={}", formId, ruleId, company.getId());
        bookingFormService.deleteRoutingRule(formId, ruleId, company);
        return ResponseEntity.noContent().build();
    }
}

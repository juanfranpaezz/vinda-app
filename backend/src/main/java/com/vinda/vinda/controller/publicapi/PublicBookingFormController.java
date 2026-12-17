package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.form.BookingFormResponseDTO;
import com.vinda.vinda.model.dto.form.FormSubmitDTO;
import com.vinda.vinda.model.dto.form.RoutingResultDTO;
import com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.BookingFormService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controller público para formularios condicionales de pre-turno (LF-8 2026-04-28).
 *
 * Base URL: /api/public/companies/{username}/booking-form
 *
 * Seguridad del endpoint de submit (EC-plan §4 R7 + R8):
 * - El endpoint está autenticado (V1: solo clientes logueados).
 * - El companyUsername viene del path (no del body del cliente — IDOR prevention).
 * - Retorna solo { resolvedProfessionalId, resolvedServiceId, matched, submissionId }.
 *   NO expone configuración interna ni datos de otros clientes.
 * - La empresa se resuelve por username, no por ID (el cliente no puede adivinar IDs).
 *
 * R8 (plan §4): submit endpoint público — verificar que no expone datos privados.
 * R9 (plan §4): skipIfHasHistory lookup filtra por companyId (multi-tenant R-04).
 *
 * @author VINDA Team
 * @since 2026-04-28 (LF-8)
 */
@Slf4j
@RestController
@RequestMapping("/api/public/companies/{username}/booking-form")
@RequiredArgsConstructor
public class PublicBookingFormController {

    private final BookingFormService bookingFormService;
    private final SecurityUtils securityUtils;

    /**
     * Retorna el formulario activo de la empresa para el flujo de booking del cliente.
     * GET /api/public/companies/{username}/booking-form
     *
     * Autenticación: requerida en V1 (para evaluar skipIfHasHistory).
     * Si el formulario está inactivo o no existe → 204 No Content.
     * Si skipIfHasHistory aplica para este cliente → 204 No Content (cliente va directo al slot picker).
     *
     * Response segura: retorna schemaJson (solo el schema, sin datos de otros clientes).
     */
    @GetMapping
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public ResponseEntity<BookingFormResponseDTO> getActiveForm(@PathVariable String username) {
        // Sanear log param — P-2 pattern (no log input crudo que puede contener CRLF)
        String safeUsername = username != null ? username.replaceAll("[\r\n\t]", "_") : null;
        log.info("GET /api/public/companies/{}/booking-form", safeUsername);

        UserAccount currentUser = securityUtils.getCurrentUserAccount();
        BookingFormResponseDTO form = bookingFormService.getActiveFormForBooking(username, currentUser);

        if (form == null) {
            // Sin formulario activo o skipIfHasHistory aplica → el cliente va directo al slot picker
            return ResponseEntity.noContent().build();
        }

        return ResponseEntity.ok(form);
    }

    /**
     * Recibe las respuestas del cliente y retorna el resultado del routing.
     * POST /api/public/companies/{username}/booking-form/submit
     *
     * Autenticación: requerida en V1.
     * Rate limit: el endpoint no tiene rate limit propio — heredado del filtro global.
     *
     * Seguridad: retorna solo matched + resolvedIds + submissionId.
     * NO expone datos de otros clientes, configuración interna, ni reglas del negocio.
     *
     * R8: solo { resolvedProfessionalId, resolvedServiceId, matched, submissionId, nombres para UX }.
     */
    @PostMapping("/submit")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public ResponseEntity<RoutingResultDTO> submitForm(
            @PathVariable String username,
            @Valid @RequestBody FormSubmitDTO dto) {
        String safeUsername = username != null ? username.replaceAll("[\r\n\t]", "_") : null;
        log.info("POST /api/public/companies/{}/booking-form/submit - formId={}", safeUsername, dto.getFormId());

        UserAccount currentUser = securityUtils.getCurrentUserAccount();
        RoutingResultDTO result = bookingFormService.submitForm(username, dto, currentUser);

        return ResponseEntity.ok(result);
    }

    /**
     * Retorna profesionales de la empresa filtrados por los IDs del routing result (EJE E13 2026-05-22).
     * GET /api/public/companies/{username}/booking-form/professionals?ids=1,2,3
     *
     * Seguridad multi-tenant: los IDs que no pertenezcan a la empresa se descartan silenciosamente.
     * No expone datos privados (phone, coordinatorWhatsapp, etc.) — retorna ProfessionalPublicDTO.
     * Autenticación: requerida (V1: solo clientes logueados pueden acceder al flujo de booking).
     *
     * Cap: máximo 50 IDs por request para prevenir enumeración masiva de perfiles.
     */
    @GetMapping("/professionals")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public ResponseEntity<List<ProfessionalPublicDTO>> getFilteredProfessionals(
            @PathVariable String username,
            @RequestParam(required = false) List<Long> ids) {
        String safeUsername = username != null ? username.replaceAll("[\r\n\t]", "_") : null;
        log.info("GET /api/public/companies/{}/booking-form/professionals ids={}", safeUsername,
                ids != null ? ids.size() : 0);

        List<ProfessionalPublicDTO> result = bookingFormService.getFilteredProfessionals(username, ids);
        return ResponseEntity.ok(result);
    }

    /**
     * Alias semántico del endpoint submit para el flujo Laura bifurcado (EJE E12 2026-05-22).
     * POST /api/public/companies/{username}/booking-form/route
     *
     * Mismo comportamiento que /submit — retorna RoutingResultDTO con:
     * - filteredServiceIds: servicios disponibles según TODAS las reglas matcheadas
     * - filteredProfessionalIds: profesionales disponibles según TODAS las reglas matcheadas
     * - matched: si alguna regla coincidió
     * - resolvedProfessionalId/ServiceId: primera regla matcheada (backward compat)
     * - submissionId: ID de la submission guardada
     *
     * El frontend usa filteredServiceIds para mostrar el selector de servicios filtrado,
     * y filteredProfessionalIds para el selector de profesionales filtrado.
     * Null/vacío → sin restricción (cliente ve todos los servicios/profesionales).
     *
     * Seguridad: mismas garantías que /submit — no expone configuración interna.
     */
    @PostMapping("/route")
    @PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
    public ResponseEntity<RoutingResultDTO> routeForm(
            @PathVariable String username,
            @Valid @RequestBody FormSubmitDTO dto) {
        String safeUsername = username != null ? username.replaceAll("[\r\n\t]", "_") : null;
        log.info("POST /api/public/companies/{}/booking-form/route - formId={}", safeUsername, dto.getFormId());

        UserAccount currentUser = securityUtils.getCurrentUserAccount();
        RoutingResultDTO result = bookingFormService.submitForm(username, dto, currentUser);

        return ResponseEntity.ok(result);
    }
}

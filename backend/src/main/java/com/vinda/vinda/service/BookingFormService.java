package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.form.BookingFormCreateDTO;
import com.vinda.vinda.model.dto.form.BookingFormResponseDTO;
import com.vinda.vinda.model.dto.form.FormOptionDTO;
import com.vinda.vinda.model.dto.form.FormQuestionDTO;
import com.vinda.vinda.model.dto.form.FormSubmitDTO;
import com.vinda.vinda.model.dto.form.RoutingResultDTO;
import com.vinda.vinda.model.dto.form.RoutingRuleDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio de formularios condicionales de pre-turno (LF-8 2026-04-28).
 *
 * Gestiona el CRUD del owner y el flujo de submission del cliente.
 */
public interface BookingFormService {

    // ==================== Owner CRUD ====================

    /**
     * Lista los formularios de la empresa.
     * Multi-tenant: filtra por company (R-04).
     */
    List<BookingFormResponseDTO> listForms(Company company);

    /**
     * Obtiene un formulario por ID verificando ownership (R-04).
     */
    BookingFormResponseDTO getForm(Long formId, Company company);

    /**
     * Crea un nuevo formulario para la empresa.
     * Valida JSON schema si schemaJson != null.
     */
    BookingFormResponseDTO createForm(BookingFormCreateDTO dto, Company company);

    /**
     * Actualiza un formulario existente.
     * Valida JSON schema si schemaJson != null.
     */
    BookingFormResponseDTO updateForm(Long formId, BookingFormCreateDTO dto, Company company);

    /**
     * Activa un formulario (y desactiva el anterior si existía).
     * V1: solo 1 form activo por empresa.
     */
    BookingFormResponseDTO activateForm(Long formId, Company company);

    /**
     * Desactiva el formulario activo de la empresa.
     */
    BookingFormResponseDTO deactivateForm(Long formId, Company company);

    /**
     * Elimina un formulario (solo si no tiene submissions).
     * Si tiene submissions → lanza IllegalStateException (proteger historial).
     */
    void deleteForm(Long formId, Company company);

    // ==================== Cliente: submit + routing ====================

    /**
     * Procesa las respuestas del cliente y retorna el resultado del routing.
     *
     * @param companyUsername Username público de la empresa (para lookup sin companyId).
     * @param dto             Respuestas del cliente.
     * @param currentUser     Usuario autenticado (V1: siempre autenticado).
     * @return RoutingResultDTO con el profesional/servicio sugerido (o matched=false).
     */
    RoutingResultDTO submitForm(String companyUsername, FormSubmitDTO dto, UserAccount currentUser);

    /**
     * Retorna el formulario activo de la empresa (para el cliente en el flujo de booking).
     * Null si la empresa no tiene formulario activo o conditionalFormsEnabled=false.
     *
     * @param companyUsername Username público de la empresa.
     * @param currentUser     Usuario autenticado (para verificar skipIfHasHistory).
     * @return Form activo o null.
     */
    BookingFormResponseDTO getActiveFormForBooking(String companyUsername, UserAccount currentUser);

    /**
     * Valida un JSON schema draft-07 y retorna lista de errores (vacía si válido).
     * Usado por el owner para testear el schema antes de activarlo.
     */
    List<String> validateSchema(String schemaJson);

    // ==================== Wizard: CRUD de preguntas (EJE E10 2026-05-22) ====================

    /**
     * Lista las preguntas de un formulario, ordenadas por displayOrder ASC.
     * Multi-tenant: verifica que formId pertenece a la company antes de operar.
     */
    List<FormQuestionDTO.Response> listQuestions(Long formId, Company company);

    /**
     * Agrega una pregunta al formulario. Incluye opciones si se proveen.
     * Multi-tenant: verifica que formId pertenece a la company.
     */
    FormQuestionDTO.Response addQuestion(Long formId, FormQuestionDTO.CreateRequest dto, Company company);

    /**
     * Actualiza una pregunta existente.
     * Multi-tenant: verifica que questionId pertenece al formId de la company.
     */
    FormQuestionDTO.Response updateQuestion(Long formId, Long questionId, FormQuestionDTO.CreateRequest dto, Company company);

    /**
     * Elimina una pregunta (y sus opciones por cascade).
     * Multi-tenant: verifica que questionId pertenece al formId de la company.
     */
    void deleteQuestion(Long formId, Long questionId, Company company);

    // ==================== Wizard: CRUD de opciones (EJE E10 2026-05-22) ====================

    /**
     * Agrega una opción a una pregunta SINGLE_CHOICE o MULTI_CHOICE.
     * Multi-tenant: verifica la cadena formId → questionId → company.
     */
    FormOptionDTO.Response addOption(Long formId, Long questionId, FormOptionDTO.CreateRequest dto, Company company);

    /**
     * Actualiza una opción existente.
     */
    FormOptionDTO.Response updateOption(Long formId, Long questionId, Long optionId, FormOptionDTO.CreateRequest dto, Company company);

    /**
     * Elimina una opción.
     */
    void deleteOption(Long formId, Long questionId, Long optionId, Company company);

    // ==================== Wizard: CRUD de routing rules (EJE E10 2026-05-22) ====================

    /**
     * Lista las reglas de routing de un formulario, ordenadas por priority ASC.
     * Multi-tenant: verifica que formId pertenece a la company.
     */
    List<RoutingRuleDTO.Response> listRoutingRules(Long formId, Company company);

    /**
     * Agrega una regla de routing al formulario.
     * Valida que resolvedProfessionalId/ServiceId pertenezcan a la misma empresa (cross-tenant prevention).
     * Multi-tenant: verifica que formId pertenece a la company.
     */
    RoutingRuleDTO.Response addRoutingRule(Long formId, RoutingRuleDTO.CreateRequest dto, Company company);

    /**
     * Actualiza una regla de routing existente.
     * Misma validación cross-tenant que addRoutingRule.
     */
    RoutingRuleDTO.Response updateRoutingRule(Long formId, Long ruleId, RoutingRuleDTO.CreateRequest dto, Company company);

    /**
     * Elimina una regla de routing.
     */
    void deleteRoutingRule(Long formId, Long ruleId, Company company);

    // ==================== E13: Profesionales filtrados por routing result (2026-05-22) ====================

    /**
     * Retorna los profesionales de la empresa filtrados por los IDs del routing result.
     *
     * Multi-tenant: solo retorna profesionales que pertenezcan a la empresa identificada
     * por companyUsername. Los IDs que no pertenezcan a la empresa se ignoran silenciosamente
     * (prevención de IDOR / cross-tenant leak).
     *
     * Seguridad: no expone datos privados (phone, coordinatorWhatsapp, etc.) —
     * retorna ProfessionalPublicDTO (id, fullName, bio, avatarUrl).
     *
     * @param companyUsername Username público de la empresa.
     * @param professionalIds Lista de IDs del routing result (max 50 para prevenir abusos).
     * @return Lista de ProfessionalPublicDTO intersectados con los profesionales de la empresa.
     */
    List<com.vinda.vinda.model.dto.professional.ProfessionalPublicDTO> getFilteredProfessionals(
            String companyUsername, List<Long> professionalIds);
}

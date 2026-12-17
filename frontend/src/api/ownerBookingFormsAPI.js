/**
 * Owner Booking Forms API — conditional forms V1.0 (LF-8 2026-04-28).
 * Endpoints live under /api/owner/booking-forms.
 *
 * Security: all endpoints require ROLE_OWNER or ROLE_SUPERVISOR (JWT).
 * Multi-tenant: company resolved from JWT on the backend — no companyId param needed (R-04).
 *
 * V1 constraint: 1 active form per company. activateForm deactivates any other active form.
 *
 * JSON schema (legacy modo avanzado): stored as raw JSON string (schemaJson).
 * The editor in BookingFormEditorPage sends it as a string; the backend validates it with
 * networknt JSON Schema draft-07.
 *
 * Wizard visual (EJE 17 — 2026-05-22): además del schemaJson legacy, el wizard maneja
 * preguntas + opciones + routing rules como ENTITIES independientes via endpoints CRUD.
 * Backend mantiene ambos modelos en paralelo — el cliente decide cuál usar.
 */
import { api } from '../services/httpClient';

export const ownerBookingFormsAPI = {
  /**
   * GET /api/owner/booking-forms
   * Returns all forms for the authenticated owner's company.
   * Response: BookingFormResponseDTO[] (plain array, not paginated).
   */
  listForms: () => api.get('/owner/booking-forms'),

  /**
   * GET /api/owner/booking-forms/:formId
   * Returns a single form by ID (must belong to the owner's company).
   */
  getForm: (formId) => api.get(`/owner/booking-forms/${formId}`),

  /**
   * POST /api/owner/booking-forms
   * Creates a new form. If isEnabled=true, deactivates any other active form.
   * Body: { name, schemaJson, isEnabled, skipIfHasHistory }
   */
  createForm: (data) => api.post('/owner/booking-forms', data),

  /**
   * PUT /api/owner/booking-forms/:formId
   * Updates a form. isEnabled=true triggers deactivation of other active forms.
   * Body: { name?, schemaJson?, isEnabled?, skipIfHasHistory? }
   */
  updateForm: (formId, data) => api.put(`/owner/booking-forms/${formId}`, data),

  /**
   * POST /api/owner/booking-forms/:formId/activate
   * Activates the form (isEnabled=true). Deactivates any other active form (V1 1-active limit).
   * Returns updated BookingFormResponseDTO.
   */
  activateForm: (formId) => api.post(`/owner/booking-forms/${formId}/activate`),

  /**
   * POST /api/owner/booking-forms/:formId/deactivate
   * Deactivates the form (isEnabled=false). Clients will no longer see the form.
   */
  deactivateForm: (formId) => api.post(`/owner/booking-forms/${formId}/deactivate`),

  /**
   * DELETE /api/owner/booking-forms/:formId
   * Deletes the form. Fails with 409 if there are existing submissions.
   */
  deleteForm: (formId) => api.delete(`/owner/booking-forms/${formId}`),

  /**
   * POST /api/owner/booking-forms/validate-schema
   * Validates a JSON schema string without saving.
   * Body: { schemaJson: string }
   * Response: { errors: string[] } — empty array = valid schema.
   */
  validateSchema: (schemaJson) => api.post('/owner/booking-forms/validate-schema', { schemaJson }),

  // ==================== Wizard visual: Questions CRUD (EJE 17 — 2026-05-22) ====================

  /**
   * GET /api/owner/booking-forms/:formId/questions
   * Lista preguntas del form ordenadas por displayOrder ASC.
   * Response: FormQuestionDTO.Response[] (con opciones embebidas).
   */
  listQuestions: (formId) => api.get(`/owner/booking-forms/${formId}/questions`),

  /**
   * POST /api/owner/booking-forms/:formId/questions
   * Crea una pregunta. Si `data.options` se incluye, las opciones se crean en la misma transacción.
   * Body: { questionText, questionType, displayOrder?, isRequired?, conditionJson?, options?: [{optionText, optionValue, displayOrder?}] }
   */
  addQuestion: (formId, data) => api.post(`/owner/booking-forms/${formId}/questions`, data),

  /**
   * PUT /api/owner/booking-forms/:formId/questions/:questionId
   * Actualiza pregunta existente.
   * Body: idem addQuestion.
   */
  updateQuestion: (formId, questionId, data) =>
    api.put(`/owner/booking-forms/${formId}/questions/${questionId}`, data),

  /**
   * DELETE /api/owner/booking-forms/:formId/questions/:questionId
   * Borra pregunta (cascade borra opciones).
   */
  deleteQuestion: (formId, questionId) =>
    api.delete(`/owner/booking-forms/${formId}/questions/${questionId}`),

  // ==================== Wizard visual: Options CRUD (EJE 17 — 2026-05-22) ====================

  /**
   * POST /api/owner/booking-forms/:formId/questions/:questionId/options
   * Agrega opción a pregunta. Solo válido para SINGLE_CHOICE / MULTI_CHOICE.
   * Body: { optionText, optionValue, displayOrder? }
   */
  addOption: (formId, questionId, data) =>
    api.post(`/owner/booking-forms/${formId}/questions/${questionId}/options`, data),

  /**
   * PUT /api/owner/booking-forms/:formId/questions/:questionId/options/:optionId
   * Actualiza opción existente.
   */
  updateOption: (formId, questionId, optionId, data) =>
    api.put(`/owner/booking-forms/${formId}/questions/${questionId}/options/${optionId}`, data),

  /**
   * DELETE /api/owner/booking-forms/:formId/questions/:questionId/options/:optionId
   * Borra opción. Si la opción está referenciada en RoutingRule.conditionJson,
   * la rule queda huérfana — el frontend debe limpiar rules antes de borrar opción
   * o el backend hace cleanup en cascada (verificar comportamiento real en R-phase).
   */
  deleteOption: (formId, questionId, optionId) =>
    api.delete(`/owner/booking-forms/${formId}/questions/${questionId}/options/${optionId}`),

  // ==================== Wizard visual: Routing Rules CRUD (EJE 17 — 2026-05-22) ====================

  /**
   * GET /api/owner/booking-forms/:formId/routing-rules
   * Lista rules ordenadas por priority ASC.
   */
  listRoutingRules: (formId) => api.get(`/owner/booking-forms/${formId}/routing-rules`),

  /**
   * POST /api/owner/booking-forms/:formId/routing-rules
   * Crea regla de routing.
   * Body: { ruleName?, conditionJson?, resolvedProfessionalId?, resolvedServiceId?, priority? }
   */
  addRoutingRule: (formId, data) => api.post(`/owner/booking-forms/${formId}/routing-rules`, data),

  /**
   * PUT /api/owner/booking-forms/:formId/routing-rules/:ruleId
   * Actualiza regla.
   */
  updateRoutingRule: (formId, ruleId, data) =>
    api.put(`/owner/booking-forms/${formId}/routing-rules/${ruleId}`, data),

  /**
   * DELETE /api/owner/booking-forms/:formId/routing-rules/:ruleId
   * Borra regla.
   */
  deleteRoutingRule: (formId, ruleId) =>
    api.delete(`/owner/booking-forms/${formId}/routing-rules/${ruleId}`),
};

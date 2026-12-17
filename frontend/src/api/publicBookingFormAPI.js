/**
 * Public Booking Form API — client-side conditional forms (LF-8 2026-04-28).
 *
 * Endpoints live under /api/public/companies/{username}/booking-form.
 *
 * Security: both endpoints require authentication (IS_AUTHENTICATED) in V1.
 * The authenticated token is injected automatically by httpClient interceptor.
 *
 * 204 No Content handling: getActiveForm returns null when the backend responds 204
 * (no active form, or skipIfHasHistory triggered). The caller (BookingFormStep) must
 * skip the form step and go directly to the slot picker when null is returned.
 *
 * IDOR prevention: the company is resolved by username (path param), never by an
 * ID provided in the request body. The client cannot forge a different company.
 *
 * XSS: answers are submitted as plain text strings. The frontend NEVER renders
 * submitted answers as innerHTML — always as text content (textContent or {answer}).
 */
import { httpClient, api } from '../services/httpClient';

/**
 * GET /api/public/companies/{username}/booking-form
 *
 * Returns the active booking form for the company, or null if:
 *   - The company has no active form (204 No Content).
 *   - skipIfHasHistory applies (client has prior appointments — backend returns 204).
 *
 * The BookingFormResponseDTO contains:
 *   { id, companyId, name, schemaJson, isEnabled, skipIfHasHistory, createdAt, updatedAt }
 *
 * schemaJson is a JSON Schema draft-07 string — parse it to render the form questions.
 *
 * @param {string} companyUsername - The company's public @username
 * @returns {Promise<Object|null>} BookingFormResponseDTO or null
 */
export const getActiveBookingForm = async (companyUsername) => {
  try {
    // Use raw httpClient to intercept 204 before api helper discards non-200 structure
    const response = await httpClient.get(
      `/public/companies/${encodeURIComponent(companyUsername)}/booking-form`
    );
    // 200 OK: form exists and must be shown
    return response.data ?? null;
  } catch (err) {
    // 204 No Content comes as a non-error 2xx — axios resolves it normally.
    // However some Axios versions may throw on empty body. Guard here.
    if (err?.response?.status === 204) return null;
    // 404: company not found — treat as no form (caller will skip the step)
    if (err?.response?.status === 404) return null;
    // Auth errors (401, 403) propagate so the calling flow can redirect to login
    throw err;
  }
};

/**
 * POST /api/public/companies/{username}/booking-form/submit
 *
 * Submits the client's form answers and returns routing results.
 *
 * Request body (FormSubmitDTO):
 *   { formId: number, answers: Array<{ questionId: number, answer: string }> }
 *
 * Response (RoutingResultDTO):
 *   { matched, resolvedProfessionalId, resolvedServiceId, submissionId,
 *     resolvedProfessionalName, resolvedServiceName }
 *
 * When matched=false, the client continues to choose freely in the slot picker.
 * When matched=true, the slot picker is pre-filtered by resolvedProfessionalId / resolvedServiceId.
 *
 * The submissionId should be passed to the appointment creation request to link
 * the submission to the resulting appointment (V1.1 — not yet wired in V1.0).
 *
 * @param {string} companyUsername - The company's public @username
 * @param {number} formId - ID of the form being submitted
 * @param {Array<{questionId: number, answer: string}>} answers
 * @returns {Promise<Object>} RoutingResultDTO
 */
export const submitBookingForm = async (companyUsername, formId, answers) => {
  return api.post(
    `/public/companies/${encodeURIComponent(companyUsername)}/booking-form/submit`,
    { formId, answers }
  );
};

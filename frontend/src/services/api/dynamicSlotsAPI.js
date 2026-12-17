/**
 * Dynamic Slots API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const dynamicSlotsAPI = {
  getConfig: (professionalId) =>
    api.get(`/owner/dynamic-slots/${professionalId}`),

  previewEnable: (professionalId) =>
    api.get(`/owner/dynamic-slots/${professionalId}/preview`),

  enable: (professionalId, bufferMinutes, confirmed = true) =>
    api.post(`/owner/dynamic-slots/${professionalId}/enable`, {
      bufferMinutesBetweenAppointments: bufferMinutes,
      confirmed,
    }),

  disable: (professionalId) =>
    api.post(`/owner/dynamic-slots/${professionalId}/disable`, {}),

  updateBuffer: (professionalId, bufferMinutes) =>
    api.patch(`/owner/dynamic-slots/${professionalId}/buffer`, {
      bufferMinutesBetweenAppointments: bufferMinutes,
    }),

  // ── Granular schedule rules V1.0-Laura ─────────────────────────────────────

  /**
   * GET /api/owner/dynamic-slots/{professionalId}/schedule-rules
   * Retorna las reglas de horario por servicio del profesional (agrupadas por ProfessionalService).
   * Respuesta: ProfessionalScheduleRulesDTO { professionalId, professionalName, services[] }
   */
  getScheduleRules: (professionalId) =>
    api.get(`/owner/dynamic-slots/${professionalId}/schedule-rules`),

  /**
   * PUT /api/owner/dynamic-slots/{professionalId}/schedule-rules
   * Guarda (batch reemplazante) todas las reglas de horario de un profesional.
   * Payload: ServiceScheduleRuleBatchRequestDTO {
   *   services: [{
   *     professionalServiceId,
   *     scheduleRules: [{
   *       weekday, startTime, endTime,
   *       isActive,  // IMPORTANTE: key correcta es "isActive" (no "active") — @JsonProperty en DTO backend.
   *                  // ServiceScheduleMatrix.jsx usa isActive correctamente (V2 fix 2026-05-27).
   *       slotDurationOverrideMinutes?: number | null  // Q5=A: nullable, null = fallback Service.durationMinutes
   *     }]
   *   }]
   * }
   * Wave SD-BE agrega slotDurationOverrideMinutes a ServiceScheduleRule. Backward compat:
   * reglas existentes con null usan el durationMinutes del servicio (sin cambio de comportamiento).
   */
  saveScheduleRules: (professionalId, payload) =>
    api.put(`/owner/dynamic-slots/${professionalId}/schedule-rules`, payload),

  /**
   * GET /api/public/companies/{companyId}/branches/{branchId}/rooms/{roomId}/availability?date=YYYY-MM-DD
   * Disponibilidad on-the-fly de la sala en una fecha. Post-REFACTOR B-BE-1 (backend 2026-05-29),
   * cuando los profesionales de la sala están en modo dinámico el backend devuelve slots calculados
   * desde ServiceScheduleRule + Appointments confirmados — sin requerir AVAILABLE filler.
   *
   * Por qué reusa el endpoint público y NO crea uno owner-only nuevo:
   *  - El endpoint público delega a RoomAvailabilityServiceImpl.computeOnTheFlyAvailability
   *    cuando ALL_DYNAMIC, igual semántica que necesitaríamos en owner-side.
   *  - El plan B-BE-1 §4.1 B6 proponía endpoint nuevo `/api/owner/rooms/{id}/dynamic-availability`
   *    para rango (from-to). En V1.0-Laura el viewer pagina por día (controlled UX, ver
   *    RoomScheduleViewerDynamic), por lo que UN día = UN request es suficiente y evita
   *    duplicar lógica de tenant en otro controller.
   *  - Multi-tenant ya cubierto: el path tiene companyId + branchId; el backend valida
   *    pertenencia (RoomAvailabilityServiceImpl.getRoomAvailability líneas 88-94).
   *
   * @param companyId company de la sala (debe matchear branch.companyId)
   * @param branchId branch de la sala
   * @param roomId sala objetivo
   * @param date YYYY-MM-DD
   * @returns RoomAvailabilityResponseDTO { date, slots[{startAt, endAt, serviceId, serviceName, availableProfessionals[]}], branchTimezone, ... }
   */
  getRoomAvailability: (companyId, branchId, roomId, date) =>
    api.get(
      `/public/companies/${companyId}/branches/${branchId}/rooms/${roomId}/availability`,
      { params: { date } }
    ),
};

export default dynamicSlotsAPI;

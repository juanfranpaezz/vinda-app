// API para gestión de profesionales por parte del owner
import { api } from '../httpClient';

/**
 * Obtiene la lista de profesionales de una empresa.
 * @param {number} companyId
 * @returns {Promise<Array>}
 */
export const getCompanyProfessionals = (companyId) =>
  api.get('/owner/professionals', { params: { companyId } });

/**
 * Obtiene los detalles completos de un profesional.
 * @param {number} professionalId
 * @param {number} companyId
 * @returns {Promise<Object>}
 */
export const getProfessionalDetails = (professionalId, companyId) =>
  api.get(`/owner/professionals/${professionalId}/details`, { params: { companyId } });

/**
 * Obtiene el resumen de horarios de un profesional.
 * @param {number} professionalId
 * @param {number} companyId
 * @param {string} startDate
 * @param {string} endDate
 * @returns {Promise<Object>}
 */
export const getScheduleOverview = (professionalId, companyId, startDate, endDate) =>
  api.get(`/owner/professionals/${professionalId}/schedule-overview`, {
    params: { companyId, startDate, endDate },
  });

/**
 * Obtiene los horarios completos de un profesional (propios + salas + appointments).
 * @param {number} professionalId
 * @param {number} companyId
 * @param {string} startDate
 * @param {string} endDate
 * @returns {Promise<Array>} Array de CompleteProfessionalScheduleDTO
 */
export const getCompleteSchedule = (professionalId, companyId, startDate, endDate) =>
  api.get(`/owner/companies/${companyId}/professionals/${professionalId}/schedules`, {
    params: { startDate, endDate },
  });

/**
 * Obtiene los horarios ocupados (turnos reservados) de un profesional.
 * @param {number} professionalId
 * @param {number} companyId
 * @param {string} range - 'week' | 'month' | 'all'
 * @returns {Promise<Array>}
 */
export const getOccupiedSchedule = (professionalId, companyId, range = 'week') =>
  api.get(`/owner/professionals/${professionalId}/schedule`, { params: { companyId, range } });

/**
 * Actualiza los horarios de un profesional.
 * @param {number} professionalId
 * @param {number} companyId
 * @param {Array} schedule
 * @returns {Promise<Object>}
 */
export const updateSchedule = (professionalId, companyId, schedule) =>
  api.put(`/owner/professionals/${professionalId}/schedule`, schedule, {
    params: { companyId },
  });

/**
 * Verifica si el owner puede gestionar horarios directamente.
 * @param {number} professionalId
 * @param {number} companyId
 * @returns {Promise<boolean>}
 */
export const canManageDirectly = (professionalId, companyId) =>
  api.get(`/owner/professionals/${professionalId}/can-manage-directly`, {
    params: { companyId },
  });

/**
 * Desactiva un profesional de la empresa (soft delete).
 * @param {number} professionalId
 * @param {number} companyId
 * @returns {Promise<void>}
 */
export const deactivateProfessional = (professionalId, companyId) =>
  api.delete(`/owner/professionals/${professionalId}`, { params: { companyId } });

/**
 * Genera horarios desde un patrón recurrente.
 * @param {number} professionalId
 * @param {number} companyId
 * @param {Object} pattern
 * @returns {Promise<Object>}
 */
export const generateScheduleFromPattern = (professionalId, companyId, pattern) =>
  api.post(
    `/owner/professionals/${professionalId}/schedule/from-pattern`,
    pattern,
    { params: { companyId } }
  );

/**
 * Obtiene el equipo completo de una empresa (F1-BE-1).
 * Devuelve lista ordenada: owner primero → supervisores → profesionales → alfabético.
 * El backend ya resuelve el orden; NO re-ordenar en frontend.
 * @param {number} companyId
 * @returns {Promise<Array<TeamMemberDTO>>}
 */
export const getTeam = (companyId) =>
  api.get('/owner/team', { params: { companyId } });

/**
 * Auto-promociona al dueño como profesional de su propia empresa (F1-BE-2 — Bloque 3b).
 * El backend crea ProfessionalProfile con nombre/foto del UserAccount y duración default 30 min,
 * más ProfessionalCompanyAssignment activo con role=PROFESSIONAL.
 *
 * ASUNCIÓN: el endpoint POST /owner/companies/{companyId}/self-enroll-professional
 * lo crea F1-BE-2 en Bloque 3b — este cliente queda listo para cuando esté disponible.
 *
 * @param {number} companyId
 * @returns {Promise<Object>} ProfessionalProfile creado
 */
export const selfEnrollProfessional = (companyId) =>
  api.post(`/owner/companies/${companyId}/self-enroll-professional`);

/**
 * Quita un rol específico (PROFESSIONAL o SUPERVISOR) de un miembro del equipo sin eliminarlo.
 *
 * Solo el OWNER puede llamar a este endpoint (el backend valida con @PreAuthorize IS_OWNER_FOR_COMPANY).
 * El rol OWNER nunca puede quitarse por esta vía.
 *
 * Endpoint: DELETE /api/owner/team/{userAccountId}/roles/{role}?companyId={companyId}
 * Respuesta: TeamMemberDTO actualizado (con roles[] reflejando los roles que quedan).
 *
 * @param {number} userAccountId  ID del UserAccount cuyo rol se quita
 * @param {string} role           Rol a quitar: 'PROFESSIONAL' o 'SUPERVISOR'
 * @param {number} companyId      ID de la empresa (multi-tenant boundary)
 * @returns {Promise<Object>} TeamMemberDTO actualizado
 */
export const removeRoleFromMember = (userAccountId, role, companyId) =>
  api.delete(`/owner/team/${userAccountId}/roles/${role}`, { params: { companyId } });

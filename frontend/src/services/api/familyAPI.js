/**
 * API para gestión de familiares dependientes.
 * Base URL: /api/family-members
 *
 * Los errores de validación de campo son accesibles en error.fieldErrors
 * (mapeados automáticamente por httpClient desde el campo 'details' del backend).
 *
 * @module familyAPI
 */
import { api } from '../httpClient';

/** Lista todos los familiares del usuario autenticado. */
export const getFamilyMembers = () => api.get('/family-members');

/** Crea un nuevo familiar. */
export const createFamilyMember = (data) => api.post('/family-members', data);

/** Actualiza los datos de un familiar. */
export const updateFamilyMember = (id, data) => api.put(`/family-members/${id}`, data);

/** Elimina un familiar. */
export const deleteFamilyMember = (id) => api.delete(`/family-members/${id}`);

/** Agrega un tutor secundario a un familiar. */
export const addTutor = (familyMemberId, tutorUserId) =>
  api.post(`/family-members/${familyMemberId}/tutors`, { tutorUserId });

/**
 * Obtiene los turnos reservados para un familiar en un rango de fechas.
 * @param {number} familyMemberId
 * @param {string} startDate - 'YYYY-MM-DD'
 * @param {string} endDate   - 'YYYY-MM-DD'
 */
export const getFamilyMemberAppointments = (familyMemberId, startDate, endDate) =>
  api.get(`/family-members/${familyMemberId}/appointments`, {
    params: { startDate, endDate },
  });

// ── Solicitudes de tutela entrantes ───────────────────────────────────────────

/** Lista todas las solicitudes de tutela del usuario autenticado como familiar. */
export const getIncomingFamilyRequests = () =>
  api.get('/family-members/incoming-requests');

/** Cantidad de solicitudes PENDING sin responder. */
export const getPendingFamilyRequestsCount = () =>
  api.get('/family-members/incoming-requests/count');

/**
 * Acepta una solicitud de tutela con opciones de acceso.
 * @param {number} tutorRelationId
 * @param {{ allowManagement: boolean, privateMode: boolean }} options
 */
export const acceptFamilyRequest = (
  tutorRelationId,
  options = { allowManagement: true, privateMode: false }
) => api.post(`/family-members/incoming-requests/${tutorRelationId}/accept`, options);

/**
 * Modifica el nivel de acceso de un tutor en un vínculo ya ACCEPTED.
 * @param {number} tutorRelationId
 * @param {{ allowManagement?: boolean, privateMode?: boolean }} dto
 */
export const modifyTutorAccess = (tutorRelationId, dto) =>
  api.patch(`/family-members/incoming-requests/${tutorRelationId}/access`, dto);

/** Rechaza una solicitud de tutela. */
export const rejectFamilyRequest = (tutorRelationId) =>
  api.post(`/family-members/incoming-requests/${tutorRelationId}/reject`);

/** Revoca el acceso de un tutor previamente aceptado. */
export const revokeFamilyAccess = (tutorRelationId) =>
  api.post(`/family-members/incoming-requests/${tutorRelationId}/revoke`);

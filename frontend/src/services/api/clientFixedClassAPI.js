/**
 * API cliente: clases fijas (inscripciones y waitlist).
 * Endpoints: /api/client/fixed-classes
 */
import { api } from '../httpClient';

const BASE = '/client/fixed-classes';

/** Clases fijas disponibles para inscribirse en una empresa */
export const getAvailable = (companyId) => api.get(`${BASE}/available/${companyId}`);

/** Inscribirse a una clase fija */
export const enroll = (body) => api.post(`${BASE}/enroll`, body);

/** Mis inscripciones (todas) */
export const getMyEnrollments = () => api.get(`${BASE}/my`);

/** Mis inscripciones en una empresa */
export const getMyEnrollmentsByCompany = (companyId) => api.get(`${BASE}/my/${companyId}`);

/** Cancelar inscripción */
export const cancelEnrollment = (enrollmentId) => api.delete(`${BASE}/my/${enrollmentId}`);

/** Anotarse en waitlist de clase fija */
export const joinWaitlist = (body) => api.post(`${BASE}/waitlist`, body);

/** Mis waitlists de clases fijas */
export const getMyWaitlists = () => api.get(`${BASE}/waitlist`);

/** Salir de waitlist */
export const leaveWaitlist = (waitlistId) => api.delete(`${BASE}/waitlist/${waitlistId}`);

export default {
  getAvailable,
  enroll,
  getMyEnrollments,
  getMyEnrollmentsByCompany,
  cancelEnrollment,
  joinWaitlist,
  getMyWaitlists,
  leaveWaitlist,
};

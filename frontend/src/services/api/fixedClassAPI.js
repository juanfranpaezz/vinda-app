/**
 * API Client para Clases Fijas (Owner).
 * Endpoints: /api/owner/fixed-classes
 */
import { api } from '../httpClient';

const BASE = '/owner/fixed-classes';

/** Conjuntos de horarios con clase fija habilitada (para selector owner). */
export const getScheduleSetsWithFixedClass = () => api.get(`${BASE}/schedule-sets`);

export const getEnrollments = (scheduleSetId) =>
  api.get(`${BASE}/enrollments/${scheduleSetId}`);

export const markEnrollmentPaid = (enrollmentId) =>
  api.patch(`${BASE}/enrollments/${enrollmentId}/mark-paid`);

export const cancelEnrollment = (enrollmentId) =>
  api.delete(`${BASE}/enrollments/${enrollmentId}`);

export const getWaitlist = (scheduleSetId) =>
  api.get(`${BASE}/waitlist/${scheduleSetId}`);

export default {
  getScheduleSetsWithFixedClass,
  getEnrollments,
  markEnrollmentPaid,
  cancelEnrollment,
  getWaitlist,
};

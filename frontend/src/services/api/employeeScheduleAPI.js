import { api } from '../httpClient';

/** Lista todos los profesionales de la empresa con su flag scheduleOnly. */
export const getAssignments = (companyId) =>
  api.get(`/owner/employee-schedules/${companyId}/assignments`);

/** Lista empleados "solo horarios" con sus schedule sets. */
export const getScheduleOnlyEmployees = (companyId) =>
  api.get(`/owner/employee-schedules/${companyId}/employees`);

/** Toggle: marcar/desmarcar profesional como "solo horarios". */
export const toggleScheduleOnly = (companyId, professionalId, scheduleOnly) =>
  api.put(`/owner/employee-schedules/${companyId}/toggle/${professionalId}`, { scheduleOnly });

/** Horarios propios del empleado (vista "Mi semana"). */
export const getMySchedule = (companyId) =>
  api.get(`/employee/my-schedule?companyId=${companyId}`);

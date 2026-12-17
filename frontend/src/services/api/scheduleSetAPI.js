/**
 * API Client para Schedule Sets
 * Maneja todas las operaciones CRUD y funciones especiales de conjuntos de horarios
 */
import { api } from '../httpClient';

/** Build base path with professionalId in the URL path (matches backend @RequestMapping) */
const base = (professionalId) => `/owner/professionals/${professionalId}/schedule-sets`;

// ===== GET =====

/** Obtiene todos los schedule sets activos para un profesional */
export const getScheduleSets = (professionalId, companyId) =>
  api.get(base(professionalId), { params: { companyId } });

/** Obtiene un schedule set específico por ID */
export const getScheduleSetById = (scheduleSetId, professionalId, companyId) =>
  api.get(`${base(professionalId)}/${scheduleSetId}`, { params: { companyId } });

// ===== POST =====

/** Crea un nuevo schedule set */
export const createScheduleSet = (professionalId, companyId, scheduleSetData) =>
  api.post(base(professionalId), scheduleSetData, { params: { companyId } });

/** Duplica un schedule set existente */
export const duplicateScheduleSet = (scheduleSetId, professionalId, companyId, newName) =>
  api.post(`${base(professionalId)}/${scheduleSetId}/duplicate`, { newName }, {
    params: { companyId },
  });

/** Previsualiza la creación de un schedule set (sin guardarlo) */
export const previewScheduleSetCreation = (professionalId, companyId, scheduleSetData) =>
  api.post(`${base(professionalId)}/preview`, scheduleSetData, { params: { companyId } });

/** Previsualiza la eliminación masiva de schedules */
export const previewBulkDelete = (professionalId, companyId, criteria) =>
  api.post(`${base(professionalId)}/bulk-delete/preview`, criteria, { params: { companyId } });

// ===== PUT =====

/** Actualiza un schedule set existente */
export const updateScheduleSet = (scheduleSetId, professionalId, companyId, scheduleSetData) =>
  api.put(`${base(professionalId)}/${scheduleSetId}`, scheduleSetData, { params: { companyId } });

/** Activa un schedule set desactivado */
export const activateScheduleSet = (scheduleSetId, professionalId, companyId) =>
  api.patch(`${base(professionalId)}/${scheduleSetId}/activate`, {}, { params: { companyId } });

/** Desactiva un schedule set (soft delete) */
export const deactivateScheduleSet = (scheduleSetId, professionalId, companyId) =>
  api.patch(`${base(professionalId)}/${scheduleSetId}/deactivate`, {}, { params: { companyId } });

/** Ejecuta eliminación masiva de schedules según criterios */
export const bulkDeleteSchedules = (professionalId, companyId, criteria) =>
  api.post(`${base(professionalId)}/bulk-delete`, criteria, { params: { companyId } });

// ===== DELETE =====

/** Elimina permanentemente un schedule set y todos sus schedules asociados */
export const deleteScheduleSet = (scheduleSetId, professionalId, companyId) =>
  api.delete(`${base(professionalId)}/${scheduleSetId}`, { params: { companyId } });

// ===== UTILIDADES =====

/** Maps day number (1-7) to backend Weekday enum name */
const DAY_NUMBER_TO_ENUM = {
  1: 'MONDAY', 2: 'TUESDAY', 3: 'WEDNESDAY', 4: 'THURSDAY',
  5: 'FRIDAY', 6: 'SATURDAY', 7: 'SUNDAY',
};

/** Formatea datos del formulario para enviar al backend */
export const formatScheduleSetForAPI = (formData) => {
  // Transform dayConfigs: rename dayOfWeek -> weekday, convert int to enum name
  const transformedDayConfigs = (formData.dayConfigs || []).map((dc) => ({
    weekday: DAY_NUMBER_TO_ENUM[dc.dayOfWeek] || DAY_NUMBER_TO_ENUM[dc.weekday] || dc.weekday,
    startTime: dc.startTime,
    endTime: dc.endTime,
  }));

  const payload = {
    name: formData.name,
    description: formData.description || '',
    validFrom: formData.validFrom,
    validUntil: formData.validUntil || null,
    recurrenceType: formData.recurrenceType || 'WEEKLY',
    daysOfWeek: formData.daysOfWeek || [],
    interval: formData.interval || null,
    slotDurationMinutes: parseInt(formData.slotDurationMinutes),
    breakBetweenSlotsMinutes: parseInt(formData.breakBetweenSlotsMinutes) || 0,
    lunchBreakStart: formData.lunchBreakStart || null,
    lunchBreakEnd: formData.lunchBreakEnd || null,
    dayConfigs: transformedDayConfigs,
    allowNormalBooking: formData.allowNormalBooking !== false,
    allowMembership: !!formData.allowMembership,
    allowFixedClass: !!formData.allowFixedClass,
  };
  if (formData.allowFixedClass) {
    payload.fixedClassMonthlyPrice = formData.fixedClassMonthlyPrice !== '' && formData.fixedClassMonthlyPrice != null
      ? parseFloat(formData.fixedClassMonthlyPrice) : null;
    payload.fixedClassCurrency = formData.fixedClassCurrency || 'ARS';
    payload.fixedClassPeriodStartMode = formData.fixedClassPeriodStartMode || 'FROM_ENROLLMENT_DATE';
    payload.fixedClassProratedLateJoin = !!formData.fixedClassProratedLateJoin;
    payload.fixedClassGracePeriodDays = formData.fixedClassGracePeriodDays !== '' && formData.fixedClassGracePeriodDays != null
      ? parseInt(formData.fixedClassGracePeriodDays, 10) : null;
    payload.fixedClassTrialEnabled = !!formData.fixedClassTrialEnabled;
    payload.fixedClassMaxCapacity = parseInt(formData.fixedClassMaxCapacity, 10) || 1;
  }
  return payload;
};

export default {
  getScheduleSets,
  getScheduleSetById,
  createScheduleSet,
  updateScheduleSet,
  duplicateScheduleSet,
  activateScheduleSet,
  deactivateScheduleSet,
  deleteScheduleSet,
  previewScheduleSetCreation,
  previewBulkDelete,
  bulkDeleteSchedules,
  formatScheduleSetForAPI,
};

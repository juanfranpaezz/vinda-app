import { api } from '../httpClient';

/**
 * API para el dashboard de visibilidad de recordatorios enviados.
 * Solo lectura — el owner ve qué se mandó, no tiene que hacer nada.
 */
export const reminderSentAPI = {
  /**
   * Lista los recordatorios enviados para una empresa en una fecha.
   *
   * @param {number} companyId - ID de la empresa
   * @param {string|null} date - Fecha ISO (yyyy-MM-dd), default hoy
   * @returns {Promise<{ date: string, totalSent: number, items: ReminderSentItem[] }>}
   */
  getRemindersSent: (companyId, date = null) => {
    const params = date ? { date } : {};
    return api.get(`/owner/companies/${companyId}/reminders/sent`, { params });
  },
};

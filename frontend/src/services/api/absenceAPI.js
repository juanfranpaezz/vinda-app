import { httpClient } from '../httpClient';

export const absenceAPI = {
  /** Solicitar una ausencia (estado REQUESTED; requiere aprobación del owner). */
  requestAbsence: (data) => httpClient.post('/professional/absences', data),

  /** Obtener detalle de una ausencia propia */
  getAbsence: (id) => httpClient.get(`/professional/absences/${id}`),

  /** Cancelar una ausencia propia (solo REQUESTED o APPROVED) */
  cancelAbsence: (id) => httpClient.delete(`/professional/absences/${id}`),

  /** Listar mis ausencias (todas las empresas) */
  listAbsences: () => httpClient.get('/professional/absences'),
};

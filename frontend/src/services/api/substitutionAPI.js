/**
 * API Client para Suplencia de profesionales (Owner).
 * Endpoints: /api/owner/substitutions
 */
import { api } from '../httpClient';

const BASE = '/owner/substitutions';

export const getSubstitutions = () => api.get(BASE);

export const createSubstitution = (data) => api.post(BASE, data);

export const cancelSubstitution = (id) => api.delete(`${BASE}/${id}`);

export default {
  getSubstitutions,
  createSubstitution,
  cancelSubstitution,
};

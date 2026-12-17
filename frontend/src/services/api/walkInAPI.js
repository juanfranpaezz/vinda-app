import { api } from '../httpClient';

export const searchWalkInClients = (query) =>
  api.get('/owner/walk-in/clients', { params: { q: query } });

export const listWalkInClients = () =>
  api.get('/owner/walk-in/clients');

export const getWalkInClient = (id) =>
  api.get(`/owner/walk-in/clients/${id}`);

export const createWalkInClient = (data) =>
  api.post('/owner/walk-in/clients', data);

export const updateWalkInClient = (id, data) =>
  api.put(`/owner/walk-in/clients/${id}`, data);

export const bookWalkIn = (data) =>
  api.post('/owner/walk-in/book', data);

export const bookDynamicWalkIn = (data) =>
  api.post('/owner/walk-in/book-dynamic', data);

export const getWalkInMatches = () =>
  api.get('/client/walk-in-matches');

export const linkWalkIns = (data) =>
  api.post('/client/walk-in-link', data);

/**
 * Coordinacion Buscar hueco (Fase C).
 * Backend: /api/coordination y calendario amigo en /api/friends
 */
import { api } from '../httpClient';

export const createCoordinationSession = (body) => api.post('/coordination/sessions', body);

export const listCoordinationSessions = (status) =>
  api.get('/coordination/sessions', { params: status ? { status } : {} });

export const getCoordinationSession = (sessionId, includeMyGhosts = false) =>
  api.get(`/coordination/sessions/${sessionId}`, {
    params: { includeMyGhosts },
  });

export const joinCoordinationSession = (sessionId) =>
  api.post(`/coordination/sessions/${sessionId}/join`);

export const declineCoordinationSession = (sessionId) =>
  api.post(`/coordination/sessions/${sessionId}/decline`);

export const cancelCoordinationSession = (sessionId) =>
  api.delete(`/coordination/sessions/${sessionId}`);

export const addGhostBlock = (sessionId, body) =>
  api.post(`/coordination/sessions/${sessionId}/ghost-blocks`, body);

export const listGhostBlocks = (sessionId) =>
  api.get(`/coordination/sessions/${sessionId}/ghost-blocks`);

export const removeGhostBlock = (sessionId, blockId) =>
  api.delete(`/coordination/sessions/${sessionId}/ghost-blocks/${blockId}`);

export const getCoordinationOverlay = (sessionId) =>
  api.get(`/coordination/sessions/${sessionId}/overlay`);

export const createProposal = (sessionId, body) =>
  api.post(`/coordination/sessions/${sessionId}/proposals`, body);

export const listProposals = (sessionId) =>
  api.get(`/coordination/sessions/${sessionId}/proposals`);

export const respondToProposal = (proposalId, body) =>
  api.post(`/coordination/proposals/${proposalId}/respond`, body);

export const getFriendCalendarSlots = (friendshipId, startDate, endDate) =>
  api.get(`/friends/${friendshipId}/calendar`, {
    params: { startDate, endDate },
  });

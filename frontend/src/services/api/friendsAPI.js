/**
 * API amigos (Fase B). Base: /api/friends
 * @module friendsAPI
 */
import { api } from '../httpClient';

export const getFriends = () => api.get('/friends');

export const getIncomingFriendRequests = () => api.get('/friends/requests/incoming');

export const getOutgoingFriendRequests = () => api.get('/friends/requests/outgoing');

export const getPendingFriendRequestsCount = () => api.get('/friends/requests/count');

export const sendFriendRequest = (data) => api.post('/friends/request', data);

export const acceptFriendRequest = (friendshipId, data = {}) =>
  api.post(`/friends/requests/${friendshipId}/accept`, data);

export const rejectFriendRequest = (friendshipId) =>
  api.post(`/friends/requests/${friendshipId}/reject`);

export const removeFriendship = (friendshipId) => api.delete(`/friends/${friendshipId}`);

export const blockFriend = (friendshipId) => api.post(`/friends/${friendshipId}/block`);

export const updateFriendPrivacy = (friendshipId, data) =>
  api.patch(`/friends/${friendshipId}/privacy`, data);

export const searchFriendUsers = (q) =>
  api.get('/friends/search', { params: { q } });

export const generateFriendInviteLink = () => api.post('/friends/invite-link');

export const resolveFriendInviteToken = (token) =>
  api.get(`/friends/invite/${encodeURIComponent(token)}`);

export const acceptFriendInviteToken = (token) =>
  api.post(`/friends/invite/${encodeURIComponent(token)}/accept`);

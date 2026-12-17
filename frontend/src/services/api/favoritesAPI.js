/**
 * Favorites API — migrated from utils/api.js.
 * Uses httpClient.js for auth, token refresh, and error normalization.
 */
import { api } from '../httpClient';

export const favoritesAPI = {
  /**
   * Obtiene todos los favoritos del usuario autenticado.
   */
  getFavorites: () =>
    api.get('/client/favorites'),

  /**
   * Agrega una entidad como favorita.
   * @param {'PROFESSIONAL'|'BRANCH'|'COMPANY'} entityType
   * @param {number} entityId
   */
  addFavorite: (entityType, entityId) =>
    api.post('/client/favorites', { entityType, entityId }),

  /**
   * Elimina una entidad de los favoritos.
   * @param {'PROFESSIONAL'|'BRANCH'|'COMPANY'} entityType
   * @param {number} entityId
   */
  removeFavorite: (entityType, entityId) =>
    api.delete(`/client/favorites/${entityType}/${entityId}`),

  /**
   * Verifica si una entidad es favorita del usuario.
   * @param {'PROFESSIONAL'|'BRANCH'|'COMPANY'} entityType
   * @param {number} entityId
   */
  isFavorite: (entityType, entityId) =>
    api.get('/client/favorites/check', { params: { entityType, entityId } }),
};

export default favoritesAPI;

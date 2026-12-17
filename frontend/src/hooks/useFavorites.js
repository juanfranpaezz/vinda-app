import { useState, useEffect, useCallback } from 'react';
import { favoritesAPI } from '../services/api/favoritesAPI';
import { useAuth } from '../state/AuthContext';
import logger from '../utils/logger';

/**
 * Hook para gestionar los favoritos del usuario.
 * Solo funciona para usuarios autenticados.
 * 
 * @returns {{
 *   favorites: Array<{id, entityType, entityId, createdAt}>,
 *   loading: boolean,
 *   isFavorite: (entityType: string, entityId: number) => boolean,
 *   toggleFavorite: (entityType: string, entityId: number) => Promise<void>,
 * }}
 */
const useFavorites = () => {
  const { isAuthenticated } = useAuth();
  const [favorites, setFavorites] = useState([]);
  const [loading, setLoading] = useState(false);

  // Cargar favoritos al montar si está autenticado
  useEffect(() => {
    if (!isAuthenticated) {
      setFavorites([]);
      return;
    }
    let cancelled = false;
    setLoading(true);
    favoritesAPI.getFavorites()
      .then((data) => {
        if (!cancelled) setFavorites(Array.isArray(data) ? data : []);
      })
      .catch((err) => {
        logger.error('[useFavorites] Error loading favorites', err);
        if (!cancelled) setFavorites([]);
      })
      .finally(() => {
        if (!cancelled) setLoading(false);
      });
    return () => { cancelled = true; };
  }, [isAuthenticated]);

  /**
   * Devuelve true si la entidad está marcada como favorita.
   */
  const isFavorite = useCallback((entityType, entityId) => {
    return favorites.some(
      (f) => f.entityType === entityType && Number(f.entityId) === Number(entityId)
    );
  }, [favorites]);

  /**
   * Alterna el estado de favorito de una entidad.
   * Actualiza el estado local optimísticamente.
   */
  const toggleFavorite = useCallback(async (entityType, entityId) => {
    if (!isAuthenticated) return;

    const alreadyFavorite = favorites.some(
      (f) => f.entityType === entityType && Number(f.entityId) === Number(entityId)
    );

    if (alreadyFavorite) {
      // Optimistic remove
      setFavorites((prev) =>
        prev.filter(
          (f) => !(f.entityType === entityType && Number(f.entityId) === Number(entityId))
        )
      );
      try {
        await favoritesAPI.removeFavorite(entityType, entityId);
      } catch (err) {
        logger.error('[useFavorites] Error removing favorite', err);
        // Revert on error: reload from server
        favoritesAPI.getFavorites()
          .then((data) => setFavorites(Array.isArray(data) ? data : []))
          .catch(() => {});
      }
    } else {
      // Optimistic add
      const tempFav = { id: `temp-${Date.now()}`, entityType, entityId: Number(entityId), createdAt: new Date().toISOString() };
      setFavorites((prev) => [tempFav, ...prev]);
      try {
        const saved = await favoritesAPI.addFavorite(entityType, entityId);
        // Replace temp with real
        setFavorites((prev) =>
          prev.map((f) => (f.id === tempFav.id ? saved : f))
        );
      } catch (err) {
        logger.error('[useFavorites] Error adding favorite', err);
        // Revert on error
        setFavorites((prev) => prev.filter((f) => f.id !== tempFav.id));
      }
    }
  }, [favorites, isAuthenticated]);

  return { favorites, loading, isFavorite, toggleFavorite };
};

export default useFavorites;


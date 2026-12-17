package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.favorite.UserFavoriteDTO;
import com.vinda.vinda.model.enums.FavoriteEntityType;

import java.util.List;

/**
 * Servicio para gestionar los favoritos del usuario.
 * Cualquier usuario autenticado puede marcar favoritos,
 * independientemente de su rol (cliente, profesional, owner, etc.).
 */
public interface UserFavoriteService {

    /**
     * Retorna todos los favoritos del usuario autenticado.
     */
    List<UserFavoriteDTO> getFavorites(Long userAccountId);

    /**
     * Agrega una entidad como favorita para el usuario.
     * Si ya existe, no duplica (idempotente).
     */
    UserFavoriteDTO addFavorite(Long userAccountId, FavoriteEntityType entityType, Long entityId);

    /**
     * Elimina una entidad de los favoritos del usuario.
     * Si no existe, no lanza error (idempotente).
     */
    void removeFavorite(Long userAccountId, FavoriteEntityType entityType, Long entityId);

    /**
     * Verifica si una entidad es favorita del usuario.
     */
    boolean isFavorite(Long userAccountId, FavoriteEntityType entityType, Long entityId);
}


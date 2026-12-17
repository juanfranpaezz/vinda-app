package com.vinda.vinda.service;

import com.vinda.vinda.model.dto.company.FeedUpdateDTO;

import java.util.List;

/**
 * Feed agregado de novedades para el cliente (Fase 7B).
 * Devuelve las novedades publicadas de las empresas que el usuario tiene en favoritos.
 */
public interface ClientFeedService {

    /**
     * Novedades de todas las empresas favoritas del usuario, ordenadas por fecha de publicación (más reciente primero).
     */
    List<FeedUpdateDTO> getUpdatesFeed(Long userAccountId);
}

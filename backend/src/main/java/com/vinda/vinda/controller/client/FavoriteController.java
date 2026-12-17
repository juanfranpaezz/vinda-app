package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.favorite.UserFavoriteDTO;
import com.vinda.vinda.model.dto.favorite.UserFavoriteRequestDTO;
import com.vinda.vinda.model.enums.FavoriteEntityType;
import com.vinda.vinda.service.UserFavoriteService;
import com.vinda.vinda.utils.SecurityUtils;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.*;

import java.util.List;

/**
 * Controlador para gestión de favoritos del usuario.
 * Disponible para cualquier usuario autenticado.
 *
 * Endpoints:
 *   GET    /api/client/favorites                           → listar favoritos
 *   POST   /api/client/favorites                           → agregar favorito
 *   DELETE /api/client/favorites/{entityType}/{entityId}   → eliminar favorito
 *   GET    /api/client/favorites/check                     → verificar si es favorito
 */
@Slf4j
@RestController
@RequestMapping("/api/client/favorites")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class FavoriteController {

    private final UserFavoriteService userFavoriteService;
    private final SecurityUtils securityUtils;

    @GetMapping
    public ResponseEntity<List<UserFavoriteDTO>> getFavorites() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        List<UserFavoriteDTO> favorites = userFavoriteService.getFavorites(userId);
        return ResponseEntity.ok(favorites);
    }

    @PostMapping
    public ResponseEntity<UserFavoriteDTO> addFavorite(@Valid @RequestBody UserFavoriteRequestDTO request) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        UserFavoriteDTO result = userFavoriteService.addFavorite(userId, request.getEntityType(), request.getEntityId());
        return ResponseEntity.status(HttpStatus.CREATED).body(result);
    }

    @DeleteMapping("/{entityType}/{entityId}")
    public ResponseEntity<Void> removeFavorite(
            @PathVariable FavoriteEntityType entityType,
            @PathVariable Long entityId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        userFavoriteService.removeFavorite(userId, entityType, entityId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/check")
    public ResponseEntity<Boolean> isFavorite(
            @RequestParam FavoriteEntityType entityType,
            @RequestParam Long entityId) {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        boolean result = userFavoriteService.isFavorite(userId, entityType, entityId);
        return ResponseEntity.ok(result);
    }
}


package com.vinda.vinda.model.dto.favorite;

import com.vinda.vinda.model.enums.FavoriteEntityType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO de respuesta para un favorito del usuario.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class UserFavoriteDTO {
    private Long id;
    private FavoriteEntityType entityType;
    private Long entityId;
    private LocalDateTime createdAt;
}


package com.vinda.vinda.model.dto.favorite;

import com.vinda.vinda.model.enums.FavoriteEntityType;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO de request para agregar un favorito.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class UserFavoriteRequestDTO {

    @NotNull(message = "El tipo de entidad es obligatorio")
    private FavoriteEntityType entityType;

    @NotNull(message = "El ID de la entidad es obligatorio")
    private Long entityId;
}


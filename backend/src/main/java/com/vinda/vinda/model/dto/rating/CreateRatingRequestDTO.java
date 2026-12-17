package com.vinda.vinda.model.dto.rating;

import com.vinda.vinda.model.enums.RatingSource;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Payload para crear una calificación de turno completado.
 * Al menos una de las tres dimensiones debe tener valor.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CreateRatingRequestDTO {

    @NotNull
    private Long appointmentId;

    @Min(1) @Max(5)
    private Integer professionalRating;

    @Min(1) @Max(5)
    private Integer branchRating;

    @Min(1) @Max(5)
    private Integer serviceRating;

    @Size(max = 1000)
    private String comment;

    /** Reseña extendida (opcional, para mostrar en Google o guardado interno). */
    @Size(max = 2000)
    private String reviewText;

    /** Origen de la calificación (IN_APP_MODAL, MANUAL, PUSH_PROMPTED). Nullable = MANUAL por defecto. */
    private RatingSource source;
}

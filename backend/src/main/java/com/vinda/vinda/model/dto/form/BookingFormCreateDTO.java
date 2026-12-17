package com.vinda.vinda.model.dto.form;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.*;

/**
 * DTO para crear o actualizar un BookingForm (LF-8 2026-04-28).
 * Usado por el owner en el editor de formularios.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingFormCreateDTO {

    @NotBlank(message = "El nombre del formulario no puede estar vacío")
    @Size(min = 1, max = 255, message = "El nombre no puede superar los 255 caracteres")
    private String name;

    /**
     * Schema JSON del formulario (draft-07).
     * Validado server-side con networknt json-schema-validator.
     * Null permitido si isEnabled=false.
     */
    private String schemaJson;

    /**
     * Si el formulario está activo.
     * Validado: no se puede activar sin schemaJson.
     */
    private Boolean isEnabled;

    /**
     * Si omitir el formulario para clientes recurrentes.
     * Default true (configurable per-business, no hardcoded).
     */
    private Boolean skipIfHasHistory;
}

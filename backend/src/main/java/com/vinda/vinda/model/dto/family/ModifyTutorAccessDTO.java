package com.vinda.vinda.model.dto.family;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para modificar el nivel de acceso de un tutor en un vínculo ya ACCEPTED.
 *
 * El familiar (linked user) puede cambiar los permisos de un tutor en cualquier momento
 * sin necesidad de revocar y volver a aceptar el vínculo.
 *
 * Solo se actualizan los campos que no sean null.
 *
 * @author VINDA Team
 * @since 2026-02-20 (V1.0 - #8 Hijos/Familiares - Fase 3 extensión)
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
public class ModifyTutorAccessDTO {

    /**
     * Nuevo valor para isDependent.
     * null → no cambiar.
     * true  → permitir gestión completa.
     * false → solo lectura (o privado si privateMode también es true).
     */
    private Boolean allowManagement;

    /**
     * Nuevo valor para isPrivate.
     * null → no cambiar.
     * true  → activar modo privado (fuerza allowManagement = false).
     * false → desactivar modo privado.
     */
    private Boolean privateMode;
}


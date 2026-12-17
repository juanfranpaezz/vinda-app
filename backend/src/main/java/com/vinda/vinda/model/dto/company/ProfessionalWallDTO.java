package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

/**
 * Representación pública de un profesional para el muro de empresa.
 * Solo expone información que el profesional consiente mostrar públicamente.
 * - Nombre: solo primer nombre (privacidad)
 * - Sin teléfono, email ni datos personales
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ProfessionalWallDTO {
    private Long id;

    /** Primer nombre (o nombre completo si el profesional lo configuró). */
    private String displayName;

    /** Extracto de bio: máximo 120 caracteres. */
    private String bioSnippet;

    /** URL de avatar (null si no configurado — el frontend muestra iniciales). */
    private String avatarUrl;

    /** Nombres de los servicios que este profesional brinda en la empresa. */
    private List<String> serviceNames;
}

package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * FAQ generada por VINDA según la configuración de la empresa (preset).
 * Incluye estado de visibilidad para el panel del owner.
 */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PresetFAQDTO {
    private String presetKey;
    private String question;
    private String answer;
    private boolean hidden;
    private long viewCount;
}

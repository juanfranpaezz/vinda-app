package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/** Preset FAQ visible en el perfil público (sin flag hidden). */
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class PresetFAQPublicDTO {
    private String presetKey;
    private String question;
    private String answer;
    private long viewCount;
}

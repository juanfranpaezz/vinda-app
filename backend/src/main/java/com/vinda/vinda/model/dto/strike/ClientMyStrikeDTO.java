package com.vinda.vinda.model.dto.strike;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;

/**
 * DTO para que el cliente vea sus propias penalizaciones por empresa (Fase 4B).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientMyStrikeDTO {

    private Long companyId;
    private String companyName;
    /** Cantidad actual de strikes en esta empresa. */
    private int strikeCount;
    /** Límite de strikes de la política (ej. 3). */
    private int maxStrikes;
    /** Fecha en que se resetean los strikes (null si la empresa no tiene reseteo automático). */
    private LocalDate resetAt;
}

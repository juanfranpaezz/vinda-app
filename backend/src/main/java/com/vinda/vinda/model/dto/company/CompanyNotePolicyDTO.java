package com.vinda.vinda.model.dto.company;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Política de visibilidad de notas de la empresa.
 * Devuelta en el contexto del profesional para que siempre sepa
 * si el dueño puede leer sus notas.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CompanyNotePolicyDTO {
    private Long companyId;
    /** true = el dueño puede leer el contenido de las notas. */
    private boolean ownerCanReadNotes;
    /** Mensaje en español para mostrar al profesional como badge. */
    private String visibilityLabel;
}

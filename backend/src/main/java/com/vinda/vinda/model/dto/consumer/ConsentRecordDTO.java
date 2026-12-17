package com.vinda.vinda.model.dto.consumer;

import com.vinda.vinda.model.enums.ConsentAction;
import com.vinda.vinda.model.enums.ConsentChannel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * DTO para exponer un ConsentRecord al consumer (audit trail — endpoint C.3.b).
 *
 * Ley 25.326 Art. 14: el consumidor tiene derecho a acceder a su historial de consentimiento.
 * Este DTO espeja los campos relevantes de la entity ConsentRecord (sin los FKs internos).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ConsentRecordDTO {

    private Long id;

    /**
     * Tipo de acción: GRANT | REVOKE | UPDATE.
     */
    private ConsentAction action;

    /**
     * Tipo de permiso afectado.
     */
    private String permissionType;

    /**
     * Valor anterior del permiso (null para primer GRANT).
     */
    private Boolean oldValue;

    /**
     * Valor nuevo del permiso.
     */
    private Boolean newValue;

    /**
     * Canal a través del cual se registró el consentimiento.
     */
    private ConsentChannel channel;

    /**
     * Versión de Privacy Policy vigente al momento del consentimiento.
     */
    private String consentVersion;

    /**
     * Timestamp del evento (UTC — MF-5 fix applied in entity @PrePersist).
     */
    private LocalDateTime recordedAt;

    /**
     * ID del usuario que registró el evento (null = SYSTEM).
     */
    private Long recordedByUserId;
}

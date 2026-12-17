package com.vinda.vinda.mapper;

import com.vinda.vinda.model.dto.consumer.ConsentRecordDTO;
import com.vinda.vinda.model.entity.ConsentRecord;
import org.springframework.stereotype.Component;

/**
 * Mapper para convertir ConsentRecord entity a ConsentRecordDTO.
 *
 * ConsentRecord es @Immutable — nunca se modifica después de creación.
 * Este mapper solo va en dirección entity -> DTO (no hay DTO -> entity para updates).
 */
@Component
public class ConsentRecordMapper {

    /**
     * Convierte ConsentRecord entity a ConsentRecordDTO.
     * Usado en endpoint C.3.b (GET /api/consumer/links/{linkId}/consents).
     *
     * @param record entity (no null)
     * @return DTO para exposición al consumer (audit trail)
     */
    public ConsentRecordDTO toConsentRecordDTO(ConsentRecord record) {
        if (record == null) {
            return null;
        }

        return ConsentRecordDTO.builder()
                .id(record.getId())
                .action(record.getAction())
                .permissionType(record.getPermissionType())
                .oldValue(record.getOldValue())
                .newValue(record.getNewValue())
                .channel(record.getChannel())
                .consentVersion(record.getConsentVersion())
                .recordedAt(record.getRecordedAt())
                .recordedByUserId(record.getRecordedByUserId())
                .build();
    }
}

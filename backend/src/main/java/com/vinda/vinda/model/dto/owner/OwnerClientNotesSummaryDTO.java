package com.vinda.vinda.model.dto.owner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Resumen de notas de un cliente para la vista del owner.
 * El contenido de las notas solo se incluye si ownerCanReadNotes=true en la empresa.
 * Si ownerCanReadNotes=false: content=null en cada nota, solo se expone el conteo.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OwnerClientNotesSummaryDTO {
    private Long clientId;
    private String clientName;
    private int totalNotesCount;
    /** Solo poblado si ownerCanReadNotes=true. Null en caso contrario. */
    private List<NoteItem> notes;

    @Data
    @Builder
    @NoArgsConstructor
    @AllArgsConstructor
    public static class NoteItem {
        private Long noteId;
        private String professionalName;
        /** Solo poblado si ownerCanReadNotes=true. */
        private String content;
        private LocalDateTime createdAt;
        private String noteType;
    }
}

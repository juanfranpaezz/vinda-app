package com.vinda.vinda.model.dto.professional;

import com.vinda.vinda.model.enums.NoteType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientNoteDTO {
    private Long id;
    private Long clientId;
    private String clientName;
    private Long appointmentId;
    private String content;
    /** STICKY o SESSION */
    private NoteType noteType;
    private boolean confidential;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

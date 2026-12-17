package com.vinda.vinda.model.dto.professional;

import com.vinda.vinda.model.enums.NoteType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateClientNoteDTO {
    @NotNull
    private Long clientId;

    private Long appointmentId;

    @NotBlank
    @Size(max = 5000)
    private String content;

    /**
     * Tipo de nota a crear.
     * Si null, el backend infiere: SESSION si hay appointmentId, STICKY si no lo hay.
     */
    private NoteType noteType;
}

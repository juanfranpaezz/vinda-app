package com.vinda.vinda.model.dto.professional;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ClientListItemDTO {
    private Long clientId;
    private String fullName;
    private String email;
    private String phone;
    private LocalDateTime nextAppointmentDate;
    private String internalNotes;
}

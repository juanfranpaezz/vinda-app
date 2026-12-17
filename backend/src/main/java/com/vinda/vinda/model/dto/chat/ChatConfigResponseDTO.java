package com.vinda.vinda.model.dto.chat;

import lombok.*;

import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ChatConfigResponseDTO {

    private Long id;
    private Long companyId;
    private boolean chatEnabled;
    private boolean professionalChatAccess;
    private boolean anonymousMode;
    private boolean businessHoursOnly;
    private LocalTime businessHoursStart;
    private LocalTime businessHoursEnd;
}

package com.vinda.vinda.model.dto.chat;

import lombok.*;

import java.time.LocalTime;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class UpdateChatConfigRequestDTO {

    private Boolean chatEnabled;
    private Boolean professionalChatAccess;
    private Boolean anonymousMode;
    private Boolean businessHoursOnly;
    private LocalTime businessHoursStart;
    private LocalTime businessHoursEnd;
}

package com.vinda.vinda.model.dto.friend;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FriendInviteLinkDTO {
    private String token;
    private String url;
    private LocalDateTime expiresAt;
}

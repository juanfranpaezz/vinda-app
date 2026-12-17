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
public class FriendRequestResponseDTO {
    private Long friendshipId;
    private Long otherUserId;
    private String otherUserName;
    private String otherUserEmail;
    private String direction;
    private LocalDateTime createdAt;
}

package com.vinda.vinda.model.dto.friend;

import com.vinda.vinda.model.enums.FriendshipPrivacyLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FriendResponseDTO {
    private Long friendshipId;
    private Long friendUserId;
    private String friendName;
    private String friendEmail;
    private String friendAvatarUrl;
    private FriendshipPrivacyLevel myPrivacyLevel;
    private FriendshipPrivacyLevel theirPrivacyLevel;
    private LocalDateTime acceptedAt;
}

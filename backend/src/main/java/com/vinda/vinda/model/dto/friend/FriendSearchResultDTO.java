package com.vinda.vinda.model.dto.friend;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FriendSearchResultDTO {
    private Long userId;
    private String fullName;
    private String avatarUrl;
    private Boolean isFriend;
    private Boolean hasPendingRequest;
}

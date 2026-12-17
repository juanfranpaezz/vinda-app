package com.vinda.vinda.model.dto.friend;

import com.vinda.vinda.model.enums.FriendshipPrivacyLevel;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AcceptFriendRequestDTO {
    private FriendshipPrivacyLevel privacyLevel;
}

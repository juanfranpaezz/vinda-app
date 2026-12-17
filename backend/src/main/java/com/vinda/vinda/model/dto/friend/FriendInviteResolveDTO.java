package com.vinda.vinda.model.dto.friend;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class FriendInviteResolveDTO {
    private String creatorName;
    private Long creatorId;
    private Boolean valid;
    private String reason;
}

package com.vinda.vinda.model.dto.coordination;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ProposalVoteViewDTO {
    private Long userId;
    private String userName;
    private String response;
}

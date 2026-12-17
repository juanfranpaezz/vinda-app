package com.vinda.vinda.model.dto.walkin;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class WalkInLinkRequestDTO {
    private List<Long> linkWalkInClientIds;
    private List<Long> declineWalkInClientIds;
}

package com.vinda.vinda.model.dto.rating;

import lombok.Data;

/**
 * Request para flaggear/desflaggear un review (Admin).
 */
@Data
public class FlagReviewRequestDTO {

    private boolean flagged;
    private String flagReason;
}

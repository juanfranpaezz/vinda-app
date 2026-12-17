package com.vinda.vinda.model.dto.rating;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * Vista de review para el panel de administración cross-tenant.
 * Solo accesible por rol ADMINISTRATOR.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class AdminReviewDTO {

    private Long id;
    private Long appointmentId;

    private Integer professionalRating;
    private Integer branchRating;
    private Integer serviceRating;
    private String comment;
    private String reviewText;

    private boolean verified;
    private boolean flagged;
    private String flagReason;

    /** Nombre anonimizado del cliente. */
    private String clientDisplayName;

    private String professionalName;
    private String branchName;
    private String serviceName;
    private String companyName;
    private Long companyId;

    private LocalDateTime createdAt;
}

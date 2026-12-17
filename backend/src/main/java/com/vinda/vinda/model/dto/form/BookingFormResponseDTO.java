package com.vinda.vinda.model.dto.form;

import lombok.*;

import java.time.LocalDateTime;

/**
 * DTO de respuesta de un BookingForm (LF-8 2026-04-28).
 * Devuelto por el owner CRUD y por el endpoint público de booking.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class BookingFormResponseDTO {

    private Long id;
    private Long companyId;
    private String name;
    private String schemaJson;
    private Boolean isEnabled;
    private Boolean skipIfHasHistory;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}

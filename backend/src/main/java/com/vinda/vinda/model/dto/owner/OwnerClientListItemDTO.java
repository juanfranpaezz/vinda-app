package com.vinda.vinda.model.dto.owner;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * DTO representing a client who has booked at least one appointment with the company.
 * Used in the owner's "Mis Clientes" list.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class OwnerClientListItemDTO {

    private Long clientId;
    private String fullName;
    private String email;
    private String phone;
    private long totalAppointments;
    private LocalDate lastVisitDate;
    private LocalDateTime firstVisitAt;
}

package com.vinda.vinda.model.dto.walkin;

import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDate;
import java.time.LocalTime;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class WalkInDynamicBookingRequestDTO {
    private Long walkInClientId;
    private WalkInClientCreateDTO newWalkInClient;
    private Long serviceId;
    private Long branchId;
    private Long professionalId;
    private LocalDate date;
    private LocalTime time;
    private String notes;
    private Boolean sendEmailConfirmation;
}

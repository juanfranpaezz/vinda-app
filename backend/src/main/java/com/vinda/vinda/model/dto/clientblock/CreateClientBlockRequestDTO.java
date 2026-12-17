package com.vinda.vinda.model.dto.clientblock;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateClientBlockRequestDTO {
    @NotNull
    private Long clientId;
    private String reason; // "MANUAL" | "STRIKES" (default MANUAL)
}

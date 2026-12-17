package com.vinda.vinda.model.dto.clientblock;

import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class UnblockRequestDTO {
    @Size(max = 2000)
    private String message;
}

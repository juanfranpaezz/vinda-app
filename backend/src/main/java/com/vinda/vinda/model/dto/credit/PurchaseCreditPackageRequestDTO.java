package com.vinda.vinda.model.dto.credit;

import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class PurchaseCreditPackageRequestDTO {

    @NotNull(message = "El ID del paquete es obligatorio")
    private Long creditPackageId;

    private Boolean autoRenew;
}

package com.vinda.vinda.model.dto.credit;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class CreditPackageServiceItemDTO {

    private Long id;

    @NotNull(message = "El servicio es obligatorio")
    private Long serviceId;

    private String serviceName;

    @NotNull(message = "El costo en créditos es obligatorio")
    @Min(value = 1, message = "El costo mínimo es 1 crédito")
    private Integer creditCost;
}

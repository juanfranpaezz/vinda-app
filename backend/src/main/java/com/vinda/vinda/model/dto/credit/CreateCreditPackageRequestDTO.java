package com.vinda.vinda.model.dto.credit;

import jakarta.validation.Valid;
import jakarta.validation.constraints.*;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.math.BigDecimal;
import java.util.List;

@Data
@NoArgsConstructor
@AllArgsConstructor
public class CreateCreditPackageRequestDTO {

    @NotBlank(message = "El nombre es obligatorio")
    @Size(max = 100, message = "El nombre no puede superar 100 caracteres")
    private String name;

    @Size(max = 2000, message = "La descripción no puede superar 2000 caracteres")
    private String description;

    @NotNull(message = "La cantidad de créditos es obligatoria")
    @Min(value = 1, message = "Mínimo 1 crédito")
    private Integer totalCredits;

    @NotNull(message = "El precio es obligatorio")
    @DecimalMin(value = "0.00", message = "El precio no puede ser negativo")
    private BigDecimal price;

    @Size(max = 3)
    private String currency;

    @NotNull(message = "Los días de vigencia son obligatorios")
    @Min(value = 1, message = "Mínimo 1 día de vigencia")
    private Integer validityDays;

    @NotEmpty(message = "Debe incluir al menos un servicio cubierto")
    @Valid
    private List<CreditPackageServiceItemDTO> coveredServices;
}

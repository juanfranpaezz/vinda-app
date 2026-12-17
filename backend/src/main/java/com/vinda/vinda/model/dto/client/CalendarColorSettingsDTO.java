package com.vinda.vinda.model.dto.client;

import jakarta.validation.constraints.Pattern;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Preferencias de color del calendario del cliente (PO §26).
 * Valores hex; null en PUT = no modificar ese campo (merge parcial no soportado en PUT:
 * el cliente envía el objeto completo tras editar en UI).
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class CalendarColorSettingsDTO {

    /**
     * Si true, turno / clase fija / membresía usan el mismo color ({@link #appointment}).
     */
    private Boolean unifyBusiness;

    @Pattern(regexp = "^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$", message = "Color inválido (usá formato #RGB o #RRGGBB)")
    private String appointment;

    @Pattern(regexp = "^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$", message = "Color inválido (usá formato #RGB o #RRGGBB)")
    private String fixedClass;

    @Pattern(regexp = "^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$", message = "Color inválido (usá formato #RGB o #RRGGBB)")
    private String membership;

    @Pattern(regexp = "^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$", message = "Color inválido (usá formato #RGB o #RRGGBB)")
    private String personalFixed;

    @Pattern(regexp = "^#([0-9A-Fa-f]{3}|[0-9A-Fa-f]{6})$", message = "Color inválido (usá formato #RGB o #RRGGBB)")
    private String personalFlexible;
}

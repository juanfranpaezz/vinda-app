package com.vinda.vinda.model.dto.company.settings;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request para enviar un OTP de 6 dígitos al WhatsApp del coordinador.
 *
 * userId obligatorio (debe ser OWNER o SUPERVISOR activo de la empresa — service valida).
 * phoneOverride opcional: si se manda, se usa ese número (en lugar del User.phone).
 * Útil cuando el coordinador tiene un WhatsApp distinto al teléfono personal de su cuenta.
 *
 * @param userId        UserAccount.id del candidato seleccionado en el dropdown.
 * @param phoneOverride Número en formato E.164. Si null o blank → service usa User.phone.
 */
public record CoordinatorSendCodeRequest(

        @NotNull(message = "Tenés que seleccionar un coordinador")
        Long userId,

        @Pattern(regexp = "^(\\+[0-9]{7,15})?$",
                message = "El WhatsApp debe estar en formato +5491112345678")
        @Size(max = 20)
        String phoneOverride
) {}

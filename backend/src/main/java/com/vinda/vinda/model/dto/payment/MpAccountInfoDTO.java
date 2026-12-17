package com.vinda.vinda.model.dto.payment;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * Datos de la cuenta de Mercado Pago conectada a la empresa.
 *
 * Devuelto por GET /api/integrations/mercadopago/account-info.
 * Solo contiene datos públicos del perfil MP — el accessToken NUNCA se incluye aquí.
 *
 * Propósito: dar certeza visual al dueño de que conectó la cuenta correcta.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class MpAccountInfoDTO {

    /**
     * Email registrado en la cuenta MP. Campo de identidad principal.
     */
    private String email;

    /**
     * Nombre completo del titular (first_name + " " + last_name de la API MP).
     * Puede ser null si MP no devuelve los campos (cuentas incompletas).
     */
    private String fullName;

    /**
     * Apodo / alias público de la cuenta MP (campo "nickname" en la API).
     * Suele ser la identificación corta del vendedor en el marketplace.
     */
    private String nickname;

    /**
     * ID numérico del usuario en Mercado Pago.
     * Corresponde al campo "id" en la respuesta /users/me de MP.
     */
    private String mpUserId;

    /**
     * Código de país de la cuenta (ej: "AR", "BR", "MX").
     * Corresponde al campo "country_id" en la respuesta /users/me de MP.
     */
    private String countryId;
}

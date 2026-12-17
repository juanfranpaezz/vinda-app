package com.vinda.vinda.model.dto.push;

import jakarta.validation.constraints.NotBlank;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * DTO para registrar o eliminar un device token de push notifications.
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceTokenRequestDTO {

    /**
     * Expo Push Token en formato "ExponentPushToken[...]".
     */
    @NotBlank(message = "El token no puede estar vacío")
    private String token;

    /**
     * Plataforma del dispositivo: ANDROID, IOS, WEB.
     * Default: ANDROID si no se especifica.
     */
    private String platform;

    /**
     * M14-07 (2026-04-25): identificador estable por instalación (vendor ID iOS, ANDROID_ID,
     * o UUID persistido por la app). Nullable para backward compat con clientes mobile previos
     * a B8 que no enviaban este campo. Cuando viene, el backend deduplica por
     * (userAccount, deviceId) en lugar de (userAccount, token), evitando filas duplicadas
     * cuando Expo rota el push token sobre el mismo dispositivo físico (causa raíz de pushes
     * duplicadas en iPhone+iPad o post-rotación de token).
     */
    private String deviceId;
}

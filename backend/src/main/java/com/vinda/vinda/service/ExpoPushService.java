package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.UserAccount;

import java.util.Map;

/**
 * Servicio para enviar push notifications via Expo Push API.
 *
 * Expo Push API (https://exp.host/--/api/v2/push/send) es gratuita y
 * funciona con Expo Go (desarrollo) y apps compiladas con EAS Build.
 *
 * Este servicio actúa como canal ADICIONAL junto al WebSocket existente.
 * No reemplaza WebSocket — es complementario para usuarios offline.
 */
public interface ExpoPushService {

    /**
     * Envía una notificación push a todos los dispositivos registrados de un usuario.
     *
     * @param userAccount Usuario destinatario
     * @param title       Título de la notificación
     * @param body        Cuerpo del mensaje
     * @param data        Datos adicionales (acción, IDs, etc.) — disponibles en el tap handler de la app
     */
    void sendPushToUser(UserAccount userAccount, String title, String body, Map<String, Object> data);

    /**
     * Envía una notificación push a un token específico.
     * Útil para testing y casos donde ya se tiene el token.
     *
     * @param expoPushToken Token en formato "ExponentPushToken[...]"
     * @param title         Título
     * @param body          Mensaje
     * @param data          Datos adicionales
     */
    void sendPushToToken(String expoPushToken, String title, String body, Map<String, Object> data);

    /**
     * Registra un token de dispositivo para el usuario autenticado.
     * Cuando deviceId viene, deduplica por (user, device): si ya existe fila para ese
     * dispositivo, hace UPDATE del token; si no, INSERT. Si deviceId es null (cliente
     * mobile pre-B8), cae al comportamiento legacy basado en (user, token).
     *
     * @param userAccount Usuario
     * @param token       Expo Push Token
     * @param platform    Plataforma (ANDROID, IOS, WEB)
     * @param deviceId    Identificador estable de instalación (nullable, M14-07)
     */
    void registerToken(UserAccount userAccount, String token, String platform, String deviceId);

    /**
     * Elimina el registro de un token (logout del dispositivo o token inválido).
     * Si deviceId viene, busca por (user, device) y borra esa fila — más preciso cuando
     * el token local rotó desde el último register. Si es null, cae a búsqueda por token.
     *
     * @param userAccount Usuario
     * @param token       Token a eliminar
     * @param deviceId    Identificador estable de instalación (nullable, M14-07)
     */
    void unregisterToken(UserAccount userAccount, String token, String deviceId);
}

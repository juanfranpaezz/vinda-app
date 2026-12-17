package com.vinda.vinda.controller;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.push.DeviceTokenRequestDTO;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.service.ExpoPushService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.util.PiiMaskUtil;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

/**
 * Controlador para gestión de device tokens de push notifications.
 *
 * Endpoints:
 * - POST /api/device-tokens   — Registrar token (llamado al iniciar la app o al obtener permisos)
 * - DELETE /api/device-tokens — Eliminar token (llamado en logout)
 *
 * El token se asocia al usuario autenticado. Sin company filter porque
 * los device tokens son globales por usuario (no por empresa).
 */
@Slf4j
@RestController
@RequestMapping("/api/device-tokens")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class DeviceTokenController {

    private final ExpoPushService expoPushService;
    private final UserAccountService userAccountService;

    /**
     * Registra un Expo Push Token para el usuario autenticado.
     * Idempotente: si el token ya existe para este usuario, no hace nada.
     *
     * @param dto            Token + plataforma
     * @param authentication Usuario autenticado
     * @return 200 OK siempre (falla silenciosa para no bloquear la app)
     */
    @PostMapping
    public ResponseEntity<Void> registerToken(
            @Valid @RequestBody DeviceTokenRequestDTO dto,
            Authentication authentication
    ) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        // M14-07: deviceId is nullable for backward compat with pre-B8 mobile clients.
        // When present, service deduplicates by (user, device) to avoid duplicate pushes.
        expoPushService.registerToken(userAccount, dto.getToken(), dto.getPlatform(), dto.getDeviceId());
        log.info("Device token registered for user {}", PiiMaskUtil.maskEmail(userAccount.getEmail()));
        return ResponseEntity.ok().build();
    }

    /**
     * Elimina un Expo Push Token del usuario autenticado.
     * Llamado en logout para dejar de recibir notificaciones en este dispositivo.
     *
     * @param dto            Token a eliminar
     * @param authentication Usuario autenticado
     * @return 204 No Content
     */
    @DeleteMapping
    public ResponseEntity<Void> unregisterToken(
            @Valid @RequestBody DeviceTokenRequestDTO dto,
            Authentication authentication
    ) {
        UserAccount userAccount = userAccountService.findByEmail(authentication.getName());
        // M14-07: pass deviceId so service can resolve the (user, device) row precisely
        // when the local push token has rotated since registration.
        expoPushService.unregisterToken(userAccount, dto.getToken(), dto.getDeviceId());
        log.info("Device token unregistered for user {}", PiiMaskUtil.maskEmail(userAccount.getEmail()));
        return ResponseEntity.noContent().build();
    }
}

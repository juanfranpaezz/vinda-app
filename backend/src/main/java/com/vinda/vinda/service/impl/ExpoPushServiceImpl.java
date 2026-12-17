package com.vinda.vinda.service.impl;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.model.entity.DeviceToken;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.DevicePlatform;
import com.vinda.vinda.repository.DeviceTokenRepository;
import com.vinda.vinda.service.ExpoPushService;
import com.vinda.vinda.util.PiiMaskUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.*;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.RestTemplate;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Implementación del servicio de push notifications via Expo Push API.
 *
 * Expo Push API docs: https://docs.expo.dev/push-notifications/sending-notifications/
 *
 * Flujo:
 * 1. Mobile registra el Expo Push Token via POST /api/device-tokens
 * 2. Backend almacena token en DeviceToken entity
 * 3. Al crear notificación, ExpoPushService envía HTTP POST a Expo API
 * 4. Expo API entrega la notificación al dispositivo via FCM (Android) o APNs (iOS)
 * 5. Si Expo devuelve "DeviceNotRegistered", eliminamos el token de la BD
 *
 * Este servicio NO depende de Firebase SDK — usa HTTP directo.
 * Expo maneja FCM/APNs internamente; nosotros solo hablamos con Expo.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ExpoPushServiceImpl implements ExpoPushService {

    private static final String EXPO_PUSH_URL = "https://exp.host/--/api/v2/push/send";
    private static final String DEVICE_NOT_REGISTERED = "DeviceNotRegistered";

    private final DeviceTokenRepository deviceTokenRepository;
    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;

    @Override
    @Transactional(readOnly = true)
    public void sendPushToUser(UserAccount userAccount, String title, String body, Map<String, Object> data) {
        List<DeviceToken> tokens = deviceTokenRepository.findByUserAccount(userAccount);

        if (tokens.isEmpty()) {
            log.debug("No device tokens registered for user {}", PiiMaskUtil.maskEmail(userAccount.getEmail()));
            return;
        }

        log.info("Sending push notification to {} device(s) for user {}", tokens.size(), PiiMaskUtil.maskEmail(userAccount.getEmail()));

        for (DeviceToken deviceToken : tokens) {
            try {
                sendPushToToken(deviceToken.getToken(), title, body, data);
            } catch (Exception e) {
                log.error("Failed to send push to token {} for user {}: {}",
                        deviceToken.getToken(), PiiMaskUtil.maskEmail(userAccount.getEmail()), e.getMessage());
            }
        }
    }

    @Override
    public void sendPushToToken(String expoPushToken, String title, String body, Map<String, Object> data) {
        if (expoPushToken == null || expoPushToken.isBlank()) {
            log.warn("Attempted to send push to null/blank token — skipped");
            return;
        }

        Map<String, Object> payload = new HashMap<>();
        payload.put("to", expoPushToken);
        payload.put("title", title);
        payload.put("body", body);
        payload.put("sound", "default");
        payload.put("priority", "high");
        if (data != null && !data.isEmpty()) {
            payload.put("data", data);
        }

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.set("Accept", "application/json");
        headers.set("Accept-Encoding", "gzip, deflate");

        HttpEntity<Map<String, Object>> request = new HttpEntity<>(payload, headers);

        // N-32: Retry with exponential backoff (1s / 2s / 4s, max 3 attempts) for transient HTTP failures.
        int maxAttempts = 3;
        long delayMs = 1000;
        for (int attempt = 1; attempt <= maxAttempts; attempt++) {
            try {
                ResponseEntity<Map> response = restTemplate.postForEntity(EXPO_PUSH_URL, request, Map.class);

                if (response.getStatusCode().is2xxSuccessful() && response.getBody() != null) {
                    handleExpoResponse(expoPushToken, response.getBody());
                } else {
                    log.warn("Expo push API returned non-2xx status: {} for token {} (attempt {}/{})",
                            response.getStatusCode(), expoPushToken, attempt, maxAttempts);
                }
                return; // success or non-transient failure — stop retrying
            } catch (Exception e) {
                if (attempt < maxAttempts) {
                    log.warn("Transient error sending push to token {} (attempt {}/{}): {} — retrying in {}ms",
                            expoPushToken, attempt, maxAttempts, e.getMessage(), delayMs);
                    try {
                        Thread.sleep(delayMs);
                    } catch (InterruptedException ie) {
                        Thread.currentThread().interrupt();
                        log.warn("Push retry interrupted for token {}", expoPushToken);
                        return;
                    }
                    delayMs *= 2;
                } else {
                    log.error("HTTP error sending push to Expo API for token {} after {} attempts: {}",
                            expoPushToken, maxAttempts, e.getMessage());
                }
            }
        }
    }

    /**
     * Procesa la respuesta de Expo Push API.
     * Si hay error "DeviceNotRegistered", elimina el token de la BD.
     */
    @SuppressWarnings("unchecked")
    private void handleExpoResponse(String token, Map<String, Object> responseBody) {
        try {
            Object dataObj = responseBody.get("data");
            if (dataObj instanceof List<?> dataList && !dataList.isEmpty()) {
                Map<String, Object> result = (Map<String, Object>) dataList.get(0);
                String status = (String) result.get("status");
                String details = result.get("details") instanceof Map<?, ?> d ?
                        (String) ((Map<String, Object>) d).get("error") : null;

                if ("error".equals(status)) {
                    log.warn("Expo push error for token {}: {}", token, details);
                    if (DEVICE_NOT_REGISTERED.equals(details)) {
                        log.info("Removing stale device token: {}", token);
                        deviceTokenRepository.deleteByToken(token);
                    }
                } else {
                    log.debug("Push sent successfully to token {}, ticketId: {}", token, result.get("id"));
                }
            }
        } catch (Exception e) {
            log.warn("Could not parse Expo push response for token {}: {}", token, e.getMessage());
        }
    }

    @Override
    @Transactional
    public void registerToken(UserAccount userAccount, String token, String platform, String deviceId) {
        if (token == null || token.isBlank()) {
            throw new IllegalArgumentException("Token no puede estar vacío");
        }

        DevicePlatform devicePlatform = parsePlatform(platform);

        // M14-07: deduplicate by (user, device) when deviceId is present. This is the
        // primary path for B8+ mobile clients and prevents duplicate-push bugs caused by
        // Expo rotating push tokens periodically on the same physical device.
        if (deviceId != null && !deviceId.isBlank()) {
            registerByDevice(userAccount, token, devicePlatform, deviceId);
            return;
        }

        // Legacy path: deviceId not sent (pre-B8 client). Keeps old behaviour to avoid
        // breaking existing installations that have not upgraded yet.
        registerByToken(userAccount, token, devicePlatform);
    }

    /**
     * M14-07 primary path: resolve row by (user, deviceId).
     * - Existing row: UPDATE token (and platform) in-place — @UpdateTimestamp refreshes updatedAt.
     * - No row: INSERT new one. If the new token clashes with another user's row (device reassigned),
     *   delete the stale row first to respect the unique constraint on token.
     */
    private void registerByDevice(UserAccount userAccount, String token, DevicePlatform devicePlatform, String deviceId) {
        var existingForDevice = deviceTokenRepository.findByUserAccountAndDeviceId(userAccount, deviceId);

        if (existingForDevice.isPresent()) {
            DeviceToken row = existingForDevice.get();
            if (token.equals(row.getToken()) && devicePlatform == row.getPlatform()) {
                // No real change — touch updatedAt by saving so we know device is still alive.
                // Using save() instead of skipping lets us treat updatedAt as a "last seen" signal
                // without adding a separate column.
                deviceTokenRepository.save(row);
                log.debug("Token unchanged for user {} device {}, refreshed lastSeen",
                        PiiMaskUtil.maskEmail(userAccount.getEmail()), maskDevice(deviceId));
                return;
            }
            // Token rotated for the same device — UPDATE in place to keep a single row.
            // If another user owned the new token, drop that row first to avoid uq_device_token clash.
            deviceTokenRepository.findByToken(token).ifPresent(other -> {
                if (!other.getId().equals(row.getId())) {
                    log.info("New token already mapped elsewhere; clearing stale mapping during rotation");
                    deviceTokenRepository.delete(other);
                    deviceTokenRepository.flush(); // release uq_device_token before update
                }
            });
            row.setToken(token);
            row.setPlatform(devicePlatform);
            deviceTokenRepository.save(row);
            log.info("Updated rotated token for user {} on device {} (platform {})",
                    PiiMaskUtil.maskEmail(userAccount.getEmail()), maskDevice(deviceId), devicePlatform);
            return;
        }

        // No row for (user, device): may still need to evict a row that owns this token under
        // a different (user, device) pair to honour the unique constraint.
        deviceTokenRepository.findByToken(token).ifPresent(other -> {
            log.info("Token already mapped to user {} on a different device; reassigning",
                    PiiMaskUtil.maskEmail(other.getUserAccount().getEmail()));
            deviceTokenRepository.delete(other);
            deviceTokenRepository.flush();
        });

        DeviceToken row = DeviceToken.builder()
                .userAccount(userAccount)
                .token(token)
                .platform(devicePlatform)
                .deviceId(deviceId)
                .build();
        deviceTokenRepository.save(row);
        log.info("Registered device token for user {} on platform {} device {}",
                PiiMaskUtil.maskEmail(userAccount.getEmail()), devicePlatform, maskDevice(deviceId));
    }

    /**
     * Legacy path (pre-M14-07): used when mobile client did not send deviceId.
     * Same behaviour as before B8: dedup by (user, token), reassign token if owned by another user.
     */
    private void registerByToken(UserAccount userAccount, String token, DevicePlatform devicePlatform) {
        if (deviceTokenRepository.existsByTokenAndUserAccount(token, userAccount)) {
            log.debug("Token already registered for user {}, skipping (legacy path, no deviceId)",
                    PiiMaskUtil.maskEmail(userAccount.getEmail()));
            return;
        }

        deviceTokenRepository.findByToken(token).ifPresent(existing -> {
            log.info("Token was registered to user {}; re-assigning to user {} (legacy path)",
                    PiiMaskUtil.maskEmail(existing.getUserAccount().getEmail()),
                    PiiMaskUtil.maskEmail(userAccount.getEmail()));
            deviceTokenRepository.delete(existing);
            deviceTokenRepository.flush();
        });

        DeviceToken row = DeviceToken.builder()
                .userAccount(userAccount)
                .token(token)
                .platform(devicePlatform)
                .build();
        deviceTokenRepository.save(row);
        log.info("Registered device token (legacy, no deviceId) for user {} on platform {}",
                PiiMaskUtil.maskEmail(userAccount.getEmail()), devicePlatform);
    }

    private DevicePlatform parsePlatform(String platform) {
        try {
            return DevicePlatform.valueOf(platform != null ? platform.toUpperCase() : "ANDROID");
        } catch (IllegalArgumentException e) {
            log.warn("Unknown platform '{}', defaulting to ANDROID", platform);
            return DevicePlatform.ANDROID;
        }
    }

    /**
     * Mask deviceId for logs — leak the first 8 chars only (enough to disambiguate during debug,
     * not enough to fingerprint a user across log lines).
     */
    private String maskDevice(String deviceId) {
        if (deviceId == null || deviceId.length() <= 8) return "***";
        return deviceId.substring(0, 8) + "***";
    }

    @Override
    @Transactional
    public void unregisterToken(UserAccount userAccount, String token, String deviceId) {
        // M14-07: prefer (user, device) lookup when deviceId is sent. Handles the case
        // where the local push token rotated since register but the device is still the same.
        if (deviceId != null && !deviceId.isBlank()) {
            var byDevice = deviceTokenRepository.findByUserAccountAndDeviceId(userAccount, deviceId);
            if (byDevice.isPresent()) {
                deviceTokenRepository.delete(byDevice.get());
                log.info("Unregistered device token for user {} by deviceId {}",
                        PiiMaskUtil.maskEmail(userAccount.getEmail()), maskDevice(deviceId));
                return;
            }
            // Fall through to token-based lookup if the device row does not exist
            // (e.g., never registered, or was already cleaned up server-side).
        }

        deviceTokenRepository.findByToken(token).ifPresent(dt -> {
            if (dt.getUserAccount().getId().equals(userAccount.getId())) {
                deviceTokenRepository.delete(dt);
                log.info("Unregistered device token for user {} by token (fallback)",
                        PiiMaskUtil.maskEmail(userAccount.getEmail()));
            } else {
                log.warn("User {} attempted to unregister token belonging to user {}",
                        PiiMaskUtil.maskEmail(userAccount.getEmail()),
                        PiiMaskUtil.maskEmail(dt.getUserAccount().getEmail()));
            }
        });
    }
}

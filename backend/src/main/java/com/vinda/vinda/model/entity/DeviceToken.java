package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.DevicePlatform;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Token de dispositivo para push notifications via Expo Push API.
 *
 * Un usuario puede registrar múltiples dispositivos (teléfonos, tablets).
 * El token es el Expo Push Token en formato "ExponentPushToken[...]".
 *
 * Al recibir error DeviceNotRegistered de Expo, el token debe eliminarse.
 */
@Entity
@Table(
    name = "device_tokens",
    indexes = {
        @Index(name = "idx_device_token_user", columnList = "user_account_id"),
        @Index(name = "idx_device_token_token", columnList = "token"),
        // M14-07: indexed for (user, device) lookup on registerToken hot path
        @Index(name = "idx_device_token_user_device", columnList = "user_account_id, device_id")
    },
    uniqueConstraints = {
        @UniqueConstraint(name = "uq_device_token", columnNames = "token")
    }
)
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class DeviceToken {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * Usuario propietario del dispositivo.
     * Un usuario puede tener múltiples dispositivos registrados.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_account_id", nullable = false)
    private UserAccount userAccount;

    /**
     * Expo Push Token en formato "ExponentPushToken[xxxxxx]".
     * Único por dispositivo a nivel global.
     */
    @Column(nullable = false, unique = true, length = 512)
    private String token;

    /**
     * Plataforma del dispositivo.
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 10)
    @Builder.Default
    private DevicePlatform platform = DevicePlatform.ANDROID;

    /**
     * M14-07 (2026-04-25): identificador estable por instalación enviado por mobile.
     * Nullable: filas pre-M14-07 quedan con NULL (no requieren backfill). Nuevos registros
     * desde B8+ traen valor. Indexed con user_account_id para lookup O(1) en registerToken.
     * Source: deviceIdentity.getDeviceId() en mobile (vendor ID iOS / ANDROID_ID / UUID fallback).
     */
    @Column(name = "device_id", length = 128)
    private String deviceId;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;
}

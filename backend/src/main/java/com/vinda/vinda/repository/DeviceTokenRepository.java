package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.DeviceToken;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repository para DeviceToken.
 *
 * Nota: DeviceToken NO filtra por companyId porque es una relación user <-> device.
 * Los tokens son globales por usuario — un usuario puede tener turnos en múltiples empresas
 * y debe recibir notificaciones push de todas ellas en sus dispositivos.
 */
@Repository
public interface DeviceTokenRepository extends JpaRepository<DeviceToken, Long> {

    /**
     * Obtiene todos los tokens de un usuario.
     * Usado para enviar push a todos los dispositivos del usuario.
     */
    List<DeviceToken> findByUserAccount(UserAccount userAccount);

    /**
     * Busca un token por su valor exacto.
     */
    Optional<DeviceToken> findByToken(String token);

    /**
     * Verifica si ya existe un token registrado para ese usuario (evitar duplicados).
     */
    boolean existsByTokenAndUserAccount(String token, UserAccount userAccount);

    /**
     * M14-07 (2026-04-25): busca la fila para (user, device) — clave de deduplicación
     * cuando el cliente mobile envía deviceId. Permite UPDATE del token in-place al rotar
     * Expo push token, en lugar de crear filas duplicadas que causan pushes repetidas.
     */
    Optional<DeviceToken> findByUserAccountAndDeviceId(UserAccount userAccount, String deviceId);

    /**
     * Elimina un token específico por valor.
     * Usado cuando Expo devuelve DeviceNotRegistered.
     */
    @Modifying
    @Query("DELETE FROM DeviceToken dt WHERE dt.token = :token")
    void deleteByToken(String token);

    /**
     * Elimina todos los tokens de un usuario (ej: logout en todos los dispositivos).
     */
    @Modifying
    @Query("DELETE FROM DeviceToken dt WHERE dt.userAccount = :userAccount")
    void deleteAllByUserAccount(UserAccount userAccount);
}

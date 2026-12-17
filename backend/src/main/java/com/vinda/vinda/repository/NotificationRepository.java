package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Notification;
import com.vinda.vinda.model.entity.UserAccount;
import com.vinda.vinda.model.enums.NotificationType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Repositorio para la entidad Notification.
 * 
 * Incluye queries optimizadas para:
 * - Listar notificaciones del usuario (paginadas, filtradas)
 * - Contar notificaciones no leídas
 * - Buscar notificaciones por tipo
 * - Marcar como expiradas (job programado)
 * 
 * Usa índices definidos en la entidad para optimizar performance.
 */
@Repository
public interface NotificationRepository extends JpaRepository<Notification, Long> {

    /**
     * Listar todas las notificaciones de un usuario, ordenadas por fecha (más recientes primero).
     * Usa índice idx_notification_user_account.
     * Carga UserAccount para evitar N+1 queries.
     */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"userAccount"})
    Page<Notification> findByUserAccountOrderByCreatedAtDesc(UserAccount userAccount, Pageable pageable);

    /**
     * Listar notificaciones no leídas de un usuario.
     * Usa índice idx_notification_user_unread.
     * Carga UserAccount para evitar N+1 queries.
     */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"userAccount"})
    Page<Notification> findByUserAccountAndIsReadFalseOrderByCreatedAtDesc(UserAccount userAccount, Pageable pageable);

    /**
     * Listar notificaciones de un usuario por tipo.
     * Usa índice idx_notification_user_type.
     * Carga UserAccount para evitar N+1 queries.
     */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"userAccount"})
    Page<Notification> findByUserAccountAndTypeOrderByCreatedAtDesc(UserAccount userAccount, NotificationType type, Pageable pageable);

    /**
     * Listar notificaciones de un usuario por tipo y estado de lectura.
     * Usa índices compuestos.
     * Carga UserAccount para evitar N+1 queries.
     */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"userAccount"})
    Page<Notification> findByUserAccountAndTypeAndIsReadOrderByCreatedAtDesc(
            UserAccount userAccount, 
            NotificationType type, 
            Boolean isRead, 
            Pageable pageable
    );

    /**
     * Contar notificaciones no leídas de un usuario.
     * Query optimizada con índice idx_notification_user_unread.
     */
    @Query("SELECT COUNT(n) FROM Notification n WHERE n.userAccount = :userAccount AND n.isRead = false")
    long countUnreadByUserAccount(@Param("userAccount") UserAccount userAccount);

    /**
     * Listar notificaciones no leídas de un usuario (sin paginación).
     * Para WebSocket/tiempo real.
     * Carga UserAccount para evitar N+1 queries.
     */
    @org.springframework.data.jpa.repository.EntityGraph(attributePaths = {"userAccount"})
    List<Notification> findByUserAccountAndIsReadFalseOrderByCreatedAtDesc(UserAccount userAccount);

    /**
     * Buscar notificaciones expiradas que aún no han sido procesadas.
     * Para job programado que marca como expiradas.
     * Usa índice idx_notification_expires_at.
     */
    @Query("SELECT n FROM Notification n WHERE n.expiresAt IS NOT NULL AND n.expiresAt < :now AND n.isRead = false")
    List<Notification> findExpiredNotifications(@Param("now") LocalDateTime now);

    /**
     * Marcar todas las notificaciones de un usuario como leídas.
     * Actualización bulk optimizada.
     */
    @Modifying
    @Query("UPDATE Notification n SET n.isRead = true, n.readAt = :readAt WHERE n.userAccount = :userAccount AND n.isRead = false")
    int markAllAsRead(@Param("userAccount") UserAccount userAccount, @Param("readAt") LocalDateTime readAt);

    /**
     * Eliminar notificaciones antiguas (soft delete = marcar como leídas y archivar).
     * Para limpieza periódica de notificaciones muy antiguas.
     */
    @Query("SELECT n FROM Notification n WHERE n.createdAt < :cutoffDate AND n.isRead = true")
    List<Notification> findOldReadNotifications(@Param("cutoffDate") LocalDateTime cutoffDate);

    /**
     * Buscar notificación por usuario y ID (para validar ownership).
     */
    boolean existsByIdAndUserAccount(Long id, UserAccount userAccount);

    /**
     * Eliminar notificaciones de un usuario por tipo.
     * Útil para limpiar notificaciones específicas.
     */
    void deleteByUserAccountAndType(UserAccount userAccount, NotificationType type);
}

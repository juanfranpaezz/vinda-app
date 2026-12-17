package com.vinda.vinda.model.entity;

import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.utils.TimezoneUtils;
import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;

import java.time.LocalDateTime;

/**
 * Entidad de notificación del sistema.
 * 
 * Implementa Strategy Pattern - el campo 'type' determina qué estrategia usar para procesar.
 * Almacena metadata específica del tipo en formato JSON en el campo 'data'.
 * 
 * Características:
 * - Persistencia completa con historial (no se eliminan, solo se marcan como leídas)
 * - Soporte para notificaciones con y sin acción requerida
 * - Expiración configurable por tipo
 * - Índices optimizados para consultas frecuentes (por usuario, no leídas, tipo)
 * 
 * Aplica Single Responsibility Principle - solo maneja datos de notificación.
 * La lógica de envío está en NotificationService.
 * La lógica de procesamiento está en NotificationStrategy.
 */
@Entity
@Table(name = "notifications",
       indexes = {
           @Index(name = "idx_notification_user_account", columnList = "user_account_id"),
           @Index(name = "idx_notification_is_read", columnList = "is_read"),
           @Index(name = "idx_notification_type", columnList = "type"),
           @Index(name = "idx_notification_created_at", columnList = "created_at"),
           @Index(name = "idx_notification_user_unread", columnList = "user_account_id,is_read"),
           @Index(name = "idx_notification_user_type", columnList = "user_account_id,type"),
           // V1.0: Índice para filtrar por sucursal
           @Index(name = "idx_notification_branch", columnList = "branch_id")
       })
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"userAccount", "branch"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Notification {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Usuario destinatario de la notificación.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_account_id", nullable = false)
    private UserAccount userAccount;

    /**
     * Sucursal asociada a la notificación (V1.0).
     * Permite filtrar notificaciones por sucursal cuando Owner/Supervisor accede.
     * 
     * Nullable - no todas las notificaciones están asociadas a una sucursal.
     * Ejemplo de notificaciones con branch:
     * - Nuevo turno en Sucursal X
     * - Cancelación en Sucursal Y
     * - Chat nuevo en Sucursal Z
     * 
     * Ejemplo de notificaciones sin branch:
     * - Invitación a empresa
     * - Cambio de contraseña
     * - Notificación del sistema
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id")
    private Branch branch;

    /**
     * Tipo de notificación.
     * Determina qué estrategia usar para procesar (Strategy Pattern).
     */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 50)
    private NotificationType type;

    /**
     * Título de la notificación.
     * Breve resumen visible en la lista.
     */
    @Column(nullable = false, length = 255)
    private String title;

    /**
     * Mensaje detallado de la notificación.
     * Puede contener HTML simple para formato.
     */
    @Column(columnDefinition = "TEXT")
    private String message;

    /**
     * Metadata específica del tipo de notificación en formato JSON.
     * Ejemplo para PROFESSIONAL_INVITATION:
     * {
     *   "invitationId": 123,
     *   "companyId": 456,
     *   "companyName": "Mi Empresa",
     *   "inviterName": "Juan Pérez",
     *   "role": "PROFESSIONAL"
     * }
     * 
     * Se convierte automáticamente usando JsonConverter.
     */
    @Column(columnDefinition = "TEXT")
    private String data;

    /**
     * Indica si la notificación ha sido leída.
     */
    @Column(name = "is_read", nullable = false)
    @Builder.Default
    private Boolean isRead = false;

    /**
     * Fecha y hora en que fue leída.
     * Null si no ha sido leída.
     */
    @Column(name = "read_at")
    private LocalDateTime readAt;

    /**
     * Indica si la notificación requiere una acción del usuario.
     * Ejemplo: PROFESSIONAL_INVITATION requiere aceptar/rechazar.
     */
    @Column(name = "action_required", nullable = false)
    @Builder.Default
    private Boolean actionRequired = false;

    /**
     * URL de frontend a la que redirigir al hacer clic.
     * Ejemplo: "/invitations/123" para ver detalle de invitación.
     * Null si no tiene acción específica.
     */
    @Column(name = "action_url", length = 500)
    private String actionUrl;

    /**
     * Fecha y hora de expiración de la notificación.
     * Después de esta fecha, la notificación puede marcarse como expirada.
     * Null si no expira.
     */
    @Column(name = "expires_at")
    private LocalDateTime expiresAt;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    /**
     * Método helper para marcar como leída.
     */
    public void markAsRead() {
        this.isRead = true;
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        this.readAt = TimezoneUtils.nowDateTimeFallback();
    }

    /**
     * Método helper para verificar si ha expirado.
     */
    public boolean isExpired() {
        // AR single-market V1: use AR timezone, VPS runs UTC (R-16 code-comments.md)
        return expiresAt != null && TimezoneUtils.nowDateTimeFallback().isAfter(expiresAt);
    }
}

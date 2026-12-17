package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;

import java.time.LocalDateTime;

/**
 * Entidad que representa un mensaje en un chat.
 * 
 * Características:
 * - Histórico completo (no se eliminan mensajes)
 * - Timestamp inmutable (created_at)
 * - Estado de lectura por mensaje
 * - FK a sala de chat con CASCADE delete
 * 
 * Arquitectura:
 * - Sala de chat (ChatRoom) contiene múltiples mensajes
 * - Mensajes ordenados cronológicamente (created_at DESC)
 * - Sender puede ser cliente u owner/supervisor de la sucursal
 * - No se guarda tipo de sender (se infiere: si sender es owner → es del branch)
 * 
 * Casos de uso:
 * 1. Cliente envía mensaje → sender_user_id = cliente
 * 2. Owner responde → sender_user_id = owner
 * 3. Mostrar historial → ORDER BY created_at
 * 4. Contar no leídos → WHERE is_read = FALSE
 * 
 * Similar a mensajes de WhatsApp/Telegram.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Entity
@Table(name = "chat_messages",
       indexes = {
           @Index(name = "idx_chat_msg_room_created", 
                  columnList = "chat_room_id,created_at"),
           @Index(name = "idx_chat_msg_sender", 
                  columnList = "sender_user_id,created_at"),
           @Index(name = "idx_chat_msg_unread", 
                  columnList = "chat_room_id,is_read")
       })
@Filter(name = "tenantFilter", condition = "chat_room_id IN (SELECT cr.id FROM chat_rooms cr JOIN branches b ON cr.branch_id = b.id WHERE b.company_id = :companyId)")
@Getter @Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"chatRoom", "sender"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatMessage {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Sala de chat a la que pertenece el mensaje.
     * ON DELETE CASCADE - si se elimina la sala, se eliminan los mensajes.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "chat_room_id", nullable = false)
    private ChatRoom chatRoom;

    /**
     * Usuario que envió el mensaje.
     * Puede ser:
     * - Cliente (ClientProfile.userAccount)
     * - Owner/Supervisor de la sucursal
     * 
     * ON DELETE SET NULL - si se elimina el usuario, mensaje permanece con sender NULL.
     * (Para auditoría: "Usuario eliminado")
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "sender_user_id", nullable = false)
    private UserAccount sender;

    /**
     * Texto del mensaje.
     * Puede contener emojis (utf8mb4).
     */
    @Column(name = "message_text", columnDefinition = "TEXT", nullable = false)
    private String messageText;

    /**
     * Indica si el mensaje fue leído.
     * FALSE = no leído (aparece en contador de notificaciones)
     * TRUE = leído
     */
    @Column(name = "is_read", nullable = false)
    @Builder.Default
    private Boolean isRead = false;

    /**
     * Timestamp de lectura.
     * NULL si no se ha leído todavía.
     */
    @Column(name = "read_at")
    private LocalDateTime readAt;

    /**
     * Timestamp de creación del mensaje.
     * Inmutable - no se permite editar mensajes.
     */
    @Column(name = "is_deleted", nullable = false)
    @Builder.Default
    private Boolean isDeleted = false;

    @Column(name = "deleted_at")
    private LocalDateTime deletedAt;

    @Column(name = "deleted_by_user_id")
    private Long deletedByUserId;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    /**
     * Marca el mensaje como leído.
     */
    public void markAsRead() {
        this.isRead = true;
        this.readAt = LocalDateTime.now();
    }

    /**
     * Verifica si el mensaje es del cliente.
     * 
     * @param clientProfile Cliente a verificar
     * @return TRUE si el sender es el cliente
     */
    public boolean isFromClient(ClientProfile clientProfile) {
        if (sender == null || clientProfile == null) {
            return false;
        }
        return sender.getId().equals(clientProfile.getUserAccount().getId());
    }

    /**
     * Obtiene preview del mensaje (primeros 100 caracteres).
     */
    public String getPreview() {
        if (messageText == null) {
            return "";
        }
        return messageText.length() > 100 
            ? messageText.substring(0, 100) + "..." 
            : messageText;
    }
}


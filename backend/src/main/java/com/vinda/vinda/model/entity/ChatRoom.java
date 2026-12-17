package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.Filter;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.LocalDateTime;

/**
 * Entidad que representa una sala de chat entre un cliente y una sucursal.
 * 
 * Arquitectura de chat:
 * - Scoped por SUCURSAL (no por empresa ni sala)
 * - Un cliente tiene UN chat por sucursal
 * - Owner/Supervisor ve chats cuando accede a esa sucursal específica
 * - Relación 1:1 (cliente, sucursal) - unique constraint
 * 
 * Casos de uso:
 * 1. Cliente consulta disponibilidad → chat con sucursal A
 * 2. Cliente necesita cambiar turno → chat con sucursal B (diferente)
 * 3. Owner revisa mensajes → filtra por sucursal actual
 * 
 * La sala mantiene metadata para UX:
 * - Último mensaje (preview)
 * - Contadores de no leídos por cada parte
 * - Timestamp para ordenar por actividad reciente
 * 
 * Similar a WhatsApp Business por local.
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Entity
@Table(name = "chat_rooms",
       uniqueConstraints = {
           @UniqueConstraint(name = "uk_client_branch_chat", 
                           columnNames = {"client_id", "branch_id"})
       },
       indexes = {
           @Index(name = "idx_chat_room_branch_last_msg", 
                  columnList = "branch_id,last_message_at"),
           @Index(name = "idx_chat_room_client_active", 
                  columnList = "client_id,is_active"),
           @Index(name = "idx_chat_room_unread_branch", 
                  columnList = "branch_id,unread_by_branch")
       })
@Filter(name = "tenantFilter", condition = "branch_id IN (SELECT b.id FROM branches b WHERE b.company_id = :companyId)")
@Getter
@Setter
@EqualsAndHashCode(onlyExplicitlyIncluded = true)
@ToString(exclude = {"client", "branch"})
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class ChatRoom {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @EqualsAndHashCode.Include
    private Long id;

    /**
     * Cliente participante del chat.
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "client_id", nullable = false)
    private ClientProfile client;

    /**
     * Sucursal con la que chatea el cliente.
     * FK fuerte garantiza integridad (chat no puede existir con sucursal eliminada).
     */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "branch_id", nullable = false)
    private Branch branch;

    /**
     * Timestamp del último mensaje.
     * Actualizado automáticamente via trigger al insertar mensaje.
     */
    @Column(name = "last_message_at")
    private LocalDateTime lastMessageAt;

    /**
     * Preview del último mensaje (primeros 200 caracteres).
     * Permite mostrar en lista sin hacer JOIN con chat_messages.
     * Denormalización para performance en UX.
     */
    @Column(name = "last_message_preview", length = 200)
    private String lastMessagePreview;

    /**
     * Mensajes no leídos por el cliente.
     * Incrementado por trigger al insertar mensaje del branch.
     */
    @Column(name = "unread_by_client", nullable = false)
    @Builder.Default
    private Integer unreadByClient = 0;

    /**
     * Mensajes no leídos por el branch (owner/supervisor).
     * Incrementado por trigger al insertar mensaje del cliente.
     */
    @Column(name = "unread_by_branch", nullable = false)
    @Builder.Default
    private Integer unreadByBranch = 0;

    /**
     * Indica si el chat está activo.
     * FALSE = archivado/cerrado.
     */
    @Column(name = "is_active", nullable = false)
    @Builder.Default
    private Boolean isActive = true;

    @CreationTimestamp
    @Column(nullable = false, updatable = false, name = "created_at")
    private LocalDateTime createdAt;

    @UpdateTimestamp
    @Column(nullable = false, name = "updated_at")
    private LocalDateTime updatedAt;

    /**
     * Marca mensajes como leídos por el cliente.
     */
    public void markAsReadByClient() {
        this.unreadByClient = 0;
    }

    /**
     * Marca mensajes como leídos por el branch.
     */
    public void markAsReadByBranch() {
        this.unreadByBranch = 0;
    }

    /**
     * Verifica si hay mensajes sin leer.
     */
    public boolean hasUnreadMessages() {
        return (unreadByClient != null && unreadByClient > 0) || 
               (unreadByBranch != null && unreadByBranch > 0);
    }

    /**
     * Obtiene la empresa a través de la sucursal.
     * Útil para queries multi-tenant.
     */
    public Company getCompany() {
        return branch != null ? branch.getCompany() : null;
    }
}


package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.ChatMessage;
import com.vinda.vinda.model.entity.ChatRoom;
import com.vinda.vinda.model.entity.UserAccount;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.List;

/**
 * Repositorio para la entidad ChatMessage.
 * 
 * Queries principales:
 * - Mensajes de un chat (paginados)
 * - Mensajes no leídos
 * - Marcar mensajes como leídos
 * - Buscar mensajes por texto
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Repository
public interface ChatMessageRepository extends JpaRepository<ChatMessage, Long> {

    /**
     * Lista mensajes de un chat ordenados cronológicamente.
     * Query crítico - se ejecuta al abrir chat.
     * Paginado para no cargar todo el historial de una vez.
     * 
     * @param chatRoom Chat
     * @param pageable Paginación (típicamente últimos 50 mensajes)
     * @return Lista de mensajes
     */
    @Query("SELECT cm FROM ChatMessage cm " +
           "WHERE cm.chatRoom = :chatRoom " +
           "ORDER BY cm.createdAt DESC")
    List<ChatMessage> findByChatRoomOrderByCreatedAtDesc(@Param("chatRoom") ChatRoom chatRoom,
                                                          Pageable pageable);

    /**
     * Lista mensajes de un chat por ID (paginados).
     */
    @Query("SELECT cm FROM ChatMessage cm " +
           "WHERE cm.chatRoom.id = :chatRoomId " +
           "ORDER BY cm.createdAt DESC")
    List<ChatMessage> findByChatRoomIdOrderByCreatedAtDesc(@Param("chatRoomId") Long chatRoomId,
                                                            Pageable pageable);

    /**
     * Lista TODOS los mensajes de un chat (sin paginación).
     * Útil para exportar historial completo.
     */
    List<ChatMessage> findByChatRoomOrderByCreatedAtAsc(ChatRoom chatRoom);

    /**
     * Lista mensajes no leídos de un chat.
     * Útil para marcar todos como leídos al abrir chat.
     * 
     * @param chatRoom Chat
     * @return Lista de mensajes no leídos
     */
    @Query("SELECT cm FROM ChatMessage cm " +
           "WHERE cm.chatRoom = :chatRoom " +
           "AND cm.isRead = false " +
           "ORDER BY cm.createdAt")
    List<ChatMessage> findUnreadMessages(@Param("chatRoom") ChatRoom chatRoom);

    /**
     * Cuenta mensajes no leídos de un chat.
     */
    long countByChatRoomAndIsReadFalse(ChatRoom chatRoom);

    /**
     * Cuenta mensajes no leídos por ID de chat.
     */
    @Query("SELECT COUNT(cm) FROM ChatMessage cm " +
           "WHERE cm.chatRoom.id = :chatRoomId AND cm.isRead = false")
    long countUnreadByChatRoomId(@Param("chatRoomId") Long chatRoomId);

    /**
     * Marca todos los mensajes de un chat como leídos.
     * Se ejecuta cuando el destinatario abre el chat.
     *
     * @param chatRoom Chat
     * @param readAt Timestamp de lectura
     */
    @Modifying
    @Query("UPDATE ChatMessage cm " +
           "SET cm.isRead = true, cm.readAt = :readAt " +
           "WHERE cm.chatRoom = :chatRoom AND cm.isRead = false")
    void markAllAsRead(@Param("chatRoom") ChatRoom chatRoom,
                       @Param("readAt") LocalDateTime readAt);

    /**
     * Marks all unread messages as read, excluding messages sent by the reader.
     * Used in markAllMessagesAsRead() to replace the N+1 save-per-message loop.
     * Returns the count of messages actually marked.
     */
    @Modifying
    @Query("UPDATE ChatMessage cm " +
           "SET cm.isRead = true, cm.readAt = :readAt " +
           "WHERE cm.chatRoom = :chatRoom AND cm.isRead = false AND cm.sender.id <> :senderId")
    int markAllAsReadExcludingSender(@Param("chatRoom") ChatRoom chatRoom,
                                      @Param("readAt") LocalDateTime readAt,
                                      @Param("senderId") Long senderId);

    /**
     * Marca mensajes específicos como leídos por ID.
     * Requires companyId to prevent cross-tenant mutation (TENANT-GAP-066).
     */
    @Modifying
    @Query("UPDATE ChatMessage cm " +
           "SET cm.isRead = true, cm.readAt = :readAt " +
           "WHERE cm.id IN :messageIds " +
           "AND cm.chatRoom.branch.company.id = :companyId")
    void markMessagesAsRead(@Param("messageIds") List<Long> messageIds,
                            @Param("readAt") LocalDateTime readAt,
                            @Param("companyId") Long companyId);

    /**
     * Busca mensajes por texto (búsqueda en historial).
     * 
     * @param chatRoom Chat
     * @param searchText Texto a buscar
     * @return Lista de mensajes que contienen el texto
     */
    @Query("SELECT cm FROM ChatMessage cm " +
           "WHERE cm.chatRoom = :chatRoom " +
           "AND LOWER(cm.messageText) LIKE LOWER(CONCAT('%', :searchText, '%')) " +
           "ORDER BY cm.createdAt DESC")
    List<ChatMessage> searchInChat(@Param("chatRoom") ChatRoom chatRoom,
                                    @Param("searchText") String searchText);

    /**
     * Obtiene el último mensaje de un chat.
     * Útil para preview en lista de chats.
     * Retorna lista con máximo 1 elemento (Pageable.first()).
     * 
     * @param chatRoom Chat
     * @param pageable Paginación (usar PageRequest.of(0, 1))
     * @return Lista con último mensaje (vacía si no hay mensajes)
     */
    @Query("SELECT cm FROM ChatMessage cm " +
           "WHERE cm.chatRoom = :chatRoom " +
           "ORDER BY cm.createdAt DESC")
    List<ChatMessage> findLastMessage(@Param("chatRoom") ChatRoom chatRoom, 
                                       Pageable pageable);

    /**
     * Lista mensajes enviados por un usuario.
     * Útil para auditoría.
     *
     * @param sender Usuario
     * @return Lista de mensajes
     */
    List<ChatMessage> findBySenderOrderByCreatedAtDesc(UserAccount sender);

    /**
     * C03-03 (2026-04-25): export-friendly variant — fetch-joins chatRoom + branch + company so
     * the export builder doesn't trigger N+1 lazy loads while serializing JSON. Same filter as
     * findBySenderOrderByCreatedAtDesc.
     */
    @Query("SELECT cm FROM ChatMessage cm " +
           "JOIN FETCH cm.chatRoom cr " +
           "JOIN FETCH cr.branch b " +
           "JOIN FETCH b.company " +
           "WHERE cm.sender = :sender " +
           "ORDER BY cm.createdAt DESC")
    List<ChatMessage> findBySenderWithRoomFetched(@Param("sender") UserAccount sender);

    /**
     * Cuenta total de mensajes en un chat.
     */
    long countByChatRoom(ChatRoom chatRoom);

    /**
     * Cuenta mensajes enviados por un usuario en un chat.
     */
    long countByChatRoomAndSender(ChatRoom chatRoom, UserAccount sender);

    /**
     * Elimina mensajes antiguos (limpieza periódica opcional).
     * 
     * @param beforeDate Fecha límite
     */
    @Modifying
    @Query("DELETE FROM ChatMessage cm WHERE cm.createdAt < :beforeDate")
    void deleteOldMessages(@Param("beforeDate") LocalDateTime beforeDate);

    /**
     * Lista mensajes de un chat en un rango de fechas.
     * Útil para exportar historial de un período específico.
     */
    @Query("SELECT cm FROM ChatMessage cm " +
           "WHERE cm.chatRoom = :chatRoom " +
           "AND cm.createdAt >= :startDate " +
           "AND cm.createdAt <= :endDate " +
           "ORDER BY cm.createdAt")
    List<ChatMessage> findByDateRange(@Param("chatRoom") ChatRoom chatRoom,
                                       @Param("startDate") LocalDateTime startDate,
                                       @Param("endDate") LocalDateTime endDate);
}


package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ChatMessage;
import com.vinda.vinda.model.entity.ChatRoom;
import com.vinda.vinda.model.entity.ClientProfile;
import com.vinda.vinda.model.entity.UserAccount;

import java.util.List;

/**
 * Servicio para gestión de chats entre clientes y sucursales.
 * 
 * Responsabilidades:
 * - Crear/obtener sala de chat (única por client-branch)
 * - Enviar mensajes
 * - Marcar mensajes como leídos
 * - Obtener historial
 * - Listar chats activos (para owner/supervisor)
 * - Contador de no leídos
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
public interface ChatService {

    /**
     * Obtiene o crea una sala de chat entre cliente y sucursal.
     * La relación es única: un cliente tiene una sola sala con cada sucursal.
     * 
     * @param client Cliente
     * @param branch Sucursal
     * @return ChatRoom existente o nuevo
     */
    ChatRoom getOrCreateChatRoom(ClientProfile client, Branch branch);

    /**
     * Envía un mensaje en una sala de chat.
     * Actualiza el preview y timestamps de la sala.
     * 
     * @param chatRoomId ID de sala de chat
     * @param sender Usuario que envía (cliente, owner, supervisor)
     * @param messageText Texto del mensaje
     * @return ChatMessage creado
     */
    ChatMessage sendMessage(Long chatRoomId, UserAccount sender, String messageText);

    /**
     * Marca un mensaje como leído.
     * 
     * @param messageId ID del mensaje
     * @param reader Usuario que lee
     * @return ChatMessage actualizado
     */
    ChatMessage markMessageAsRead(Long messageId, UserAccount reader);

    /**
     * Marca todos los mensajes no leídos de una sala como leídos.
     * Para cuando un usuario abre el chat.
     * 
     * @param chatRoomId ID de sala de chat
     * @param reader Usuario que lee
     * @return Cantidad de mensajes marcados
     */
    int markAllMessagesAsRead(Long chatRoomId, UserAccount reader);

    /**
     * Obtiene el historial de mensajes de una sala.
     * Ordenado por fecha (más recientes primero).
     * 
     * @param chatRoomId ID de sala de chat
     * @param limit Límite de mensajes (opcional)
     * @param offset Offset para paginación (opcional)
     * @return Lista de ChatMessage
     */
    List<ChatMessage> getChatHistory(Long chatRoomId, Integer limit, Integer offset);

    /**
     * Obtiene mensajes no leídos de una sala.
     * 
     * @param chatRoomId ID de sala de chat
     * @return Lista de ChatMessage no leídos
     */
    List<ChatMessage> getUnreadMessages(Long chatRoomId);

    /**
     * Lista todas las salas de chat activas de una sucursal.
     * Para que owner/supervisor vea todos los chats de clientes.
     * 
     * @param branch Sucursal
     * @return Lista de ChatRoom ordenadas por último mensaje
     */
    List<ChatRoom> getBranchChatRooms(Branch branch);

    /**
     * Lista todas las salas de chat activas de un cliente.
     * Para que el cliente vea sus conversaciones con sucursales.
     * 
     * @param client Cliente
     * @return Lista de ChatRoom ordenadas por último mensaje
     */
    List<ChatRoom> getClientChatRooms(ClientProfile client);

    /**
     * Lista todas las salas de chat activas de una empresa (todas las sucursales).
     * Para que el owner vea todos los chats en una vista unificada.
     * 
     * @param companyId ID de la empresa
     * @return Lista de ChatRoom ordenadas por último mensaje
     */
    List<ChatRoom> getCompanyChatRooms(Long companyId);

    /**
     * Obtiene una sala de chat por ID.
     * 
     * @param chatRoomId ID de sala de chat
     * @return ChatRoom
     * @throws com.vinda.vinda.exception.EntityNotFoundException si no existe
     */
    ChatRoom getChatRoomById(Long chatRoomId);

    /**
     * Busca salas de chat de una sucursal por nombre de cliente.
     * 
     * @param branch Sucursal
     * @param clientName Nombre del cliente
     * @return Lista de ChatRoom
     */
    List<ChatRoom> searchChatRoomsByClientName(Branch branch, String clientName);

    /**
     * Soft-delete de un mensaje: marca isDeleted=true y reemplaza el texto.
     * Solo staff (owner/supervisor) puede ejecutar esta acción.
     *
     * @param messageId ID del mensaje a eliminar
     * @param deletedBy Usuario que ejecuta la eliminación
     * @return ChatMessage actualizado
     */
    ChatMessage deleteMessage(Long roomId, Long messageId, UserAccount deletedBy);

    /**
     * Desactiva una sala de chat.
     * No elimina mensajes, solo marca la sala como inactiva.
     * 
     * @param chatRoomId ID de sala de chat
     */
    void deactivateChatRoom(Long chatRoomId);

    /**
     * Reactiva una sala de chat.
     * 
     * @param chatRoomId ID de sala de chat
     */
    void reactivateChatRoom(Long chatRoomId);

    /**
     * Obtiene la cantidad de mensajes no leídos en una sala.
     * Diferenciado por cliente vs branch.
     * 
     * @param chatRoomId ID de sala de chat
     * @return Array [unreadByClient, unreadByBranch]
     */
    int[] getUnreadCounts(Long chatRoomId);
}


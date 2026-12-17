package com.vinda.vinda.repository;

import com.vinda.vinda.model.entity.Branch;
import com.vinda.vinda.model.entity.ChatRoom;
import com.vinda.vinda.model.entity.ClientProfile;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;

/**
 * Repositorio para la entidad ChatRoom.
 * 
 * Queries principales:
 * - Obtener chat entre cliente y sucursal
 * - Listar chats de una sucursal (Owner view)
 * - Listar chats de un cliente (Client view)
 * - Chats con mensajes no leídos
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Repository
public interface ChatRoomRepository extends JpaRepository<ChatRoom, Long> {

    /**
     * Encuentra el chat entre un cliente y una sucursal.
     * Query crítico - se ejecuta al abrir chat.
     * Relación 1:1 (cliente, sucursal).
     */
    Optional<ChatRoom> findByClientAndBranch(ClientProfile client, Branch branch);

    /**
     * Encuentra chat por IDs.
     */
    @Query("SELECT cr FROM ChatRoom cr " +
           "WHERE cr.client.id = :clientId AND cr.branch.id = :branchId")
    Optional<ChatRoom> findByClientIdAndBranchId(@Param("clientId") Long clientId,
                                                  @Param("branchId") Long branchId);

    /**
     * Verifica si existe chat entre cliente y sucursal.
     */
    boolean existsByClientAndBranch(ClientProfile client, Branch branch);

    /**
     * Lista todos los chats de una sucursal.
     * Query principal para Owner/Supervisor.
     * Ordenados por actividad reciente (último mensaje).
     * 
     * @param branch Sucursal
     * @return Lista de ChatRoom ordenados por último mensaje
     */
    @Query("SELECT cr FROM ChatRoom cr " +
           "WHERE cr.branch = :branch " +
           "AND cr.isActive = true " +
           "ORDER BY cr.lastMessageAt DESC NULLS LAST")
    List<ChatRoom> findByBranchOrderByLastMessageDesc(@Param("branch") Branch branch);

    /**
     * Lista chats de una sucursal por ID.
     */
    @Query("SELECT cr FROM ChatRoom cr " +
           "WHERE cr.branch.id = :branchId " +
           "AND cr.isActive = true " +
           "ORDER BY cr.lastMessageAt DESC NULLS LAST")
    List<ChatRoom> findByBranchIdOrderByLastMessageDesc(@Param("branchId") Long branchId);

    /**
     * Lista todos los chats de un cliente.
     * Query principal para Cliente.
     * 
     * @param client Cliente
     * @return Lista de ChatRoom del cliente
     */
    @Query("SELECT cr FROM ChatRoom cr " +
           "WHERE cr.client = :client " +
           "AND cr.isActive = true " +
           "ORDER BY cr.lastMessageAt DESC NULLS LAST")
    List<ChatRoom> findByClientOrderByLastMessageDesc(@Param("client") ClientProfile client);

    /**
     * Lista chats de una sucursal con mensajes no leídos.
     * Útil para notificaciones y badges.
     * 
     * @param branch Sucursal
     * @return Lista de ChatRoom con mensajes sin leer
     */
    @Query("SELECT cr FROM ChatRoom cr " +
           "WHERE cr.branch = :branch " +
           "AND cr.unreadByBranch > 0 " +
           "AND cr.isActive = true " +
           "ORDER BY cr.lastMessageAt DESC")
    List<ChatRoom> findByBranchWithUnreadMessages(@Param("branch") Branch branch);

    /**
     * Lista chats de un cliente con mensajes no leídos.
     */
    @Query("SELECT cr FROM ChatRoom cr " +
           "WHERE cr.client = :client " +
           "AND cr.unreadByClient > 0 " +
           "AND cr.isActive = true " +
           "ORDER BY cr.lastMessageAt DESC")
    List<ChatRoom> findByClientWithUnreadMessages(@Param("client") ClientProfile client);

    /**
     * Cuenta chats con mensajes no leídos por sucursal.
     * Útil para badge numérico en UI.
     * 
     * @param branchId ID de la sucursal
     * @return Cantidad de chats con mensajes sin leer
     */
    @Query("SELECT COUNT(cr) FROM ChatRoom cr " +
           "WHERE cr.branch.id = :branchId " +
           "AND cr.unreadByBranch > 0 " +
           "AND cr.isActive = true")
    long countUnreadByBranchId(@Param("branchId") Long branchId);

    /**
     * Cuenta total de mensajes no leídos en una sucursal.
     * Suma de todos los unreadByBranch.
     * 
     * @param branchId ID de la sucursal
     * @return Total de mensajes sin leer
     */
    @Query("SELECT COALESCE(SUM(cr.unreadByBranch), 0) FROM ChatRoom cr " +
           "WHERE cr.branch.id = :branchId " +
           "AND cr.isActive = true")
    long sumUnreadMessagesByBranchId(@Param("branchId") Long branchId);

    /**
     * Cuenta chats activos de una sucursal.
     */
    long countByBranchAndIsActiveTrue(Branch branch);

    /**
     * Cuenta chats activos de un cliente.
     */
    long countByClientAndIsActiveTrue(ClientProfile client);

    /**
     * Lista chats de todas las sucursales de una empresa.
     * Útil para Owner que quiere ver todos los chats de su empresa.
     * 
     * @param companyId ID de la empresa
     * @return Lista de ChatRoom
     */
    @Query("SELECT cr FROM ChatRoom cr " +
           "WHERE cr.branch.company.id = :companyId " +
           "AND cr.isActive = true " +
           "ORDER BY cr.lastMessageAt DESC NULLS LAST")
    List<ChatRoom> findByCompanyIdOrderByLastMessageDesc(@Param("companyId") Long companyId);

    /**
     * Busca chats por nombre de cliente (para búsqueda en panel Owner).
     *
     * @param branchId ID de la sucursal
     * @param clientName Nombre o parte del nombre del cliente
     * @return Lista de ChatRoom
     */
    @Query("SELECT cr FROM ChatRoom cr " +
           "JOIN cr.client c " +
           "WHERE cr.branch.id = :branchId " +
           "AND LOWER(c.fullName) LIKE LOWER(CONCAT('%', :clientName, '%')) " +
           "AND cr.isActive = true " +
           "ORDER BY cr.lastMessageAt DESC NULLS LAST")
    List<ChatRoom> searchByClientName(@Param("branchId") Long branchId,
                                       @Param("clientName") String clientName);

    /**
     * SEC-09: Checks if a user has membership access to a chat room.
     * A user has access if they are either:
     * - The client of the room (cr.client.userAccount.id = :userId), OR
     * - A staff member of the branch's company (has a UserRoleAssignment for that company).
     *
     * Used by WebSocketAuthInterceptor to validate /topic/chat/{roomId} subscriptions.
     *
     * @param roomId ID of the ChatRoom
     * @param userId ID of the UserAccount attempting to subscribe
     * @return true if the user is a member of the chat room
     */
    @Query("SELECT COUNT(cr) > 0 FROM ChatRoom cr " +
           "WHERE cr.id = :roomId " +
           "AND (cr.client.userAccount.id = :userId " +
           "     OR EXISTS (SELECT 1 FROM UserRoleAssignment ura " +
           "                WHERE ura.userAccount.id = :userId " +
           "                AND ura.company.id = cr.branch.company.id " +
           "                AND ura.isActive = true))")
    boolean isUserMemberOfChatRoom(@Param("roomId") Long roomId, @Param("userId") Long userId);
}


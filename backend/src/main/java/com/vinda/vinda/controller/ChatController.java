package com.vinda.vinda.controller;

import com.vinda.vinda.config.JwtUserDetails;
import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.chat.ChatMessageResponseDTO;
import com.vinda.vinda.model.dto.chat.ChatRoomResponseDTO;
import com.vinda.vinda.model.dto.chat.SendMessageRequestDTO;
import com.vinda.vinda.model.entity.*;
import com.vinda.vinda.service.BranchService;
import com.vinda.vinda.service.ChatConfigService;
import com.vinda.vinda.service.ChatService;
import com.vinda.vinda.service.ClientProfileService;
import com.vinda.vinda.service.ProfessionalCompanyAssignmentService;
import com.vinda.vinda.service.ProfessionalProfileService;
import com.vinda.vinda.service.StrikeService;
import com.vinda.vinda.service.UserAccountService;
import com.vinda.vinda.service.UserCompanyContextService;
import com.vinda.vinda.service.UserRoleAssignmentService;
import com.vinda.vinda.service.mapper.ChatMapper;
import com.vinda.vinda.multitenancy.TenantFilterManager;
import com.vinda.vinda.model.enums.NotificationType;
import com.vinda.vinda.model.enums.UserRole;
import com.vinda.vinda.service.RealTimeNotificationService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.ResponseEntity;
import org.springframework.messaging.handler.annotation.DestinationVariable;
import org.springframework.messaging.handler.annotation.MessageMapping;
import org.springframework.messaging.handler.annotation.Payload;
import org.springframework.messaging.simp.SimpMessagingTemplate;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;
import java.util.List;
import java.util.stream.Collectors;

/**
 * Controller para sistema de chat por sucursal.
 * 
 * V14 Refactor (2026-01-14):
 * - Agregada validación multi-tenant en TODOS los endpoints
 * - Valida que branch pertenezca a company del usuario
 * - Previene acceso a chats de otras empresas
 * 
 * @author VINDA Team
 * @since 2026-01-13 (V1.0)
 */
@Slf4j
@RestController
@RequestMapping("/api/chat")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_AUTHENTICATED)
public class ChatController {

    private final ChatService chatService;
    private final ChatMapper chatMapper;
    private final BranchService branchService;
    private final ClientProfileService clientProfileService;
    private final ProfessionalProfileService professionalProfileService;
    private final ProfessionalCompanyAssignmentService assignmentService;
    private final ChatConfigService chatConfigService;
    private final UserCompanyContextService userCompanyContextService;
    private final SecurityUtils securityUtils;
    private final SimpMessagingTemplate messagingTemplate;
    private final UserAccountService userAccountService;
    private final TenantFilterManager tenantFilterManager;
    private final RealTimeNotificationService notificationService;
    private final UserRoleAssignmentService userRoleAssignmentService;
    private final StrikeService strikeService;

    /**
     * Devuelve el estado del chat para una sala: habilitado, en horario, horarios configurados.
     * GET /api/chat/rooms/{roomId}/status
     */
    @GetMapping("/rooms/{roomId}/status")
    public ResponseEntity<java.util.Map<String, Object>> getChatStatus(
            @PathVariable Long roomId,
            Authentication authentication) {
        UserAccount user = getUserFromAuth(authentication);
        ChatRoom room = chatService.getChatRoomById(roomId);
        validateChatRoomAccess(user, room);

        Company roomCompany = room.getBranch().getCompany();
        ChatConfig config = chatConfigService.getOrCreateByCompanyId(roomCompany.getId());

        String tz = strikeService.findPolicyByCompany(roomCompany)
                .map(p -> p.getTimezone()).orElse(null);

        java.util.Map<String, Object> status = new java.util.LinkedHashMap<>();
        status.put("chatEnabled", Boolean.TRUE.equals(config.getChatEnabled()));
        status.put("businessHoursOnly", Boolean.TRUE.equals(config.getBusinessHoursOnly()));
        status.put("withinBusinessHours", config.isWithinBusinessHours(tz));
        status.put("businessHoursStart", config.getBusinessHoursStart() != null ? config.getBusinessHoursStart().toString() : null);
        status.put("businessHoursEnd", config.getBusinessHoursEnd() != null ? config.getBusinessHoursEnd().toString() : null);

        return ResponseEntity.ok(status);
    }

    /**
     * Obtiene o crea una sala de chat entre cliente y sucursal.
     * POST /api/chat/rooms?branchId={id}
     *
     * Cualquier usuario autenticado con ClientProfile puede iniciar un chat
     * con cualquier sucursal activa. No requiere rol en la empresa.
     */
    @PostMapping("/rooms")
    public ResponseEntity<ChatRoomResponseDTO> getOrCreateChatRoom(
            @RequestParam Long branchId,
            Authentication authentication) {
        
        log.debug("Getting or creating chat room for branch {}", branchId);
        
        UserAccount user = getUserFromAuth(authentication);
        Branch branch = branchService.findById(branchId);

        if (!Boolean.TRUE.equals(branch.getIsActive())) {
            return ResponseEntity.notFound().build();
        }

        ChatConfig config = chatConfigService.getOrCreateByCompanyId(branch.getCompany().getId());
        if (!Boolean.TRUE.equals(config.getChatEnabled())) {
            return ResponseEntity.badRequest().build();
        }
        
        ClientProfile client = clientProfileService.findByUserAccountOptional(user)
                .orElseThrow(() -> new com.vinda.vinda.exception.NotFoundException(
                        "El usuario no tiene perfil de cliente"));

        ChatRoom room = chatService.getOrCreateChatRoom(client, branch);
        return ResponseEntity.ok(chatMapper.toDTO(room));
    }

    /**
     * Obtiene todas las salas de chat de una sucursal.
     * GET /api/chat/rooms?branchId={id}
     * 
     * V14: Valida que branch pertenezca a company del usuario
     */
    @GetMapping("/rooms")
    public ResponseEntity<List<ChatRoomResponseDTO>> getChatRooms(
            @RequestParam Long branchId,
            Authentication authentication) {
        
        UserAccount user = getUserFromAuth(authentication);
        Branch branch = branchService.findById(branchId);
        
        if (!Boolean.TRUE.equals(branch.getIsActive())) {
            return ResponseEntity.notFound().build();
        }
        
        Company company = branch.getCompany();
        validateBranchStaffAccess(user, company);
        
        List<ChatRoom> rooms = chatService.getBranchChatRooms(branch);
        List<ChatRoomResponseDTO> dtos = rooms.stream()
                .map(chatMapper::toDTO)
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }

    /**
     * Cuenta mensajes no leídos del cliente autenticado (todos sus chats).
     * GET /api/chat/unread-count/client
     *
     * Endpoint ligero: devuelve solo { "unreadCount": N }.
     * Usado por el badge de la navbar para no traer todos los datos de las salas.
     */
    @GetMapping("/unread-count/client")
    public ResponseEntity<java.util.Map<String, Integer>> getClientUnreadCount(
            Authentication authentication) {

        UserAccount user = getUserFromAuth(authentication);
        ClientProfile client = clientProfileService.findByUserAccountOptional(user)
                .orElseThrow(() -> new com.vinda.vinda.exception.NotFoundException(
                        "El usuario no tiene perfil de cliente"));

        int total = chatService.getClientChatRooms(client).stream()
                .mapToInt(r -> r.getUnreadByClient() != null ? r.getUnreadByClient() : 0)
                .sum();

        return ResponseEntity.ok(java.util.Map.of("unreadCount", total));
    }

    /**
     * Devuelve las branches donde el profesional tiene acceso al chat.
     * GET /api/chat/professional/branches
     *
     * Retorna branches de empresas donde:
     * 1. El profesional tiene asignación activa
     * 2. La empresa tiene professionalChatAccess = true
     */
    @GetMapping("/professional/branches")
    public ResponseEntity<List<java.util.Map<String, Object>>> getProfessionalChatBranches(
            Authentication authentication) {

        UserAccount user = getUserFromAuth(authentication);
        ProfessionalProfile prof = professionalProfileService.findByUserAccount(user);

        List<ProfessionalCompanyAssignment> assignments =
                assignmentService.findActiveByProfessional(prof);

        List<java.util.Map<String, Object>> result = new java.util.ArrayList<>();
        for (ProfessionalCompanyAssignment a : assignments) {
            ChatConfig config = chatConfigService.getOrCreateByCompanyId(a.getCompany().getId());
            if (!Boolean.TRUE.equals(config.getProfessionalChatAccess())) continue;

            if (a.getBranch() != null) {
                result.add(java.util.Map.of(
                        "id", a.getBranch().getId(),
                        "name", a.getBranch().getName(),
                        "companyName", a.getCompany().getName()
                ));
            } else {
                for (Branch b : branchService.findByCompany(a.getCompany())) {
                    if (Boolean.TRUE.equals(b.getIsActive())) {
                        result.add(java.util.Map.of(
                                "id", b.getId(),
                                "name", b.getName(),
                                "companyName", a.getCompany().getName()
                        ));
                    }
                }
            }
        }
        return ResponseEntity.ok(result);
    }

    /**
     * Obtiene todas las salas de chat del cliente autenticado.
     * GET /api/chat/rooms/client
     *
     * IMPORTANTE: debe estar ANTES de /rooms/{roomId} para que Spring no capture
     * "client" como parámetro Long {roomId} → NumberFormatException.
     */
    @GetMapping("/rooms/client")
    public ResponseEntity<List<ChatRoomResponseDTO>> getClientChatRooms(
            Authentication authentication) {

        UserAccount user = getUserFromAuth(authentication);
        ClientProfile client = clientProfileService.findByUserAccountOptional(user)
                .orElseThrow(() -> new com.vinda.vinda.exception.NotFoundException(
                        "El usuario no tiene perfil de cliente"));

        List<ChatRoom> rooms = chatService.getClientChatRooms(client);
        List<ChatRoomResponseDTO> dtos = rooms.stream()
                .map(chatMapper::toDTO)
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }

    /**
     * Obtiene todas las salas de chat de la empresa (todas las sucursales).
     * GET /api/chat/rooms/company
     * Solo owner/supervisor. Vista unificada de chats.
     */
    @GetMapping("/rooms/company")
    public ResponseEntity<List<ChatRoomResponseDTO>> getCompanyChatRooms(
            Authentication authentication) {

        UserAccount user = getUserFromAuth(authentication);
        Company company = userCompanyContextService.getOwnerCompany(user)
                .orElse(null);
        if (company == null) {
            var list = userCompanyContextService.getCompaniesByRole(user, UserRole.SUPERVISOR);
            company = list.isEmpty() ? null : list.get(0);
        }
        if (company == null) {
            return ResponseEntity.status(403).build();
        }

        validateBranchStaffAccess(user, company);

        List<ChatRoom> rooms = chatService.getCompanyChatRooms(company.getId());
        List<ChatRoomResponseDTO> dtos = rooms.stream()
                .map(chatMapper::toDTO)
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }

    /**
     * Obtiene una sala de chat por ID.
     * GET /api/chat/rooms/{roomId}
     */
    @GetMapping("/rooms/{roomId}")
    public ResponseEntity<ChatRoomResponseDTO> getChatRoom(
            @PathVariable Long roomId,
            Authentication authentication) {
        
        UserAccount user = getUserFromAuth(authentication);
        ChatRoom room = chatService.getChatRoomById(roomId);
        
        if (!Boolean.TRUE.equals(room.getBranch().getIsActive())) {
            return ResponseEntity.notFound().build();
        }
        
        validateChatRoomAccess(user, room);
        
        return ResponseEntity.ok(chatMapper.toDTO(room));
    }

    /**
     * Envía un mensaje en una sala de chat.
     * POST /api/chat/rooms/{roomId}/messages
     * 
     * V14: Valida que room pertenezca a company del usuario
     */
    @PostMapping("/rooms/{roomId}/messages")
    public ResponseEntity<ChatMessageResponseDTO> sendMessage(
            @PathVariable Long roomId,
            @Valid @RequestBody SendMessageRequestDTO request,
            Authentication authentication) {
        
        log.debug("Sending message to room {}", roomId);
        
        UserAccount user = getUserFromAuth(authentication);
        ChatRoom room = chatService.getChatRoomById(roomId);
        
        validateChatRoomAccess(user, room);

        ChatConfig msgConfig = chatConfigService.getOrCreateByCompanyId(
                room.getBranch().getCompany().getId());
        if (!Boolean.TRUE.equals(msgConfig.getChatEnabled())) {
            return ResponseEntity.badRequest().build();
        }

        ChatMessage message = chatService.sendMessage(roomId, user, request.getMessageText());

        boolean globalAnon = resolveAnonymousMode(room);
        boolean requesterIsClient = isRequesterTheClient(user, room);
        boolean anon = globalAnon && requesterIsClient;
        String branchName = room.getBranch() != null ? room.getBranch().getName() : null;
        ChatMessageResponseDTO dto = chatMapper.toDTO(message, anon, branchName);

        try {
            messagingTemplate.convertAndSend("/topic/chat/" + roomId, dto);
        } catch (Exception e) {
            log.warn("[ChatController] WebSocket broadcast failed for room {}: {}", roomId, e.getMessage());
        }

        notifyChatRecipients(room, user, request.getMessageText(), globalAnon, branchName);

        return ResponseEntity.ok(dto);
    }

    /**
     * Obtiene los mensajes de una sala de chat.
     * GET /api/chat/rooms/{roomId}/messages
     */
    @GetMapping("/rooms/{roomId}/messages")
    public ResponseEntity<List<ChatMessageResponseDTO>> getMessages(
            @PathVariable Long roomId,
            @RequestParam(required = false) Integer limit,
            @RequestParam(required = false) Integer offset,
            Authentication authentication) {
        
        UserAccount user = getUserFromAuth(authentication);
        ChatRoom room = chatService.getChatRoomById(roomId);
        
        validateChatRoomAccess(user, room);

        boolean anon = resolveAnonymousMode(room) && isRequesterTheClient(user, room);
        String branchName = room.getBranch() != null ? room.getBranch().getName() : null;
        
        List<ChatMessage> messages = chatService.getChatHistory(roomId, limit, offset);
        List<ChatMessageResponseDTO> dtos = messages.stream()
                .map(m -> chatMapper.toDTO(m, anon, branchName))
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }

    /**
     * Marca los mensajes de una sala como leídos.
     * PATCH /api/chat/rooms/{roomId}/mark-read?readBy={CLIENT|BRANCH}
     * 
     * V14: Valida que room pertenezca a company del usuario
     */
    @PatchMapping("/rooms/{roomId}/mark-read")
    public ResponseEntity<Void> markAsRead(
            @PathVariable Long roomId,
            @RequestParam(required = false) String readBy,
            Authentication authentication) {
        
        log.debug("Marking messages as read for room {}", roomId);
        
        UserAccount user = getUserFromAuth(authentication);
        ChatRoom room = chatService.getChatRoomById(roomId);
        
        validateChatRoomAccess(user, room);

        chatService.markAllMessagesAsRead(roomId, user);
        return ResponseEntity.noContent().build();
    }

    // ── WebSocket typing indicator ────────────────────────────────────────────

    @MessageMapping("/chat/{roomId}/typing")
    public void handleTyping(@DestinationVariable Long roomId,
                              @Payload java.util.Map<String, Object> payload,
                              java.security.Principal principal) {
        if (principal == null) return;
        messagingTemplate.convertAndSend("/topic/chat/" + roomId + "/typing", payload);
    }

    /**
     * Soft-delete de un mensaje (solo staff: owner/supervisor).
     * DELETE /api/chat/rooms/{roomId}/messages/{messageId}
     */
    @DeleteMapping("/rooms/{roomId}/messages/{messageId}")
    public ResponseEntity<ChatMessageResponseDTO> deleteMessage(
            @PathVariable Long roomId,
            @PathVariable Long messageId,
            Authentication authentication) {

        UserAccount user = getUserFromAuth(authentication);
        ChatRoom room = chatService.getChatRoomById(roomId);
        validateChatRoomAccess(user, room);

        if (isRequesterTheClient(user, room)) {
            return ResponseEntity.status(403).build();
        }

        ChatMessage deleted = chatService.deleteMessage(roomId, messageId, user);

        boolean anon = resolveAnonymousMode(room) && isRequesterTheClient(user, room);
        String branchName = room.getBranch() != null ? room.getBranch().getName() : null;
        ChatMessageResponseDTO dto = chatMapper.toDTO(deleted, anon, branchName);

        try {
            messagingTemplate.convertAndSend("/topic/chat/" + roomId, dto);
        } catch (Exception e) {
            log.warn("[ChatController] WebSocket broadcast failed for deleted message: {}", e.getMessage());
        }

        return ResponseEntity.ok(dto);
    }

    // ── Helpers ───────────────────────────────────────────────────────────────

    /**
     * Extrae el UserAccount del token JWT.
     * El principal del Authentication es el email (String), no un UserAccount.
     * Los datos de userId viven en JwtUserDetails almacenado en authentication.getDetails().
     */
    private UserAccount getUserFromAuth(Authentication authentication) {
        JwtUserDetails details = (JwtUserDetails) authentication.getDetails();
        return userAccountService.findById(details.getUserId());
    }

    /**
     * Valida que el usuario puede acceder a una sala de chat.
     * Se permite acceso si:
     *  - el usuario ES el cliente propietario de la sala (cliente común), O
     *  - el usuario tiene un rol activo en la empresa de la sucursal (owner/supervisor/profesional).
     *
     * Esto reemplaza el uso directo de validateCompanyAccess, que bloqueaba a clientes
     * porque nunca tienen UserRoleAssignment en la empresa con la que chatean.
     */
    private void validateChatRoomAccess(UserAccount user, ChatRoom room) {
        ClientProfile userClientProfile = clientProfileService.findByUserAccountOptional(user).orElse(null);
        if (userClientProfile != null
                && room.getClient() != null
                && room.getClient().getId().equals(userClientProfile.getId())) {
            return; // es el cliente dueño de la sala
        }

        Company company = room.getBranch().getCompany();

        // Profesional con acceso habilitado en la config de la empresa
        ProfessionalProfile prof = professionalProfileService.findByUserAccountOptional(user).orElse(null);
        if (prof != null) {
            ChatConfig config = chatConfigService.getOrCreateByCompanyId(company.getId());
            if (Boolean.TRUE.equals(config.getProfessionalChatAccess())
                    && assignmentService.isActiveForCompany(prof, company)) {
                tenantFilterManager.enableFilter(company.getId());
                return;
            }
        }

        // Fallback: owner / supervisor
        securityUtils.validateCompanyAccess(user, company);
        tenantFilterManager.enableFilter(company.getId());
    }

    /**
     * Envía notificación in-app de nuevo mensaje al destinatario.
     * Si el sender es el cliente → notifica a owner/supervisors (y prof si tienen acceso).
     * Si el sender es staff → notifica al cliente.
     */
    private void notifyChatRecipients(ChatRoom room, UserAccount sender, String messageText,
                                       boolean anonymousMode, String branchName) {
        try {
            String preview = messageText != null && messageText.length() > 80
                    ? messageText.substring(0, 77) + "…" : messageText;
            String realName = sender.getFullName() != null ? sender.getFullName() : "Alguien";
            String anonName = branchName != null ? "Equipo de " + branchName : "Equipo";

            ClientProfile roomClient = room.getClient();
            boolean senderIsClient = roomClient != null
                    && roomClient.getUserAccount() != null
                    && roomClient.getUserAccount().getId().equals(sender.getId());

            if (senderIsClient) {
                Company company = room.getBranch().getCompany();
                ChatConfig config = chatConfigService.getOrCreateByCompanyId(company.getId());
                var assignments = userRoleAssignmentService.findByCompany(company);
                for (var assignment : assignments) {
                    UserRole role = assignment.getRole();
                    if (role == UserRole.OWNER || role == UserRole.SUPERVISOR) {
                        sendChatNotification(assignment.getUserAccount(), realName, preview,
                                room.getId(), role.name());
                    } else if (role == UserRole.PROFESSIONAL
                            && Boolean.TRUE.equals(config.getProfessionalChatAccess())) {
                        sendChatNotification(assignment.getUserAccount(), realName, preview,
                                room.getId(), role.name());
                    }
                }
            } else if (roomClient != null && roomClient.getUserAccount() != null) {
                String nameForClient = anonymousMode ? anonName : realName;
                sendChatNotification(roomClient.getUserAccount(), nameForClient, preview,
                        room.getId(), "CLIENT");
            }
        } catch (Exception e) {
            log.warn("[ChatController] Error enviando notificación de chat: {}", e.getMessage());
        }
    }

    private void sendChatNotification(UserAccount recipient, String senderName, String preview,
                                       Long roomId, String recipientRole) {
        java.util.Map<String, Object> data = new java.util.HashMap<>();
        data.put("senderName", senderName);
        data.put("preview", preview);
        data.put("roomId", roomId);
        data.put("recipientRole", recipientRole);
        notificationService.createAndSendNotification(recipient, NotificationType.CHAT_NEW_MESSAGE, data);
    }

    private boolean isRequesterTheClient(UserAccount user, ChatRoom room) {
        ClientProfile client = clientProfileService.findByUserAccountOptional(user).orElse(null);
        return client != null
                && room.getClient() != null
                && room.getClient().getId().equals(client.getId());
    }

    private boolean resolveAnonymousMode(ChatRoom room) {
        if (room.getBranch() == null || room.getBranch().getCompany() == null) return false;
        ChatConfig config = chatConfigService.getOrCreateByCompanyId(room.getBranch().getCompany().getId());
        return Boolean.TRUE.equals(config.getAnonymousMode());
    }

    /**
     * Valida que el usuario es staff de la empresa (owner/supervisor/profesional con permiso).
     * Usado para endpoints que listan salas de una sucursal.
     */
    private void validateBranchStaffAccess(UserAccount user, Company company) {
        ProfessionalProfile prof = professionalProfileService.findByUserAccountOptional(user).orElse(null);
        if (prof != null) {
            ChatConfig config = chatConfigService.getOrCreateByCompanyId(company.getId());
            if (Boolean.TRUE.equals(config.getProfessionalChatAccess())
                    && assignmentService.isActiveForCompany(prof, company)) {
                tenantFilterManager.enableFilter(company.getId());
                return;
            }
        }
        securityUtils.validateCompanyAccess(user, company);
        tenantFilterManager.enableFilter(company.getId());
    }

    /**
     * Busca salas de chat por nombre de cliente.
     * GET /api/chat/rooms/search?branchId={id}&name={name}
     */
    @GetMapping("/rooms/search")
    public ResponseEntity<List<ChatRoomResponseDTO>> searchByClientName(
            @RequestParam Long branchId,
            @RequestParam String name,
            Authentication authentication) {
        
        UserAccount user = getUserFromAuth(authentication);
        Branch branch = branchService.findById(branchId);
        
        if (!Boolean.TRUE.equals(branch.getIsActive())) {
            return ResponseEntity.notFound().build();
        }
        
        validateBranchStaffAccess(user, branch.getCompany());
        
        List<ChatRoom> rooms = chatService.searchChatRoomsByClientName(branch, name);
        List<ChatRoomResponseDTO> dtos = rooms.stream()
                .map(chatMapper::toDTO)
                .collect(Collectors.toList());

        return ResponseEntity.ok(dtos);
    }
}

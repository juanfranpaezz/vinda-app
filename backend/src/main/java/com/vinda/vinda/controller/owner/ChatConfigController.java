package com.vinda.vinda.controller.owner;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.chat.ChatConfigResponseDTO;
import com.vinda.vinda.model.dto.chat.UpdateChatConfigRequestDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.service.ChatConfigService;
import com.vinda.vinda.utils.SecurityUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;

import jakarta.validation.Valid;

@RestController
@RequestMapping("/api/owner/chat-config")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_OWNER_OR_SUPERVISOR)
@Tag(name = "Chat Config", description = "Configuración de chat de la empresa")
public class ChatConfigController {

    private final ChatConfigService chatConfigService;
    private final SecurityUtils securityUtils;

    @Operation(summary = "Obtener configuración de chat de la empresa")
    @GetMapping
    public ResponseEntity<ChatConfigResponseDTO> getConfig(Authentication authentication) {
        Company company = securityUtils.getCurrentOwnerCompany();
        return ResponseEntity.ok(chatConfigService.getConfigDTO(company));
    }

    @Operation(summary = "Actualizar configuración de chat")
    @PutMapping
    public ResponseEntity<ChatConfigResponseDTO> updateConfig(
            @Valid @RequestBody UpdateChatConfigRequestDTO dto,
            Authentication authentication) {
        Company company = securityUtils.getCurrentOwnerCompany();
        return ResponseEntity.ok(chatConfigService.updateConfig(company, dto));
    }
}

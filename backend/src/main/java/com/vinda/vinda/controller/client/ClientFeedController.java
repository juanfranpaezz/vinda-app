package com.vinda.vinda.controller.client;

import com.vinda.vinda.config.SecurityRoles;
import com.vinda.vinda.model.dto.company.FeedUpdateDTO;
import com.vinda.vinda.service.ClientFeedService;
import com.vinda.vinda.utils.SecurityUtils;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Feed agregado de novedades para el cliente (Fase 7B).
 * GET /api/client/feed → novedades publicadas de las empresas que el usuario tiene en favoritos.
 */
@Slf4j
@RestController
@RequestMapping("/api/client")
@RequiredArgsConstructor
@PreAuthorize(SecurityRoles.IS_CLIENT)
public class ClientFeedController {

    private final ClientFeedService clientFeedService;
    private final SecurityUtils securityUtils;

    @GetMapping("/feed")
    public ResponseEntity<List<FeedUpdateDTO>> getFeed() {
        Long userId = securityUtils.getCurrentUserId();
        if (userId == null) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        List<FeedUpdateDTO> feed = clientFeedService.getUpdatesFeed(userId);
        return ResponseEntity.ok(feed);
    }
}

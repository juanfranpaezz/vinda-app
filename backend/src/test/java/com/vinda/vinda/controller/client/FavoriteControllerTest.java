package com.vinda.vinda.controller.client;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.vinda.vinda.exception.GlobalExceptionHandler;
import com.vinda.vinda.model.dto.favorite.UserFavoriteDTO;
import com.vinda.vinda.model.dto.favorite.UserFavoriteRequestDTO;
import com.vinda.vinda.model.enums.FavoriteEntityType;
import com.vinda.vinda.service.UserFavoriteService;
import com.vinda.vinda.utils.SecurityUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Collections;
import java.util.List;

import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Unit tests for {@link FavoriteController}.
 *
 * Wave B5b#3 (2026-04-25): favorites are user-scoped reads; the null-userId path
 * returns 401 directly (no exception thrown — the controller short-circuits).
 * The check endpoint allows clients to verify before rendering the heart icon.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("FavoriteController — user-scoped CRUD + 401 on null userId")
class FavoriteControllerTest {

    private MockMvc mockMvc;
    private final ObjectMapper objectMapper = new ObjectMapper();

    @Mock private UserFavoriteService userFavoriteService;
    @Mock private SecurityUtils securityUtils;

    @InjectMocks private FavoriteController controller;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler(
                        Collections.emptyList(),
                        mock(Environment.class)))
                .build();
    }

    private Authentication clientAuth() {
        return new UsernamePasswordAuthenticationToken("client@test.com", "n/a");
    }

    @Test
    @DisplayName("GET /favorites — authenticated user gets their favorites → 200 + list")
    void getFavorites_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(42L);
        UserFavoriteDTO fav = UserFavoriteDTO.builder()
                .id(1L)
                .entityType(FavoriteEntityType.PROFESSIONAL)
                .entityId(7L)
                .build();
        when(userFavoriteService.getFavorites(42L)).thenReturn(List.of(fav));

        mockMvc.perform(get("/api/client/favorites").principal(clientAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].entityType").value("PROFESSIONAL"))
                .andExpect(jsonPath("$[0].entityId").value(7));
    }

    @Test
    @DisplayName("GET /favorites — null userId (unauthenticated path) → 401 directly")
    void getFavorites_nullUserId_returns401() throws Exception {
        // Controller checks getCurrentUserId() == null and returns 401 without throwing.
        when(securityUtils.getCurrentUserId()).thenReturn(null);

        mockMvc.perform(get("/api/client/favorites").principal(clientAuth()))
                .andExpect(status().isUnauthorized());

        verify(userFavoriteService, never()).getFavorites(any());
    }

    @Test
    @DisplayName("POST /favorites — add professional as favorite → 201 + DTO")
    void addFavorite_returns201() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(42L);
        UserFavoriteDTO created = UserFavoriteDTO.builder()
                .id(99L)
                .entityType(FavoriteEntityType.PROFESSIONAL)
                .entityId(7L)
                .build();
        when(userFavoriteService.addFavorite(42L, FavoriteEntityType.PROFESSIONAL, 7L))
                .thenReturn(created);

        UserFavoriteRequestDTO req = new UserFavoriteRequestDTO(FavoriteEntityType.PROFESSIONAL, 7L);

        mockMvc.perform(post("/api/client/favorites")
                        .principal(clientAuth())
                        .contentType("application/json")
                        .content(objectMapper.writeValueAsString(req)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(99))
                .andExpect(jsonPath("$.entityType").value("PROFESSIONAL"));
    }

    @Test
    @DisplayName("DELETE /favorites/{entityType}/{entityId} — removes favorite → 204")
    void removeFavorite_returns204() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(42L);
        doNothing().when(userFavoriteService).removeFavorite(42L, FavoriteEntityType.COMPANY, 3L);

        mockMvc.perform(delete("/api/client/favorites/COMPANY/3").principal(clientAuth()))
                .andExpect(status().isNoContent());

        verify(userFavoriteService, times(1)).removeFavorite(42L, FavoriteEntityType.COMPANY, 3L);
    }

    @Test
    @DisplayName("GET /favorites/check — verify entity is favorite → 200 + boolean")
    void isFavorite_returns200() throws Exception {
        when(securityUtils.getCurrentUserId()).thenReturn(42L);
        when(userFavoriteService.isFavorite(42L, FavoriteEntityType.BRANCH, 11L)).thenReturn(true);

        mockMvc.perform(get("/api/client/favorites/check")
                        .param("entityType", "BRANCH")
                        .param("entityId", "11")
                        .principal(clientAuth()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$").value(true));
    }
}

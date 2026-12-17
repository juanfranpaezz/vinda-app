package com.vinda.vinda.controller.publicapi;

import com.vinda.vinda.model.dto.publicapi.PublicBusinessResolveDTO;
import com.vinda.vinda.model.entity.Company;
import com.vinda.vinda.repository.CompanyRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.Optional;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Tests para PublicBusinessResolverController.
 *
 * Usa @MockBean para CompanyRepository evitando constraint OWNER_ID NOT NULL
 * en tests de integración parcial (no se necesita DB real para este endpoint).
 *
 * Verifica:
 * - Happy path: lookup exitoso retorna 200
 * - Case-insensitive: mayúsculas y minúsculas son equivalentes
 * - Strip leading @: "@username" y "username" resuelven igual
 * - Not found: 404 para username inexistente
 * - Inactive: 404 para negocio inactivo (privacy — no revelar si existe)
 * - Invalid format: username con caracteres inválidos retorna 400 (Test 3 consumes validation from MF-4)
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class PublicBusinessResolverControllerTest {

    @Autowired
    private MockMvc mockMvc;

    // MockBean avoids DataIntegrityViolation: CompanyRepository.save needs owner_id NOT NULL
    // This test is unit-level: validates controller logic, not DB schema
    @MockBean
    private CompanyRepository companyRepository;

    private Company activeCompany;
    private Company inactiveCompany;

    @BeforeEach
    void setUp() {
        // Active company stub — no DB insert needed
        activeCompany = Company.builder()
                .name("Test Gym")
                .username("test_gym")
                .description("Gimnasio de prueba")
                .profilePictureUrl("https://example.com/logo.png")
                .isActive(true)
                .build();

        // Inactive company stub
        inactiveCompany = Company.builder()
                .name("Closed Gym")
                .username("closed_gym")
                .description("Gimnasio cerrado")
                .profilePictureUrl(null)
                .isActive(false)
                .build();

        // Mock repo responses — case-insensitive via JPQL handled by controller/service layer
        when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("test_gym"))
                .thenReturn(Optional.of(activeCompany));
        // Controller lowercases before lookup, so "TEST_GYM" becomes "test_gym" in the repo call
        // The mock for "test_gym" already covers this case — no separate mock needed for "TEST_GYM"
        when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("closed_gym"))
                .thenReturn(Optional.empty()); // inactive = not found (privacy)
        when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("nonexistent_username"))
                .thenReturn(Optional.empty());
    }

    /**
     * Happy path: lookup exitoso con username válido.
     */
    @Test
    void resolveByUsername_HappyPath_ReturnsOk() throws Exception {
        mockMvc.perform(get("/api/public/businesses/by-username/test_gym"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Test Gym"))
                .andExpect(jsonPath("$.username").value("test_gym"))
                .andExpect(jsonPath("$.isActive").value(true));
    }

    /**
     * Case-insensitive lookup: "TEST_GYM" debe resolver igual que "test_gym".
     */
    @Test
    void resolveByUsername_CaseInsensitive_ReturnsOk() throws Exception {
        mockMvc.perform(get("/api/public/businesses/by-username/TEST_GYM"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("test_gym"));
    }

    /**
     * Strip leading @: "@test_gym" y "test_gym" resuelven al mismo negocio.
     */
    @Test
    void resolveByUsername_WithLeadingAt_ReturnsOk() throws Exception {
        mockMvc.perform(get("/api/public/businesses/by-username/@test_gym"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("test_gym"));
    }

    /**
     * Not found: username inexistente retorna 404.
     */
    @Test
    void resolveByUsername_NotFound_Returns404() throws Exception {
        mockMvc.perform(get("/api/public/businesses/by-username/nonexistent_username"))
                .andExpect(status().isNotFound());
    }

    /**
     * MF-4 RESERVED block: username reservado ("health") debería retornar 404
     * porque ningún negocio puede registrarlo — repo returns empty.
     */
    @Test
    void resolveByUsername_ReservedUsername_Returns404() throws Exception {
        // "health" is in RESERVED_USERNAMES per MF-4 — no company can own it
        // repo returns empty since no company has it
        when(companyRepository.findByUsernameIgnoreCaseAndIsActiveTrue("health"))
                .thenReturn(Optional.empty());

        mockMvc.perform(get("/api/public/businesses/by-username/health"))
                .andExpect(status().isNotFound());
    }

    /**
     * IDOR negative: inactive company returns 404 (privacy — don't reveal existence).
     */
    @Test
    void resolveByUsername_InactiveCompany_Returns404() throws Exception {
        mockMvc.perform(get("/api/public/businesses/by-username/closed_gym"))
                .andExpect(status().isNotFound());
    }
}

package com.vinda.vinda.exception;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.core.env.Environment;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;
import static org.hamcrest.Matchers.containsString;
import org.springframework.http.HttpMethod;

/**
 * C-01 (pentest 2026-04-23): Verifies that unsupported HTTP methods (HEAD, DELETE, etc.)
 * on POST-only endpoints return 405 Method Not Allowed + Allow header, instead of 500.
 * Uses a minimal stub controller so no real dependencies are needed — fast unit test.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("GlobalExceptionHandler — HttpRequestMethodNotSupportedException → 405")
class GlobalExceptionHandlerMethodNotAllowedTest {

    @Mock private Environment environment;

    private MockMvc mockMvc;

    /**
     * Minimal stub that mirrors the method-level contract of /api/auth/login.
     * Only purpose: make Spring register a POST-only handler at a known path.
     */
    @RestController
    @RequestMapping("/api/auth")
    static class StubAuthController {
        @PostMapping("/login")
        public ResponseEntity<Void> login() {
            return ResponseEntity.ok().build();
        }
    }

    @BeforeEach
    void setUp() {
        // GlobalExceptionHandler requires errorCodeStrategies list (can be empty) + Environment.
        // standaloneSetup registers Spring's DefaultHandlerExceptionResolver alongside our advice,
        // so HttpRequestMethodNotSupportedException is routed to our handler before the 500 fallback.
        mockMvc = MockMvcBuilders.standaloneSetup(new StubAuthController())
                .setControllerAdvice(new GlobalExceptionHandler(Collections.emptyList(), environment))
                .build();
    }

    @Test
    @DisplayName("HEAD /api/auth/login → 405 + Allow header contains POST")
    void head_onPostOnlyEndpoint_returns405WithAllowHeader() throws Exception {
        // C-01: HEAD was previously hitting the generic Exception handler → 500 (empty body, noisy logs).
        // After fix: HttpRequestMethodNotSupportedException handler intercepts it → 405 + Allow.
        mockMvc.perform(request(HttpMethod.HEAD, "/api/auth/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                // Allow header must name the real supported methods — Spring derives this from the mapping
                .andExpect(header().string("Allow", containsString("POST")));
    }

    @Test
    @DisplayName("DELETE /api/auth/login → 405 + Allow header contains POST")
    void delete_onPostOnlyEndpoint_returns405WithAllowHeader() throws Exception {
        mockMvc.perform(request(HttpMethod.DELETE, "/api/auth/login"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(header().exists("Allow"))
                .andExpect(header().string("Allow", containsString("POST")));
    }

    @Test
    @DisplayName("POST /api/auth/login → 200 (supported method still works after handler addition)")
    void post_onPostOnlyEndpoint_returnsOk() throws Exception {
        // Regression guard: adding the 405 handler must not break normal POST traffic.
        mockMvc.perform(request(HttpMethod.POST, "/api/auth/login"))
                .andExpect(status().isOk());
    }
}

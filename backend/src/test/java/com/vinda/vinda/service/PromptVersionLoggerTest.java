package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.AiPromptVersion;
import com.vinda.vinda.repository.AiPromptVersionRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

/**
 * Unit tests for PromptVersionLogger.
 *
 * Validates:
 * 1. SHA-256 is deterministic: same input always produces same hash.
 * 2. Different inputs produce different hashes.
 * 3. New prompt SHA is persisted (repository.save called).
 * 4. Known prompt SHA is NOT re-persisted (repository.save NOT called).
 * 5. DB failure does not propagate — logPrompt() must never throw.
 * 6. sha256Hex returns expected hex for well-known input.
 *
 * No Spring context needed — pure Mockito unit test.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("PromptVersionLogger — SHA-256 audit trail")
class PromptVersionLoggerTest {

    @Mock
    private AiPromptVersionRepository repository;

    private PromptVersionLogger logger;

    private static final String SOURCE = "VindaAIService#buildSystemPrompt";
    private static final String MODEL = "claude-haiku-4-5-20251001";

    @BeforeEach
    void setUp() {
        logger = new PromptVersionLogger(repository);
    }

    // ── 1. SHA determinism ────────────────────────────────────────────────────

    @Nested
    @DisplayName("SHA-256 determinism")
    class Sha256Tests {

        @Test
        @DisplayName("Same prompt produces identical SHA on repeated calls")
        void samePrompt_producesSameSha() {
            String prompt = "You are a test assistant.";
            String sha1 = logger.sha256Hex(prompt);
            String sha2 = logger.sha256Hex(prompt);

            assertThat(sha1).isEqualTo(sha2);
        }

        @Test
        @DisplayName("Different prompts produce different SHAs")
        void differentPrompts_produceDifferentShas() {
            String sha1 = logger.sha256Hex("Prompt version A");
            String sha2 = logger.sha256Hex("Prompt version B — one character different");

            assertThat(sha1).isNotEqualTo(sha2);
        }

        @Test
        @DisplayName("SHA is 64 hex characters (SHA-256 = 32 bytes = 64 hex chars)")
        void sha_is64HexChars() {
            String sha = logger.sha256Hex("Hello, VINDA!");

            assertThat(sha).hasSize(64);
            // Only lowercase hex characters
            assertThat(sha).matches("[0-9a-f]{64}");
        }

        @Test
        @DisplayName("Well-known SHA-256: empty string produces known digest")
        void emptyString_producesKnownDigest() {
            // SHA-256("") = e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855
            String sha = logger.sha256Hex("");
            assertThat(sha).isEqualTo("e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855");
        }
    }

    // ── 2. New prompt → persisted ─────────────────────────────────────────────

    @Nested
    @DisplayName("New prompt version persistence")
    class NewPromptTests {

        @Test
        @DisplayName("New SHA triggers repository.save with correct fields")
        void newPromptSha_persistsToRepository() {
            String prompt = "Unique system prompt for audit test.";
            when(repository.existsBySha256(anyString())).thenReturn(false);

            logger.logPrompt(SOURCE, MODEL, prompt);

            ArgumentCaptor<AiPromptVersion> captor = ArgumentCaptor.forClass(AiPromptVersion.class);
            verify(repository).save(captor.capture());

            AiPromptVersion saved = captor.getValue();
            assertThat(saved.getSha256()).isEqualTo(logger.sha256Hex(prompt));
            assertThat(saved.getPromptSource()).isEqualTo(SOURCE);
            assertThat(saved.getModel()).isEqualTo(MODEL);
            assertThat(saved.getPromptText()).isEqualTo(prompt);
        }

        @Test
        @DisplayName("logPrompt returns correct SHA-256 of the prompt")
        void logPrompt_returnsShaOfPrompt() {
            String prompt = "Returned SHA must match manual calculation.";
            when(repository.existsBySha256(anyString())).thenReturn(false);

            String returned = logger.logPrompt(SOURCE, MODEL, prompt);

            assertThat(returned).isEqualTo(logger.sha256Hex(prompt));
        }
    }

    // ── 3. Known prompt → NOT re-persisted ───────────────────────────────────

    @Nested
    @DisplayName("Duplicate prompt deduplication")
    class KnownPromptTests {

        @Test
        @DisplayName("Known SHA does NOT trigger repository.save (dedup guard)")
        void knownPromptSha_doesNotCallSave() {
            String prompt = "Already-seen prompt.";
            when(repository.existsBySha256(anyString())).thenReturn(true);

            logger.logPrompt(SOURCE, MODEL, prompt);

            verify(repository, never()).save(any());
        }

        @Test
        @DisplayName("SHA is still returned correctly even when prompt already known")
        void knownPrompt_stillReturnsSha() {
            String prompt = "Already-known prompt, SHA still correct.";
            when(repository.existsBySha256(anyString())).thenReturn(true);

            String returned = logger.logPrompt(SOURCE, MODEL, prompt);

            assertThat(returned).isEqualTo(logger.sha256Hex(prompt));
        }
    }

    // ── 4. DB failure resilience ──────────────────────────────────────────────

    @Nested
    @DisplayName("DB failure resilience — logPrompt must never throw")
    class ResilienceTests {

        @Test
        @DisplayName("Repository.save failure is swallowed — no exception propagates")
        void repositorySaveFailure_doesNotThrow() {
            String prompt = "Prompt when DB is down.";
            when(repository.existsBySha256(anyString())).thenReturn(false);
            when(repository.save(any())).thenThrow(new RuntimeException("DB connection lost"));

            // Must NOT throw — audit failure cannot break the AI request path
            org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                    () -> logger.logPrompt(SOURCE, MODEL, prompt)
            );
        }

        @Test
        @DisplayName("Repository.existsBySha256 failure is swallowed — no exception propagates")
        void repositoryExistsFailure_doesNotThrow() {
            String prompt = "Prompt when DB check fails.";
            when(repository.existsBySha256(anyString())).thenThrow(new RuntimeException("timeout"));

            org.junit.jupiter.api.Assertions.assertDoesNotThrow(
                    () -> logger.logPrompt(SOURCE, MODEL, prompt)
            );
        }
    }
}

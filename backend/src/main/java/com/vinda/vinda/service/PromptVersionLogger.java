package com.vinda.vinda.service;

import com.vinda.vinda.model.entity.AiPromptVersion;
import com.vinda.vinda.repository.AiPromptVersionRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

/**
 * Audit trail for AI system prompts.
 *
 * On every AI call, computes SHA-256 of the rendered system prompt and:
 * 1. Logs: INFO prompt_sha={hex} source={source} model={model} request_id={uuid}
 * 2. Persists a new row to ai_prompt_versions if this SHA has never been seen before.
 *
 * DESIGN INTENT (Day 29-5): when a prompt changes in code, the SHA changes.
 * Correlating log timestamps (SHA switch moment) with error rates answers
 * "did this regression start after the last prompt deploy?"
 *
 * NO behavior change to the AI: this class is a pure side-effect logger.
 * It does NOT modify the prompt or affect the Anthropic API call.
 *
 * Transaction isolation: REQUIRES_NEW so a DB failure here never rolls back
 * the caller's transaction (the AI call must succeed even if audit persistence fails).
 *
 * @since 2026-05-06 (quick-win Day 29-5, SHA256 audit trail)
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PromptVersionLogger {

    private final AiPromptVersionRepository repository;

    /**
     * Compute SHA-256 of the system prompt, emit a log line, and persist a new audit
     * record if this prompt version has never been seen before.
     *
     * @param promptSource human-readable label (e.g. "VindaAIService#buildSystemPrompt")
     * @param model        Anthropic model identifier (e.g. "claude-haiku-4-5-20251001")
     * @param systemPrompt the fully-rendered system prompt text
     * @return SHA-256 hex string (useful for callers that want to include it in their own logs)
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public String logPrompt(String promptSource, String model, String systemPrompt) {
        String sha = sha256Hex(systemPrompt);
        String requestId = UUID.randomUUID().toString().substring(0, 8); // short ID for log correlation

        // Structured log: every AI call emits this line regardless of whether it is a new prompt.
        // Parsing: grep "prompt_sha=" in application logs to build a SHA timeline.
        log.info("[PromptAudit] prompt_sha={} source={} model={} request_id={}",
                sha, promptSource, model, requestId);

        try {
            // Only write to DB on first observation of this SHA — avoids write amplification.
            // The unique constraint on sha256 is the hard guard; existsBySha256 avoids the exception
            // on the common path (same prompt used thousands of times).
            if (!repository.existsBySha256(sha)) {
                AiPromptVersion version = AiPromptVersion.builder()
                        .sha256(sha)
                        .promptSource(promptSource)
                        .model(model)
                        .promptText(systemPrompt)
                        .build();
                repository.save(version);
                log.info("[PromptAudit] NEW prompt version persisted sha={} source={}", sha, promptSource);
            }
        } catch (Exception e) {
            // Non-fatal: audit failure must never break the AI request path.
            // Race condition on concurrent first-call: unique constraint violation is harmless here.
            log.warn("[PromptAudit] Could not persist prompt version sha={} reason={}", sha, e.getMessage());
        }

        return sha;
    }

    /**
     * Computes SHA-256 of the input string (UTF-8 encoded) and returns lowercase hex.
     * Same input always produces same output — deterministic by design for audit correlation.
     *
     * Package-private for testing without Spring context.
     */
    String sha256Hex(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hashBytes = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hashBytes);
        } catch (NoSuchAlgorithmException e) {
            // SHA-256 is mandatory in every Java SE implementation — this should never happen.
            throw new IllegalStateException("SHA-256 not available in JVM", e);
        }
    }
}

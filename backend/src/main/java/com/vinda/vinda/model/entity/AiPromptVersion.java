package com.vinda.vinda.model.entity;

import jakarta.persistence.*;
import lombok.*;

import java.time.LocalDateTime;

/**
 * Audit record for a unique AI system prompt version.
 *
 * One row per distinct SHA-256 hash. When the system prompt changes (new code deployed
 * or config updated), the SHA changes and a new row is inserted with the full prompt text.
 * This allows correlating prompt changes with behavioral regressions post-deploy.
 *
 * Architecture note: NOT tenant-scoped. The system prompt template is shared code — it is
 * parameterised at runtime with company data, but the structural template itself is global.
 * The sha256 is computed on the fully-rendered prompt (including injected company data),
 * so it captures both code changes AND data-driven variations.
 *
 * No Flyway: schema managed by Hibernate ddl-auto (dev only).
 *
 * @since 2026-05-06 (audit-trail quick-win, Day 29-5)
 */
@Entity
@Table(
    name = "ai_prompt_versions",
    indexes = {
        @Index(name = "idx_ai_prompt_sha256", columnList = "sha256", unique = true),
        @Index(name = "idx_ai_prompt_created_at", columnList = "created_at")
    }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class AiPromptVersion {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /**
     * SHA-256 hex digest of the fully-rendered system prompt.
     * Unique constraint enforces one row per distinct prompt content.
     */
    @Column(name = "sha256", nullable = false, length = 64, unique = true)
    private String sha256;

    /**
     * Human-readable label for WHERE this prompt is used.
     * Examples: "VindaAIService#buildSystemPrompt", "OnboardingAIService#buildOnboardingSystemPrompt"
     */
    @Column(name = "prompt_source", nullable = false, length = 100)
    private String promptSource;

    /**
     * Anthropic model identifier used with this prompt.
     * Needed because the same prompt on a different model may behave differently.
     */
    @Column(name = "model", nullable = false, length = 60)
    private String model;

    /**
     * Full prompt text — stored for reference so devs can diff across versions.
     * TEXT type to handle prompts > 255 chars (all current prompts are 3K-5K chars).
     */
    @Column(name = "prompt_text", nullable = false, columnDefinition = "TEXT")
    private String promptText;

    /**
     * Timestamp of first observation of this SHA. Does NOT update on repeated calls
     * with the same prompt (unique constraint skips duplicates).
     */
    @Column(name = "created_at", nullable = false)
    private LocalDateTime createdAt;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}

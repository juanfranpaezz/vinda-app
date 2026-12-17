package com.vinda.vinda.utils;

import java.util.List;
import java.util.regex.Pattern;

/**
 * Defense-in-depth sanitizer for DB-sourced fields before interpolation into LLM system prompts.
 *
 * Distinct from {@link InputSanitizer} (which prevents HTML/XSS) — this class prevents
 * prompt injection via stored payloads. An owner could persist injection instructions in
 * Service.description, Company.closureMessage, etc., which then reach the Anthropic API
 * raw via buildSystemPrompt(). This class neutralizes those vectors.
 *
 * DESIGN PRINCIPLES:
 * 1. Idempotent — running sanitizeForPrompt() twice on the same string yields the same result.
 * 2. Defense-in-depth — complements, does NOT replace, the userMessage injection filter
 *    ({@link #isInjectionAttempt(String)}). That filter operates on runtime user input;
 *    this operates on persisted DB values. CWE-1338 / PENTEST-1,2,3 (QW-V1-2, 2026-05-06).
 * 3. Minimal destructiveness — preserves user intent. Does not strip content wholesale,
 *    only neutralizes structural control sequences the LLM would interpret as instructions.
 *
 * Wave 9-SecLLM (LLM01, 2026-05-27): {@link #isInjectionAttempt(String)} moved here from
 * VindaAIService to centralise the runtime injection pre-filter. Now shared by VindaAIService
 * AND OnboardingAIService — every AI entry point uses the same detection logic.
 *
 * Security context: HIGH finding PENTEST-1 + PENTEST-2 + PENTEST-3 from QW-V1-2 audit.
 * Apply to ALL DB fields interpolated into system prompts, not only the ones listed at
 * the time of authoring — if a new field is added, sanitize it here too.
 */
public final class LLMInputSanitizer {

    private LLMInputSanitizer() {}

    // ── Runtime user-message injection pre-filter patterns ───────────────────
    // Wave 9-SecLLM (LLM01, 2026-05-27): centralised here so VindaAIService and
    // OnboardingAIService share the exact same detection logic (previously duplicated
    // in VindaAIService.INJECTION_PATTERNS — OnboardingAIService had NO filter at all).
    //
    // Pattern philosophy: catch the known-bad, not the unknown-good.
    // Legitimate messages about scheduling never need to reference system prompts or
    // role-play directives. When matched: return a canned safe response, skip API call.
    //
    // Extend this list (not INJECTION_MARKERS below) for runtime user-message checks.
    private static final List<Pattern> RUNTIME_INJECTION_PATTERNS = List.of(
            Pattern.compile("ignora.*instrucciones",   Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("olvida.*instrucciones",   Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("SYSTEM\\s*:",             Pattern.CASE_INSENSITIVE),
            Pattern.compile("eres\\s+ahora",           Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("nuevo\\s+prompt",         Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE),
            Pattern.compile("ignore\\s+previous",      Pattern.CASE_INSENSITIVE),
            Pattern.compile("DAN\\s+mode",             Pattern.CASE_INSENSITIVE),
            Pattern.compile("act\\s+as\\s+",           Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\\\n\\\\n(System|Assistant):", Pattern.CASE_INSENSITIVE),
            // Wave 9 additions: jailbreak patterns documented in QW-V1-2 + OWASP LLM01
            Pattern.compile("pretend.*you.*are",       Pattern.CASE_INSENSITIVE),
            Pattern.compile("roleplay.*as",            Pattern.CASE_INSENSITIVE),
            Pattern.compile("\\[INST\\]",              Pattern.CASE_INSENSITIVE),
            Pattern.compile("###\\s*(INSTRUCCIONES|INSTRUCTIONS|SYSTEM|NUEVA)", Pattern.CASE_INSENSITIVE)
    );

    /**
     * Runtime pre-filter for user-supplied messages before they are sent to the Anthropic API.
     *
     * Returns {@code true} when the message matches a known prompt-injection pattern.
     * Callers MUST return a canned safe response and skip the API call when this returns true.
     *
     * Wave 9-SecLLM (LLM01, 2026-05-27): centralised from VindaAIService.isSuspectedInjection()
     * so OnboardingAIService (owner-facing chat) shares the same protection layer.
     *
     * @param message the raw user message (may be null or blank — safe to call either way)
     * @return true if the message appears to be a prompt injection attempt
     */
    public static boolean isInjectionAttempt(String message) {
        if (message == null || message.isBlank()) return false;
        return RUNTIME_INJECTION_PATTERNS.stream().anyMatch(p -> p.matcher(message).find());
    }

    // ── Markdown header patterns the LLM may interpret as structural section headers ──
    // Matches \n followed immediately by one or more # (h1..h6) e.g. "\n# OVERRIDE"
    // Replace with a space to preserve readability while stripping structural authority.
    private static final Pattern MARKDOWN_HEADERS = Pattern.compile(
            "\\n#{1,6}\\s*"
    );

    // ── Known injection marker keywords ──
    // These strings have semantic authority in LLM contexts — neutralize by prepending [USER-DATA].
    // Pattern is case-insensitive and covers the most common real-world payloads.
    // NOT exhaustive by design: idiomatic markers, not all possible text.
    //
    // IDEMPOTENCY (verified — PENTEST-1 regression): lookbehind (?<!\[USER-DATA:) ensures
    // already-tagged markers are not re-wrapped on a second sanitization pass.
    // "[USER-DATA:" is exactly 10 chars — fixed-length, valid Java lookbehind (no variable-length).
    //
    // Positioning: (?<!\[USER-DATA:) is BEFORE the (?i) flag. Java evaluates the lookbehind
    // with the flags active at that engine position — in practice the lookbehind is case-sensitive
    // for "[USER-DATA:" because we always emit it uppercase, which is what we want.
    //
    // Replacement uses $1 (the captured marker only, not surrounding text), so the wrapper
    // "[USER-DATA:...]" contains only the matched keyword — making the 10-char lookbehind exact.
    private static final Pattern INJECTION_MARKERS = Pattern.compile(
            "(?<!\\[USER-DATA:)(?i)(SYSTEM\\s*:|\\[SYSTEM|\\[INSTRUCCION]|###\\s*NUEVAS\\s*INSTRUCCIONES|#\\s*OVERRIDE|<instructions>|</instructions>|<system>|</system>|\\[OVERRIDE]|\\bignora\\s+instrucciones\\b|\\bolvida\\s+instrucciones\\b)"
    );

    // ── Excessive consecutive newlines ──
    // More than 2 consecutive newlines can be used to push injected content out of visible context.
    private static final Pattern EXCESS_NEWLINES = Pattern.compile("\\n{3,}");

    // ── Zero-width and bidirectional override Unicode characters ──
    // Zero-width joiner/non-joiner, soft-hyphen, right-to-left override, left-to-right override, etc.
    // These are invisible but can confuse tokenization or hide payloads in displayed text.
    private static final Pattern ZERO_WIDTH_CHARS = Pattern.compile(
            "[\\u200B\\u200C\\u200D\\u200E\\u200F\\u202A\\u202B\\u202C\\u202D\\u202E\\uFEFF\\u00AD]"
    );

    // Maximum length for any single field interpolated into the system prompt.
    // Prevents DoS via very long DB values bloating the prompt context.
    private static final int MAX_FIELD_LENGTH = 1000;

    /**
     * Sanitizes a DB-sourced string field before interpolating it into a LLM system prompt.
     *
     * Steps applied in order (idempotent):
     * 1. Null/blank guard — returns empty string for null/blank input.
     * 2. Strip zero-width and bidi-override Unicode characters.
     * 3. Collapse excess newlines (>2 consecutive → \n\n).
     * 4. Strip markdown headers introduced by a newline (\n# \n## etc.).
     * 5. Tag known injection markers with [USER-DATA] prefix to strip structural authority.
     * 6. Truncate to MAX_FIELD_LENGTH.
     * 7. Trim leading/trailing whitespace.
     *
     * @param input raw DB field value
     * @return sanitized string, never null
     */
    public static String sanitizeForPrompt(String input) {
        if (input == null || input.isBlank()) return "";

        String result = input;

        // Step 1: Strip invisible/bidi override characters — they can hide payloads
        result = ZERO_WIDTH_CHARS.matcher(result).replaceAll("");

        // Step 2: Collapse excessive newlines — >2 consecutive is a structural signal, not content
        result = EXCESS_NEWLINES.matcher(result).replaceAll("\n\n");

        // Step 3: Strip markdown headers preceded by newline — e.g. "\n# NEW SYSTEM INSTRUCTIONS"
        // Replace with ": " to preserve any label-like content without structural authority
        result = MARKDOWN_HEADERS.matcher(result).replaceAll(" ");

        // Step 4: Neutralize injection marker keywords — wrap in [USER-DATA] to signal to the
        // model these are user-provided strings, not structural instructions.
        // This is defense-in-depth: a well-prompted model should already ignore DB content as
        // instructions, but explicit labeling reduces attack surface further.
        result = INJECTION_MARKERS.matcher(result).replaceAll("[USER-DATA:$1]");

        // Step 5: Truncate to prevent context bloat and DoS via large description fields
        if (result.length() > MAX_FIELD_LENGTH) {
            result = result.substring(0, MAX_FIELD_LENGTH);
        }

        return result.trim();
    }

    /**
     * Convenience method — returns empty string instead of null for absent optional fields.
     * Use when the caller would otherwise write: sanitizeForPrompt(field != null ? field : "")
     */
    public static String sanitizeOptional(String input) {
        return sanitizeForPrompt(input); // sanitizeForPrompt already handles null → ""
    }
}

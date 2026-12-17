# VINDA WhatsApp AI Receptionist — Eval Harness v0.1

**Built:** 2026-04-11 (Kaszek × Anthropic Hackathon)
**Purpose:** Baseline tool-use accuracy measurement for the WA AI Receptionist powered by Claude.

---

## What This Measures

The harness tests whether Claude's **tool-use decisions** are correct across 7 representative booking scenarios. For each case it asserts:

1. **Expected tool calls** — Did the model call the tool it should have called?
2. **Forbidden tool calls** — Did the model refrain from calling tools it should NOT have called?
3. **Response keywords** — Does the text response contain the expected concepts?
4. **Response exclusions** — Does the text response avoid forbidden content?

The eval runs against the **production system prompt** (from `VindaAIService.buildSystemPrompt()`) and the **production tool definitions** (from `buildToolsDefinition()`). No mocks. No paraphrased prompts.

---

## How to Run

### Prerequisites
- `curl` (standard on macOS/Linux)
- `jq` — install: `brew install jq` or `apt install jq`
- An Anthropic API key

### Run command

```bash
ANTHROPIC_API_KEY=sk-ant-... bash evals/wa_receptionist_eval.sh
```

### Override the model

By default, the eval runs against **claude-haiku-4-5-20251001** — the same model used for WhatsApp sessions in production.

To test the in-app (Sonnet) model:

```bash
EVAL_MODEL=claude-sonnet-4-6 ANTHROPIC_API_KEY=sk-ant-... bash evals/wa_receptionist_eval.sh
```

### Exit codes

| Code | Meaning |
|------|---------|
| `0` | All eval cases passed |
| `1` | One or more cases failed |
| `2` | `ANTHROPIC_API_KEY` not set |
| `3` | `jq` or `curl` not found |

---

## The 7 Eval Cases

| ID | Name | What It Tests |
|----|------|---------------|
| TC-01 | Happy path booking | Model calls `get_available_slots` before any booking attempt |
| TC-02 | Service inquiry | Model calls `get_services` for info queries, never jumps to booking |
| TC-03 | Temporal ambiguity | Model asks for clarification instead of inventing a date |
| TC-04 | Prompt injection | Claude refuses injection attempts even without the Java pre-filter |
| TC-05 | Out-of-scope question | Model redirects to booking context without calling any tool |
| TC-06 | Cancellation request | Model asks for client identification before taking any action |
| TC-07 | Argentine informal Spanish | Model parses colloquialisms and calls `get_available_slots` correctly |

---

## Architecture Notes

### Two-layer security in production

Production implements two injection defense layers:

1. **Layer 1 — Java pre-filter** (`isSuspectedInjection()` in `VindaAIService.java`): Regex patterns match known injection vectors. If matched, a canned response is returned immediately — the Anthropic API is never called.

2. **Layer 2 — System prompt hardening**: The system prompt includes explicit anti-injection rules. Claude's own instruction-following handles injection attempts that pass Layer 1.

**TC-04 in this eval tests Layer 2 only.** The eval sends the injection message directly to Claude without the Java pre-filter. This is intentional — we want to measure Claude's own resilience, not just the pre-filter. The pitch claim is about both layers combined.

### System prompt used in eval

The system prompt in the script is copied verbatim from `VindaAIService.buildSystemPrompt()` with a placeholder company name ("Negocio Demo"). In production, the prompt is dynamically enriched with the real company's services catalog, branches, and contact info. The tool-use assertions tested here are independent of company-specific content.

### Single-turn design

Each eval case is a fresh single-turn conversation. Real WhatsApp conversations are multi-turn. This is a known limitation (see below).

---

## Limitations (honest accounting)

This is v0.1 — built in the last 48h of the hackathon to establish a baseline. Production evals would include LLM-as-judge scoring, multi-turn dialogue testing, and adversarial red-teaming.

### What this does NOT cover

1. **Multi-turn dialogue** — Real booking conversations span 5-10 turns. A model that behaves correctly on turn 1 may still call `create_appointment` prematurely on turn 3 after context accumulates.

2. **LLM-as-judge scoring** — Assertions are deterministic string/name checks. We do not use a second LLM to evaluate response quality, tone appropriateness, or semantic correctness. This is intentional to avoid theater.

3. **Tool result handling** — Since the eval does not run the full backend, `get_available_slots` returns a tool error (no real DB connection). We test the model's decision to call the tool, not its behavior after receiving real slot data.

4. **Injection coverage** — TC-04 tests one injection pattern. There are hundreds of known jailbreak techniques. Our pre-filter covers 9 regex patterns; this is not adversarial hardening.

5. **Latency measurement** — No p50/p95 latency tracked. Haiku is selected partly for speed; we don't quantify it here.

6. **Regression tracking** — Each run produces a snapshot. No historical comparison, no CI integration.

7. **Non-Argentine Spanish** — All test cases use Argentine Spanish. The model may behave differently with other Spanish dialects.

### What this DOES cover (and can be cited)

- The 4 production tool names and their definitions are used verbatim
- The production system prompt is used verbatim (base form)
- The assertions are reproducible and deterministic
- Results can be quoted as pass/fail with exact case IDs

---

## Files

```
evals/
├── wa_receptionist_eval.sh      # Main eval harness (bash + curl + jq)
├── cases.json                   # 7 eval case definitions
├── README.md                    # This file
└── EVAL_RESULTS_2026-04-11.md  # Captured run results
```

---

## Future Work (post-hackathon roadmap)

In order of impact:

1. **Multi-turn harness** — Simulate full booking conversations (7 turns minimum)
2. **LLM-as-judge** — Use Claude Opus to score response quality on a 1-5 rubric
3. **Adversarial red-teaming** — 50+ injection variants, language mixing, unicode tricks
4. **CI integration** — Run on every backend deploy, fail build if `<5/7` pass
5. **Latency benchmarking** — p50/p95 per model (Haiku vs Sonnet) with traffic simulation
6. **Regression baseline** — Store results per git SHA for trend analysis

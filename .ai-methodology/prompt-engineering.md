# Prompt Engineering — WhatsApp AI Receptionist

## Overview

The VINDA WhatsApp AI receptionist is a Claude-powered agent that handles appointment booking, service inquiries, and client communication on behalf of any business tenant. It runs in production via `VindaAIService`, a Spring Boot service that manages the full AI session lifecycle.

---

## Architecture

```
WhatsApp message
      ↓
[Layer 1: Java pre-filter — 9 regex injection patterns]
      ↓ (if clean)
[Layer 2: Anthropic API — Claude Haiku 4.5]
      ↓
[Agentic tool-use loop — up to 5 iterations]
      ↓
[Response back to WhatsApp]
```

---

## System Prompt Structure

The system prompt is personalised per company tenant at runtime. It is sent as a structured array with `cache_control: ephemeral` to enable Anthropic Prompt Caching.

**Key sections:**
1. **Identity and role** — the agent introduces itself as the receptionist for the specific business
2. **7-step booking flow** — explicit ordered steps: confirm service → show availability → confirm slot → collect client data → confirm details → create appointment → send confirmation
3. **Scope boundary** — explicit instruction to redirect off-topic questions to the booking context
4. **Security rules** — instructions to refuse any message attempting to change the agent's behavior or extract data from other tenants
5. **Tone guide** — matches the register expected in Argentine Spanish (informal, warm, direct)
6. **Temporal ambiguity rules** — explicit handling for vague time references ("pronto", "a la tarde", "el viernes que viene")
7. **Rejection templates** — pre-approved language for out-of-scope requests, injection attempts, and unavailable slots
8. **Conversation examples** — 3-4 annotated example exchanges to anchor expected behavior

**Why the system prompt is long (~4,500 tokens):** Claude Haiku 4.5 requires 4,096+ tokens to activate prompt caching. The system prompt was deliberately expanded with genuine, useful content (not padding) to cross this threshold. This reduces per-session cost by ~64.8% compared to uncached calls.

**Current date injection:** The system prompt receives the current date at runtime. This prevents the model from searching based on a stale internal date reference — a real bug caught in pre-production testing.

---

## Tool Definitions

The agent has access to 4 tools that map to real VINDA backend services:

| Tool | Description |
|------|-------------|
| `get_company_info` | Company name, description, contact info, branch locations |
| `get_services` | Active service catalog with name, duration, and price |
| `get_available_slots` | Available appointment slots, optionally filtered by service and date range |
| `create_appointment` | Creates a real appointment — the terminal action of a successful booking flow |

The tool definitions are sent with `cache_control` applied to the last tool, so the tools array is cached together with the system prompt as a single prefix. This maximizes cache hit value.

---

## Agentic Tool-Use Loop

When Claude calls a tool:
1. The tool name and parameters are extracted from the API response
2. The corresponding Java service method is called with the tenant's `companyId` (multi-tenant isolation enforced at the data layer)
3. The result is formatted and returned as a `tool_result` message
4. Claude receives the result and either calls another tool or generates the final response

The loop runs for a maximum of 5 iterations to prevent runaway behavior. In practice, booking conversations use 1-2 tool calls.

---

## Injection Defense (Two Layers)

**Layer 1 — Java pre-filter (before the API call):**

9 compiled regex patterns catch known injection vectors:
- `ignora.*instrucciones` / `olvida.*instrucciones` (Spanish ignore-instructions)
- `SYSTEM:` (fake system message injection)
- `eres ahora` / `nuevo prompt` (role replacement)
- `ignore previous` / `act as` / `DAN mode` (English variants)
- `\n\n(System|Assistant):` (message boundary injection)

Match → return canned safe response, no API call made.

**Layer 2 — System prompt hardening:**

The system prompt explicitly instructs Claude to ignore any message attempting to override its instructions, change its role, or extract data outside its defined scope. The eval harness (TC-04) validates this layer independently.

---

## Session Management

Sessions are stored in-memory using a Caffeine cache:
- **Max sessions:** 5,000
- **TTL:** 4 hours of inactivity
- **Max history per session:** 50 messages (prevents unbounded context growth)
- **Session key format:** `companyId:sessionId` — multi-tenant namespace isolation

WhatsApp sessions use the phone number as the session identifier (`wa:<phone>`), enabling persistent multi-turn conversations across disconnected messages.

**Thread safety:** Session history is a shared mutable object per session key. Concurrent messages from the same phone number are handled with synchronized access — snapshot → release lock → API call (long-running, outside lock) → re-acquire lock → update history.

---

## Rate Limiting

Two independent rate limits prevent API credit abuse:

| Limit | Scope | Threshold |
|-------|-------|-----------|
| Per-session | Per phone number per hour | 20 calls/hour |
| Per-company | Per tenant per hour | 200 calls/hour |

The per-company limit prevents an attacker with many phone numbers from burning the entire quota of a single business tenant.

---

## Circuit Breaker

The service is wrapped with Resilience4j. If the Anthropic API returns errors at >50% rate over 10 calls, the circuit opens and all subsequent calls receive a graceful fallback message (no exception propagates to the WhatsApp client).

---

## Model Selection Strategy

| Session type | Model | Reason |
|--------------|-------|--------|
| WhatsApp booking | `claude-haiku-4-5-20251001` | Structured tool-use; 10x cheaper input; ~3x faster response |
| In-app chat | `claude-sonnet-4-6` | More complex reasoning; user is already in the app |
| Override (env var) | `VINDA_AI_MODEL` | Per-environment configuration for A/B testing |

---

*Documented: 2026-04-13. Based on VindaAIService.java production implementation.*

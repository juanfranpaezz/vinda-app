# Multi-Agent Architecture

## Overview

VINDA is developed using a fleet of 9 specialized Claude agents coordinated by an orchestrator. Each agent has a defined role, a defined scope, and a defined set of IAPI REC phases it is responsible for.

This is not "ask AI to write code." It is a structured multi-agent system with clear ownership boundaries, cross-agent review, lifecycle monitoring, and a feedback loop that converts incidents into protocol rules.

---

## The Agent Fleet

| Agent | Role | Model | IAPI REC phases |
|-------|------|-------|-----------------|
| **Orchestrator** | Dispatches agents, communicates with founder, never implements | Sonnet | — |
| **@code** | Backend (Spring Boot), frontend (React), E2E tests (Playwright) | Sonnet | Full loop (I→A→P→I→R→E→C) |
| **@mobile** | React Native mobile app | Sonnet | Full loop |
| **@security** | Security hardening, OWASP, auth flows | Opus | Full loop, always |
| **@pentester** | Offensive testing, attack simulation, vulnerability validation | Opus | Full loop, always |
| **@empresarial** | Business analysis, pricing, market research, GTM | Opus | I→A→P→E |
| **@investigation** | Internet research, competitor intel, source verification | Opus | I→A (no implementation) |
| **@protocoler** | Protocol rules, agent optimization, methodology updates | Opus | I→A→P→I |
| **@secretary** | Batch management, context shielding, agent lifecycle | Sonnet | — |

**Model rationale:** Opus for analysis and architecture (more reasoning); Sonnet for implementation (faster, more cost-effective for deterministic tasks).

---

## Scope Boundaries

Hard rules enforced across all sessions:
- `@code` never touches `mobile/` (owned by `@mobile`)
- No agent touches credentials, API keys, or `.env` files
- No agent commits or pushes to git without explicit founder request
- Security-sensitive changes always go through `@security` cross-review before DONE

---

## The Secretary Pattern (Context Shielding)

**Problem:** The orchestrator's context window fills rapidly when managing multiple agents. Reading agent outputs, updating the tracker, and briefing new agents consumes ~25K tokens for a 4-agent batch. When the context window compacts, all in-process subagents die.

**Solution:** The secretary agent absorbs all lifecycle overhead.

```
Founder request
      ↓
[Orchestrator: classifies task, creates batch brief]
      ↓
[@secretary: dispatches workers, monitors health, handles retries]
      ↓
[Worker agents: @code, @security, @investigation, etc.]
      ↓
[@secretary: writes compressed summary to output file]
      ↓
[Orchestrator: reads ONLY the summary (~500 tokens)]
```

**Result:** The orchestrator uses ~3K tokens for a 4-agent batch instead of ~25K tokens. The founder's messages are never delayed by agent management overhead.

**Secretary limits:** Max 3 worker agents simultaneously. Queue excess tasks. Never 4+ agents in any configuration.

---

## Agent Lifecycle Management

Every agent session is tracked in a persistent tracker file. Lifecycle hooks log start and stop events automatically.

**Dead agent detection:**
- An agent with zero output bytes after 5 minutes → WARNING
- An agent with zero output bytes after 10 minutes → STUCK — terminate and re-queue
- An agent with a START log entry but no matching STOP after 10 minutes → DEAD — re-dispatch

On stuck detection: analyze why before relaunching. Never relaunch with the same brief. If the same agent gets stuck on the same task twice, the brief is wrong — fix the brief.

**Fallback:** The tracker file on disk always has full state. If the secretary itself dies, the orchestrator reads the tracker and re-dispatches a new secretary for remaining work.

---

## Worker Type Selection

| Task duration | Worker type | Reason |
|---------------|-------------|--------|
| Under 3 minutes | In-process subagent | Acceptable for quick lookups, single files |
| Over 3 minutes | External process (`claude -p`) | Immune to parent context compaction — runs in a separate OS process |

Background: In-process subagents die when the parent context window compacts. External workers run in independent OS processes and are unaffected. Any task involving code implementation, research, or multi-file changes uses external workers.

---

## Cross-Agent Review

The R (Revision) step of IAPI REC requires a different agent to review the output of the implementing agent.

Examples:
- `@code` implements a feature → `@security` reviews if it touches auth or payments
- `@code` implements backend → a separate `@code` reviewer instance validates the logic
- `@pentester` attempts to break what `@security` hardened

This is the same principle as pull request review in a team — except the reviewer is also an AI agent with a defined attack surface mandate.

---

## Adaptive Learning Loop

The orchestrator observes the founder's decisions: corrections, approvals, rejections, preferences. When the same signal appears 3+ times across 2+ sessions, a pattern is detected and a rule proposal is generated. The founder reviews and confirms. Confirmed rules become permanent protocol entries.

**Constraints:**
- Maximum 15 auto-learned rules active at any time
- 30-day TTL unless founder confirms
- Rules in protected zones (auth, security, payments) cannot be auto-overridden
- Every rule must trace to specific incident logs

This is how the protocol evolves: not by hand-editing rules, but by the system learning from real decisions and formalizing them.

---

## Overnight Execution

When development work runs overnight without the founder active:
- Agents operate in headless mode (no interactive input)
- Each task must complete with verified output before the next begins
- Security-sensitive tasks are queued for daytime execution only
- All decisions requiring judgment are logged as proposals for morning review — agents never implement autonomously on ambiguous tasks

---

*Documented: 2026-04-13. Reflects production orchestration protocol.*

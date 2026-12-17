# IAPI REC — VINDA Work Methodology

**Definition:** The structured framework that governs how every non-trivial task at VINDA is executed. Named and codified on 2026-04-11 as the explicit operating loop for the orchestrator, all subagents, and the founder.

---

## The 7 Steps

| Letter | Step | Owner | What it means |
|--------|------|-------|---------------|
| **I** | **Investigation** | Agent / Founder | Gather facts: read code, check docs, query DB, search web, verify sources. No assumptions. |
| **A** | **Analysis** | Agent / Founder | Interpret the data: what does it mean, what are the trade-offs, what is the root cause. |
| **P** | **Planning** | Orchestrator | Decide the approach: steps, order, owners, expected outcome, fallback. |
| **I** | **Implementation** | Worker agent | Execute the plan: write code, run commands, make the change. |
| **R** | **Revision** | Cross-review agent | Another pair of eyes — a different agent than the one that implemented. Not self-review. |
| **E** | **Evaluation** | Self / agent | **Honest self-critique.** What worked, what did not, what would I do differently. Named E (not A) to avoid confusion with Analysis. |
| **C** | **Correction** | Whoever owns the issue | Apply the lessons: fix the gap, update the protocol, re-test. Loop back to any earlier step if needed. |

---

## The Inner Loop

IAPI is the **forward motion**. REC is the **feedback loop** that wraps every step.

```
   ┌──────────── REC ────────────┐
   │                             │
   I → A → P → I                 │
                │                │
                └─→ R → E → C ───┘
                            │
                            ↓
                       (loop back if gaps found)
```

Any step can send you back. Found a gap in Revision? Back to Implementation. Found a wrong assumption in Evaluation? Back to Investigation. Correction is where the learning gets baked in — code fix, protocol update, persistent memory entry.

---

## When to Apply

**Always apply (full loop):**
- New features
- Security-sensitive changes (auth, payments, multi-tenant isolation)
- Architecture decisions
- Post-mortem on production incidents

**Compressed (I → P → I → R):**
- Bugfixes where the cause is already known
- Compilation or configuration tweaks
- Protocol updates

**Skip only for:** trivial edits (typo, rename), documentation formatting.

---

## How Agents Must Report

Every non-trivial agent completion report MUST indicate which IAPI REC phases were executed. Example:

```
## Task: Fix HMAC validation edge case
- **I** (Investigation): Read WhatsAppWebhookController.java:187-231, checked Meta docs on X-Hub-Signature-256 format
- **A** (Analysis): Root cause = null signature header bypass vs missing header rejection
- **P** (Planning): Add early return for null, preserve constant-time compare path
- **I** (Implementation): Added null check line 193, 2 new unit tests
- **R** (Revision): @security agent cross-review PASS, no new attack surface
- **E** (Evaluation): Missed that constant-time compare should also cover empty string — see next
- **C** (Correction): Added `|| signature.isEmpty()` + test case 7
```

Reports that skip phases (e.g., "I just implemented it") are **incomplete** per this protocol.

---

## How the Founder Applies It

- **Investigation:** Ask the agent for sources, not opinions
- **Analysis:** Demand trade-offs, not recommendations without reasoning
- **Planning:** Get the step list before greenlighting
- **Implementation:** Let the agent work, do not micromanage
- **Revision:** Always request cross-review for anything touching auth, payments, or security
- **Evaluation:** Ask "what could we have done better?" at the end of every session
- **Correction:** If a pattern repeats, it becomes a rule in the protocol or a persistent memory entry

---

## Why It Matters

VINDA is built solo + AI. Without a method, AI output drifts. IAPI REC is the governance layer that keeps multiple concurrent agents aligned with the founder's intent.

It is what lets a solo founder ship a production multi-tenant SaaS with WhatsApp AI in weeks instead of months — not by moving fast and breaking things, but by having a structured feedback loop that prevents the same mistake twice.

---

## Timeline Honesty

IAPI REC was **named and codified** on 2026-04-11. The practices it describes were already in effect:
- **Orchestrator protocol** (2026-03-31): dispatch model, cross-review, product owner gates
- **Pipeline protocol** (2026-04-06): 7-phase tiered execution with self-checks
- **Decision journal** (2026-03-31): 20+ founder corrections that became protocol rules (the C in REC)
- **Pipeline error log** (2026-04-06): 6+ errors with root cause analysis documented (the E in REC)
- **Cross-review evidence** (2026-04-09): a dedicated reviewer agent validated the Google OAuth implementation

The methodology was practiced before it was named. The name unifies existing protocols under one mental model.

---

*Created: 2026-04-11. Mandatory for all agents and protocols going forward.*

# VINDA AI Methodology

VINDA is built by a solo founder using a structured AI-first development approach. This directory documents the frameworks, protocols, and quality gates that govern how multiple Claude agents are coordinated to ship a production multi-tenant SaaS.

This is not just "using AI to write code." It is a repeatable methodology for **AI-coordinated software development** — with named phases, cross-agent review, automated verification gates, and a feedback loop that bakes corrections into protocol updates.

---

## What's in this directory

| File | What it describes |
|------|-------------------|
| [iapi-rec.md](iapi-rec.md) | The core methodology: 7-phase loop governing every non-trivial task |
| [orchestrator-protocol.md](orchestrator-protocol.md) | How the main agent coordinates specialized subagents |
| [multi-agent-architecture.md](multi-agent-architecture.md) | The full agent fleet: 9 roles, secretary pattern, health monitoring |
| [verification-protocol.md](verification-protocol.md) | Mandatory quality gates before any task is marked done |
| [work-modes.md](work-modes.md) | 5 distinct operating modes that constrain agent behavior per context |
| [prompt-engineering.md](prompt-engineering.md) | Architecture of the WhatsApp AI receptionist (system prompt, tools, caching, injection defense) |
| [eval-harness.md](eval-harness.md) | Automated evaluation framework: 7 test cases, results, cost metrics |
| [quality-pyramid.md](quality-pyramid.md) | Testing strategy: 735+ unit tests, 188 E2E specs, security audits |
| [METRICS.md](METRICS.md) | Hard numbers: test counts, eval results, AI cost per session, codebase size |

---

## Why this exists

Most solo founders using AI tooling do so reactively — ask, receive, paste, move on. The result is drift: inconsistent code, no cross-validation, no learning loop.

VINDA operates differently. Every agent has a defined role. Every task goes through a structured execution phase. Every output is verified before it is accepted. Every mistake becomes a rule.

The goal: **the quality guarantees of a team, with the speed of AI + one focused founder.**

---

## The one-paragraph pitch

*VINDA is built solo using a proprietary methodology called IAPI REC — Investigación, Análisis, Planificación, Implementación, Revisión, Evaluación, Corrección. It is the governance layer that keeps multiple concurrent Claude agents aligned with the founder's intent. It is what allows a 22-year-old solo founder to ship a production multi-tenant SaaS with a WhatsApp AI receptionist, 735+ automated tests, and real security audits — in weeks.*

---

*Last updated: 2026-04-13*

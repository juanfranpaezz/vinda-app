# VINDA — Claude Instructions (Claude Code / CLI)

Compact source of truth for working in this repo with Claude Code. Full protocols in `.cursor/rules/*.mdc`; here: mandatory rules, commands, pointers.

**Language:** Respond to user in **Spanish**. Code, filenames, commits: per repo convention (English where existing).

---

## 0. Routing: VINDA or Trader 2?

| Task touches... | Open first |
|-----------------|------------|
| `backend/`, `frontend/`, `mobile/`, `e2e/`, scheduling product | **This file** (`CLAUDE.md` root) |
| Only `trader2/` (Python, backtest, paper/live execution) | **`trader2/CLAUDE.md`** — no multi-tenant/Spring rules. See `.planning/STATE.md` (Handoff Trader 2) and `trader2/RESEARCH_DOCS.md` |

If working on **both** in same session, separate changes and commit messages mentally.

---

## 1. Monorepo Map

| Area | Path |
|------|------|
| **VINDA** | `backend/`, `frontend/`, `mobile/`, `e2e/` |
| **Trader 2** | `trader2/` (never mix with VINDA) |
| **Planning** | `.planning/` (STATE, queue, PO) |
| **Protocols** | `.cursor/rules/`, `.claude/rules/`, `.claude/agents/` |
| **Invariants** | `.claude/RUNBOOK.md`, `.claude/ERROR_LOG_ACTIVO.md` |

---

## 2. Session Start (mandatory)

0. **Read `.claude/rules/TIER1_CRITICAL.md` FIRST** — 6 rules most bypassed under pressure (MI-2 Reality Check, MI-4 State Verification, MI-6 PO Gate, Literal CEO Request, Orchestrator Heartbeat, R-52 Visual Gate; +M-15 Chat Signal/Noise added 2026-05-17 noche). Read before STATE.md.
0a. **Read `.claude/rules/RULES_INDEX.md`** — keyword→lazy-file trigger map. Use to decide which non-auto-loaded rules to read for the current task (2026-05-17 Ola 1).
1. Read `.planning/STATE.md` and `.claude/ERROR_LOG_ACTIVO.md`.
2. If autopilot → read `.planning/AUTO_TASK_QUEUE.md`.
3. Bugfix → check ERROR_LOG / STATE first.
4. Mobile (`mobile/`): scope = client + professional only.

---

## 3. Stack & Hard Technical Rules

- **Backend:** Spring Boot 3.4, Java 17, MySQL 8. **No Flyway:** schema via **JPA + Hibernate** (`ddl-auto` in dev). Changes = entities + repos, not SQL migrations.
- **Frontend:** React 18, Vite 5. **Mobile:** Expo / React Native in `mobile/`.
- **Multi-tenant:** `companyId` in all queries; missing tenant filter = critical bug.
- **Git:** **No** commit/push unless user **explicitly** requests it.
- **Windows PowerShell:** **No** `&&` or `||` chaining; use `;` or separate commands.

---

## 4. Verification Commands

See `.claude/rules/verification.md` for full protocol. Quick ref:

```
cd backend && mvn -q compile -DskipTests && mvn -q test "-Dtest=!*IntegrationTest"
cd frontend && npm run build
cd mobile && npx tsc --noEmit
```

**Local URLs:** API `http://localhost:8080`, frontend `http://localhost:3000` (NOT 5173).

---

## 5. Documentation After Significant Changes

- Update `.planning/STATE.md` with date `(YYYY-MM-DD)`.
- If applicable: `PLAN_MAESTRO_V2`, `AUTO_TASK_QUEUE`, `PO_DECISIONES_FEATURES`.
- **Do not create** new `.planning/` files (anti-sprawl); prefer existing LIVE files.

---

## 6. Roles & Agents

Main session = **Orchestrator** (never implements directly). Full protocol: `.claude/rules/orchestrator.md`.

Agents: `@code` (backend/frontend/E2E), `@mobile` (React Native), `@protocoler` (rules), `@empresarial` (business), `@trader2` (trading), `@investigation` (research), `@secretary` (batch management), `@security` (defensive), `@pentester` (offensive).

Path-scoped rules auto-load: `backend.md`, `frontend.md`, `mobile.md` in `.claude/rules/`.

**Per-role CORE rules (Ola 3, 2026-05-17):** each agent has a "Rules to Load" section in `.claude/agents/<role>.md` listing the CORE rules for that role (auto-load) and what NOT to load (irrelevant for the role). This trims context per dispatch. Orchestrator/main session loads orchestrator.md + chat-signal-noise + mistakes/INDEX; workers (@code, @mobile, @security, etc.) load only their scope-relevant rules.

**Component memory (Ola 3, 2026-05-17):** `.claude/component-memory/<module>.md` stores per-module gotchas / decisions / invariants that span multiple files. Modules covered: appointments, payments-paypal, payments-mp, auth, branches, wizard-onboarding, professionals, tenant-filter. Orchestrator MUST list the relevant component-memory file in the `in:` field of any dispatch touching that module. The brief's `injected_context:` field (mandatory per `agent-brief-format.md` §1.4) inlines Decisions+Gotchas+Invariants literal.

Skills: `/po-analysis [idea]`, `/code-patterns`.

---

## 7. Work Modes (summary)

Detail in **`.cursor/rules/vinda-os-vnext.mdc`**:

- **DELIVERY:** scoped changes; build passes.
- **BUGFIX:** minimal change; no new features.
- **SECURITY:** `SecurityConfig`, JWT, roles → read full flow first.
- **REFACTOR:** preserve behavior; search symbol across entire repo first.
- **Autopilot:** no user questions; chain tasks until budget exhausted; see `990-vinda-autopilot.mdc`.

---

## 8. Autopilot & Queue

- Triggers: `autopilot`, `sigue`, `continue`, `modo queue`.
- Source: `.planning/AUTO_TASK_QUEUE.md`. Required status: **`PO_CONFIRMED`**.
- Headless: `claude -p "..."` for batch tasks; same verification rules.

---

## 9. QA & Tests

- Pyramid and levels: **`.cursor/rules/999-vinda-qa-autonomo.mdc`**.
- Playwright: prefer scoped specs during fix cycle; full suite when closing a block.
- E2E credentials: `test@gmail.com` / `Coco1010` (overrideable: `E2E_TEST_EMAIL`, `E2E_TEST_PASSWORD`).

---

## 10. Protocol Map `.mdc` (read on demand)

| File | Purpose |
|------|---------|
| `1000-vinda-exec-guardrails.mdc` | Multi-chat coordination, documentation, biases |
| `vinda-os-vnext.mdc` | Main OS, modes, code policies |
| `990-vinda-autopilot.mdc` | Autopilot |
| `999-vinda-qa-autonomo.mdc` | QA / Playwright |
| `997-vinda-po-mode.mdc` / `996-*` | Product Owner |
| `994-vinda-modo-empresarial.mdc` | Business (no code) |
| `vinda-multi-chat-context.mdc` | File ownership |

**Lazy-loaded rules** (in `.claude/rules-lazy/`, read on demand):
- `pipeline.md`, `autolearn.md`, `overnight.md`, `session-lifecycle.md`, `po-analysis.md`, `po-briefing-template.md`

---

## 10.1 IAPI REC — Methodology (mandatory)

Every non-trivial task follows **IAPI REC**:
**I**nvestigación → **A**nálisis → **P**lanificación → **I**mplementación → **R**evisión → **E**valuación (autocrítica) → **C**orrección.

The **REC** loop (Revisión, Evaluación, Corrección) wraps every forward step — any gap sends you back. Agents MUST report which phases they executed. Full spec: `.claude/rules/iapi-rec.md`.

---

## 11. Implementation Principles

- **Minimal** changes aligned to request; no unsolicited mass refactors.
- Reuse existing patterns (services, DTOs, controllers).
- User-facing error messages in **Spanish**.
- **UNIVERSALITY:** before designing new solution, consider other tenants, roles, and null/empty cases.

---


## 12. Context Compaction & Agent Reliability

Context compaction kills all running subagents. After ANY compaction: read `AGENT_TRACKER.md`, check `AGENT_LIFECYCLE.log`, verify output files. Run `/compact` proactively at ~60% context usage.

**Behavioural spine** (mandatory for all agents): `.claude/rules/meta-invariants-SUMMARY.md` (auto-loaded, 6-line overview MI-1..MI-6). Lazy-load `.claude/rules-lazy/meta-invariants-FULL.md` ONLY when a specific MI requires sub-rule detail. MI-1 After-Work Sync, MI-2 Reality Check (4-gate verification), MI-3 Agent Lifecycle Integrity, MI-4 State Verification (memory is hypothesis), MI-5 Humility Default (claim template), MI-6 PO Gate Before Dispatch.

Full context protocol: `.claude/rules-lazy/context-management.md`.

---

*Last updated: 2026-05-17 Ola 3 (Section 6: per-role CORE rules + component-memory pointer; orchestrator must inject literal TIER1+memory in `injected_context:` per `agent-brief-format.md` §1.4). Prior: 2026-04-25.*

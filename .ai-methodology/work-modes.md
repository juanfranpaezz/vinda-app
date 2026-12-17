# Work Modes

Every task that VINDA's agents execute runs under a specific **work mode**. The mode is declared at dispatch time and constrains agent behavior for the duration of the task.

Work modes prevent scope creep, prevent security shortcuts, and prevent agents from making changes that exceed what the task requires.

---

## DELIVERY

**Purpose:** Ship a confirmed feature or change.

**Constraints:**
- Scope is fixed at dispatch — no additions, no "while I'm here" changes
- Build must pass before marking DONE
- No refactoring of unrelated code
- Multi-tenant correctness is mandatory for all new paths

**Typical tasks:** New feature, new API endpoint, new UI component, dependency upgrade.

---

## BUGFIX

**Purpose:** Fix a specific, identified bug with the minimum change necessary.

**Constraints:**
- Change must be minimal — touch only what is needed to fix the bug
- No new features introduced
- No unrelated refactoring
- Root cause must be identified and documented before writing the fix

**Why minimal change:** A larger change introduces a new surface area that may hide secondary bugs or regressions. A bugfix that also refactors 3 services is a feature, not a fix.

**Typical tasks:** Logic error in a service method, wrong HTTP status code, incorrect validation rule, null pointer in an edge case.

---

## SECURITY

**Purpose:** Harden an existing security surface or implement a security-critical feature.

**Constraints:**
- Read the full auth flow first (SecurityConfig, JWT handling, role hierarchy) before any change
- No partial understanding — the full context must be established before touching the code
- Every change is followed by `@pentester` cross-review
- No shortcuts justified by "low probability" — threat model determines scope
- Changes to auth or payments always trigger the full IAPI REC loop

**Typical tasks:** JWT hardening, HMAC webhook verification, injection pre-filter, role boundary enforcement, rate limiting.

---

## REFACTOR

**Purpose:** Improve the internal structure of existing code without changing observable behavior.

**Constraints:**
- Behavior must be preserved — tests must pass before and after
- Search the symbol being changed across the entire codebase before modifying
- No new functionality added
- All callers of renamed/moved symbols must be updated

**Why search first:** A refactor that breaks a caller the agent did not know about is a regression, not a refactor. The search step is mandatory, not optional.

**Typical tasks:** Extract service interface, consolidate duplicated logic, rename for clarity, improve error handling structure.

---

## Autopilot

**Purpose:** Execute a pre-approved task queue without human interaction.

**Constraints:**
- Only tasks with explicit founder approval may be executed
- Each task must complete with verified output before the next begins
- Ambiguous decisions are logged as proposals — never implemented autonomously
- Security-sensitive tasks are excluded from autopilot by default
- Self-critique report is produced at the end of each batch

**Typical tasks:** Pre-approved bugfixes, documentation updates, test additions, compilation checks, code quality improvements.

---

## Mode Selection

The work mode is selected by the orchestrator at dispatch time based on:

| Situation | Mode |
|-----------|------|
| New feature or UX change (after PO approval) | DELIVERY |
| Identified bug with known root cause | BUGFIX |
| Auth, JWT, payments, multi-tenant isolation | SECURITY |
| Code structure improvement, no behavior change | REFACTOR |
| Pre-approved queue running without founder present | Autopilot |

When in doubt, DELIVERY is the default. SECURITY is never skipped for auth/payments changes.

---

*Documented: 2026-04-13. Reflects production work mode protocol.*

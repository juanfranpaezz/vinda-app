# Agent Verification Protocol

Every agent MUST verify their work before marking a task as DONE. Unverified work is incomplete work.

This protocol eliminates the most common failure mode in AI-assisted development: an agent reports success without actually confirming the system works.

---

## 1. Backend Changes

After ANY modification to the backend:

```bash
cd backend
mvn -q compile -DskipTests
```

If compilation passes, run the test suite:

```bash
mvn test "-Dtest=!*IntegrationTest"
```

Both must pass before marking DONE.

---

## 2. Frontend Changes

After ANY modification to the frontend:

```bash
cd frontend
npm run build
```

Production build must succeed with zero TypeScript errors and zero build errors.

---

## 3. Mobile Changes

After ANY modification to the mobile app:

```bash
cd mobile
npx tsc --noEmit
```

TypeScript type checking must pass with zero errors.

---

## 4. Deploy Verification

After ANY deployment to production, a verification script runs:
- Docker container health check
- Landing page accessibility
- Actuator health endpoint
- Playwright smoke tests against production

ALL checks must pass.

---

## 5. Never Mark Task DONE If:

- Compilation fails in any module
- Tests fail (unit or integration)
- Smoke tests fail
- Build produces warnings that indicate actual problems
- TypeScript emits type errors

If ANY verification fails, the task is NOT DONE. Fix the issue first.

---

## 6. Completion Report Requirements

Every task completion report MUST include:

1. **Verification commands run** — exact commands executed
2. **Output summary** — pass/fail status, test counts
3. **Files modified** — list of all changed files
4. **Known issues** — any warnings or non-blocking issues

Example:
```
## Verification
- `mvn -q compile -DskipTests` → PASS
- `mvn test "-Dtest=!*IntegrationTest"` → PASS (42 tests, 0 failures)
- `npm run build` → PASS

## Files Modified
- backend/src/.../MyService.java
- frontend/src/.../MyComponent.tsx
```

---

## 7. Security Changes

After ANY modification to:
- Authentication configuration
- JWT handling
- Authorization logic
- User data handling
- Payment processing

A dedicated `@pentester` agent validates the change BEFORE the task is marked DONE. The security agent must confirm no new attack surface was introduced.

---

## 8. Full Compile Gate

For comprehensive verification across all modules, a compile gate script runs backend compile, frontend build, and mobile typecheck in sequence:

```bash
bash scripts/compile-gate.sh
```

Use this:
- Before any commit
- After large refactors
- At the end of multi-module changes
- Periodically during long overnight execution batches

---

## Why This Protocol Exists

In early development, agents were marking tasks complete after writing code but before verifying it compiled. A task that "looks right" but breaks the build is not done — it is a liability. This protocol was introduced after identifying the pattern and formalizing the fix.

The core principle: **confidence comes from evidence, not from the agent's assessment that the code looks correct.**

---

*Created: 2026-04-10*

# Quality Pyramid

## Overview

VINDA maintains a multi-layer testing strategy designed for a solo-founder + AI team. Tests are not an afterthought — they are a trust mechanism. When an AI agent says "it works," the tests are what makes that statement defensible.

---

## Layer 1 — Unit and Service Tests (735 tests, 71 test files)

The majority of test coverage lives at the service and controller layer:

**Coverage areas:**
- Appointment booking validation (overlap detection, capacity limits, schedule conflicts)
- Multi-tenant isolation (every service method is tested to confirm companyId filtering)
- JWT authentication and token blacklisting
- Role hierarchy validation (5 user roles with explicit permission boundaries)
- Payment processing (MercadoPago webhook verification, credit service)
- WhatsApp AI service (rate limiting, injection pre-filter, session management, circuit breaker)
- Dynamic slot generation algorithms
- Professional absence and schedule management
- Email verification and password reset flows
- Google OAuth integration
- Admin audit logging
- Rating and review system

**Test infrastructure:**
- JUnit 5 with Mockito for service-layer isolation
- Spring MockMvc for controller-layer HTTP testing
- Real business logic under test — no integration tests that mock the domain

---

## Layer 2 — Integration Tests

A dedicated integration test suite validates behaviors that require real component interaction:

- **Tenant filter integration test:** Confirms that Hibernate session-level filters block cross-tenant data access — not just at the service layer, but at the persistence layer
- **Availability integration test:** End-to-end booking flow with real scheduling logic
- **Authentication integration test:** Full JWT issue → validate → blacklist → reject cycle
- **WhatsApp webhook E2E test:** Full webhook verification → message dispatch → AI response pipeline

Integration tests are excluded from the fast test cycle but run before any deployment.

---

## Layer 3 — E2E Tests (188 Playwright specs)

End-to-end tests cover the full application from the browser perspective:

**Coverage areas:**
- Complete booking flows for all user roles (client, professional, admin, owner, super-admin)
- Authentication flows (email/password, Google OAuth)
- Admin panel operations (company management, user management)
- Calendar and availability views
- Mobile booking widget
- Payment flows

**Infrastructure:**
- Playwright with TypeScript
- Tests run against a live application instance
- Credential management via environment variables (no hardcoded test data in production)

---

## Layer 4 — Security Audits

Security changes go through a dedicated `@pentester` agent before being accepted. The pentester receives:
- The change that was made
- The threat model for the affected surface
- Explicit instruction to attempt to break it

**Audit scope:**
- Authentication bypass attempts
- Multi-tenant data leakage (cross-companyId access)
- JWT manipulation and replay attacks
- Prompt injection against the AI receptionist
- HMAC webhook signature bypass
- Input validation and injection vectors

Results are logged. Any finding that cannot be fixed immediately blocks the change.

---

## Layer 5 — AI Receptionist Eval Harness

A dedicated evaluation harness (`evals/wa_receptionist_eval.sh`) validates the WhatsApp AI receptionist's tool-use decisions against 7 representative scenarios. See [eval-harness.md](eval-harness.md) for full details.

Current result: **7/7 PASS** with confirmed prompt caching active.

---

## Verification Gates

No task is marked DONE without:

1. Backend: `mvn compile` + `mvn test` both passing
2. Frontend: `npm run build` passing with zero TypeScript errors
3. Mobile: `npx tsc --noEmit` passing
4. Security changes: `@pentester` cross-review completed

See [verification-protocol.md](verification-protocol.md) for the full protocol.

---

## Why This Matters for a Solo + AI Team

In a traditional team, tests catch the bugs that slip past code review. In a solo + AI team, tests catch the bugs that slip past the AI agent's confidence. AI agents can be confidently wrong. Tests are the independent signal that does not rely on the agent's self-assessment.

The rule is simple: if the tests pass, the claim "it works" is defensible. If the tests are not run, the claim is unverifiable.

---

*Documented: 2026-04-13. Test counts based on current codebase state.*

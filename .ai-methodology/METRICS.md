# VINDA — AI Development Metrics

Hard numbers from the current production codebase and AI evaluation runs. All figures are verifiable from the repository.

---

## Codebase

| Metric | Value |
|--------|-------|
| Backend Java files | 953 |
| Backend entity classes | 80 |
| Backend test files | 71 |
| Backend test methods (`@Test`) | 735 |
| E2E Playwright specs | 188 |
| Frontend TypeScript/React files | Production-ready |
| Mobile React Native app | iOS + Android |

---

## Backend Architecture

| Metric | Value |
|--------|-------|
| User roles | 5 (super-admin, owner, admin, professional, client) |
| Multi-tenant isolation | companyId filter on every query |
| API design | RESTful, JSON, versioned |
| Authentication | JWT with refresh tokens + token blacklist |
| External integrations | WhatsApp (Meta), MercadoPago, Google OAuth, Resend email |
| AI integration | Anthropic Claude (Haiku 4.5 for WhatsApp, Sonnet 4.6 for in-app) |

---

## AI Receptionist

| Metric | Value |
|--------|-------|
| Eval harness result | 7/7 PASS (2026-04-12) |
| System prompt size | 4,536 tokens |
| Prompt caching | ACTIVE (100% hit rate on calls 2+) |
| Cost savings from caching | ~64.8% vs uncached |
| Estimated cost per WA session | ~$0.012 |
| Model for WhatsApp | claude-haiku-4-5-20251001 |
| Model for in-app chat | claude-sonnet-4-6 |
| Injection pre-filter patterns | 9 regex patterns (Layer 1 defense) |
| Max session history | 50 messages |
| Session TTL | 4 hours of inactivity |
| Per-session rate limit | 20 calls/hour |
| Per-company rate limit | 200 calls/hour |
| Circuit breaker | Resilience4j (opens at 50% error rate over 10 calls) |

---

## Development Methodology

| Metric | Value |
|--------|-------|
| Named methodology | IAPI REC (7 phases) |
| Specialized agent roles | 9 |
| Work modes | 5 (DELIVERY, BUGFIX, SECURITY, REFACTOR, Autopilot) |
| Cross-agent review | Mandatory for security and auth changes |
| Verification gates | 4 (compile, unit tests, E2E, security audit) |
| Protocol rules | 33+ invariants (R-01 through R-33+) |
| Decision journal entries | 20+ corrections turned into rules |

---

## Build Health

All verification gates passing as of 2026-04-13:

```
Backend:  mvn compile     → PASS
Backend:  mvn test        → PASS (735 tests, 0 failures)
Frontend: npm run build   → PASS (0 TypeScript errors)
Mobile:   tsc --noEmit    → PASS (0 type errors)
```

---

## What These Numbers Mean

**735 tests:** Every booking flow variation, every permission boundary, every auth edge case has a test. When an AI agent makes a change, these tests are the signal that the change did not break anything.

**7/7 eval pass:** The WhatsApp AI receptionist makes the correct tool-use decision for 7 representative booking scenarios, including prompt injection attempts and Argentine slang.

**~$0.012 per session:** Production AI cost for a full WhatsApp booking conversation. Achieved through deliberate model selection (Haiku over Sonnet for structured flows) and prompt caching (system prompt cached on first call, 90% cheaper on subsequent calls).

**64.8% caching savings:** The system prompt was deliberately engineered to exceed the Haiku 4.5 caching threshold (4,096 tokens). This was not accidental — it was a documented decision made after analyzing the cost model.

---

*Last updated: 2026-04-13.*

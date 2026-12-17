# Vinda

**Multi-tenant scheduling SaaS with a WhatsApp AI receptionist powered by Claude.**
Businesses manage appointments, staff, branches and payments in one place, and their clients can book through the WhatsApp chat they already use.

Built and shipped solo by **Juan Francisco Paez**. Vinda ran in production at [vinda.app](https://vinda.app) and is currently offline.

![Vinda landing page](frontend/public/screenshots/hero-desktop.png)

## What it does

- **Online booking and agenda** for businesses with multiple branches, rooms, services and professionals, including availability templates, absences and schedule requests.
- **WhatsApp AI receptionist**: an agentic tool-use loop over the Anthropic Messages API (Claude Haiku for WhatsApp sessions, Claude Sonnet for in-app flows). The agent reads live services and available slots from the database and creates real bookings.
- **Client portal**: agenda, family members, friends, waitlists, credits, memberships, fixed classes, loyalty, chat and notifications.
- **Owner and professional panels**: dashboard, agenda, services, clients, stats, billing and integrations.
- **Payments** with MercadoPago and PayPal, plus Google Calendar integration.
- **Platform admin** panel, and an MCP server (Spring AI) exposing Vinda functionality to AI clients.
- **Mobile app** (Expo / React Native) for clients and professionals.

## Architecture

~~~
Meta WhatsApp Cloud API
        │  webhook (HMAC-SHA256 signature check, message-id dedup cache)
        ▼
WhatsAppWebhookController ──► route by phone_number_id ──► Company (tenant)
        │
        ▼
VindaAIService: Claude tool-use loop ──► tools run tenant-filtered queries
        │
        ▼
Spring Boot API ◄──── React 18 SPA / Expo mobile app
        │
        ▼
MySQL 8  (+ Redis cache, Prometheus / Grafana)
~~~

**Tenant isolation** is enforced at the query layer: tenant-scoped Hibernate entities carry a
`@Filter(name = "tenantFilter", condition = "company_id = :companyId")`, activated per request by
`TenantFilterManager`. WhatsApp messages are routed to the owning company by `phone_number_id`, and the
AI tools only see that company's data.

**Tenant model**

~~~
Company (tenant root)
├── Owner + Supervisors
├── Branch [1:N]
│   └── Room [1:N]
├── Service [1:N]
├── Professional [M:N via ProfessionalCompanyAssignment]
│   ├── ProfessionalSchedule (availability templates)
│   └── ProfessionalService (services offered)
└── Client
    ├── Appointment
    ├── FamilyMember
    └── ClientStrike (per company)
~~~

**AI safety and cost controls** (as implemented in the backend): HMAC validation of incoming webhooks, a deduplication cache to absorb Meta retries, prompt-injection defenses (`LLMInputSanitizer`), per-tenant LLM cost tracking (`AnthropicCostTracker`) and a Resilience4j circuit breaker around external calls.

## Tech stack

| Layer | Technologies |
|-------|--------------|
| Backend | Java 17, Spring Boot 3.4, Spring Security + JWT, Spring Data JPA / Hibernate, WebSocket (STOMP), Resilience4j, Bucket4j, Flyway, Spring AI MCP server |
| AI | Anthropic Messages API (Claude Haiku and Sonnet), tool use, prompt caching |
| Frontend | React 18, Vite 5, Tailwind CSS, Vitest |
| Mobile | Expo SDK 55, React Native |
| Data | MySQL 8, Redis (cache) |
| Integrations | Meta WhatsApp Cloud API, MercadoPago, PayPal, Google Calendar, Google Sign-In |
| Testing | JUnit (backend), Vitest (frontend), Playwright (e2e), AI eval harness in `evals/` |
| Ops | Docker Compose, Caddy, Prometheus, Grafana, Alertmanager, Sentry, GitHub Actions |

## Repository layout

| Path | Contents |
|------|----------|
| `backend/` | Spring Boot REST API: multi-tenant core, AI receptionist, WhatsApp webhooks, payments |
| `frontend/` | React SPA: public site, owner, professional and client portals |
| `mobile/` | Expo / React Native app |
| `e2e/` | Playwright API and UI tests |
| `evals/` | Deterministic eval harness for the AI receptionist |
| `trader2/` | Separate Python side project (trading research and backtesting) kept in this monorepo |
| `docker-compose*.yml`, `Caddyfile`, `prometheus/`, `grafana/` | Local and production container setup |
| `ci-workflows/` | The GitHub Actions workflow files (backend, frontend and e2e CI, deploy, EAS build), stored here as `.yml.txt` copies because the publishing token could not write `.github/workflows/`. Move them back to `.github/workflows/` to enable CI. |

## Running locally

**Prerequisites:** JDK 17, Maven 3.8+, Node.js 18+, MySQL 8.0. Redis is optional in development (in-memory cache by default). Docker Compose is an alternative for running the full stack.

1. **Configure environment variables.** Copy the example files and fill in local values (database password, a JWT secret of at least 32 characters, and any integration keys you want to enable):

   ~~~bash
   cp .env.example .env
   cp frontend/.env.example frontend/.env
   ~~~

   The `.env.example` files list every variable with placeholder values. Integration keys (Anthropic, WhatsApp, MercadoPago, Google) are only needed for those features.

2. **Create the database.**

   ~~~bash
   mysql -u root -p -e "CREATE DATABASE vinda_db CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;"
   ~~~

3. **Start the backend.**

   ~~~bash
   cd backend
   export SPRING_DATASOURCE_PASSWORD=your_password
   mvn spring-boot:run -Dspring-boot.run.profiles=dev
   # API: http://localhost:8080   Swagger: http://localhost:8080/swagger-ui.html
   ~~~

4. **Start the frontend.**

   ~~~bash
   cd frontend && npm install && npm run dev
   # http://localhost:3000
   ~~~

5. **Mobile app (optional).**

   ~~~bash
   cd mobile && npm install && npx expo start
   ~~~

**With Docker Compose:** see `DOCKER.md` and `docker-compose.local.yml`. More setup notes (in Spanish) are in `SETUP.md`.

### Tests

~~~bash
cd backend && mvn test            # backend unit tests
cd frontend && npm test           # frontend tests
cd e2e && npx playwright test     # e2e, requires backend + frontend running
~~~

The backend has about 2,200 `@Test` methods across roughly 225 test classes, and `e2e/` contains about 220 Playwright spec files.

## Notes on this public copy

This repository is a snapshot of the full Vinda codebase (last commit 1 June 2026), published as a portfolio piece with a fresh git history. Secrets were removed: the development admin fallback password was redacted, and an internal design-audit folder with captured production screens and saved page sources was left out. Demo data in `backend/src/main/resources/data-demo.sql` is fictional seed data.

## Author

Juan Francisco Paez · [GitHub](https://github.com/juanfranpaezz) · juanfranciscopaezz@gmail.com

## License

See [LICENSE](LICENSE).

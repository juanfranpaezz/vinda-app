# Playwright MCP Test Scripts — vinda.app
# Created: 2026-04-17
# Purpose: Ready-to-execute test sequences for Claude Code via Playwright MCP
# Credentials: test@gmail.com / Coco1010 (client), admin credentials in TEST CREDENTIALS section
#
# HOW TO USE:
#   1. Start a new Claude Code session with Playwright MCP enabled
#   2. Copy-paste the desired test block and execute each step in order
#   3. After each browser_snapshot, manually verify the listed assertions
#   4. Mark PASS / FAIL per test in your session notes
#
# TEST CREDENTIALS:
#   Client:       test@gmail.com        / Coco1010
#   Admin:        admin@vinda.app       / (check backend DataSeeder or ask CEO)
#   Owner demo:   Set up via /owner/register if not present
#   Professional: Assigned to a company via owner dashboard
#
# NOTES:
#   - All tests run against https://vinda.app (production)
#   - Theme: default is dark — some elements may differ in light mode
#   - AI chat tests require a valid company slug (check DB or demo seed data)
#   - Tests marked [DESTRUCTIVE] create real data — use only on staging or with known test accounts

---

## Test 1: Landing Page Loads Correctly (P0)

**Goal:** Verify the landing page renders all key sections and navigation works.

```
STEP 1  browser_navigate url="https://vinda.app"
STEP 2  browser_snapshot
        ASSERT: page title contains "VINDA"
        ASSERT: hero section visible with headline text (contains "turno" or "agenda" or "VINDA")
        ASSERT: VINDA animated logo visible in top-left (canvas or SVG element)
        ASSERT: "Iniciar sesión" link visible in hero or header area
        ASSERT: "Empezar gratis" or "Registrá tu empresa" CTA button visible

STEP 3  browser_snapshot — scroll to mid-page
        ASSERT: features/benefits section visible (cards with icons)
        ASSERT: pricing section visible (plan cards: "Agenda", "Asistente", one premium plan)

STEP 4  browser_snapshot — scroll to bottom
        ASSERT: footer visible
        ASSERT: link to /privacy visible (text "Privacidad" or "Política de privacidad")
        ASSERT: link to /terms visible (text "Términos" or "Términos de uso")

STEP 5  browser_click element="link or button containing 'Iniciar sesión'"
STEP 6  browser_snapshot
        ASSERT: current URL is https://vinda.app/login
        ASSERT: login form visible with email and password fields
```

---

## Test 2: Client Registration Flow (P0)

**Goal:** Verify the client registration form renders, validates, and submits correctly.
**Note:** Uses a throwaway email to avoid duplicate account errors.

```
STEP 1  browser_navigate url="https://vinda.app/register"
STEP 2  browser_snapshot
        ASSERT: page title or h2 contains "Crear cuenta"
        ASSERT: Google sign-in button visible ABOVE the form (UX-LOCK requirement)
        ASSERT: form fields visible: Nombre, Apellido, Email, Teléfono (WhatsApp), Contraseña, Confirmar contraseña
        ASSERT: "Registrarse" submit button visible
        ASSERT: link "¿Tenés un negocio? Registrá tu empresa acá" visible → href="/owner/register"

STEP 3  browser_click element="submit button 'Registrarse'" (without filling form)
STEP 4  browser_snapshot
        ASSERT: validation errors visible (at least one field shows an error message)

STEP 5  browser_fill element="input[name='firstName']" value="Test"
        browser_fill element="input[name='lastName']" value="Playwright"
        browser_fill element="input[name='email']" value="playwright-test-{timestamp}@mailinator.com"
        browser_fill element="input[name='phone']" value="+54 11 9999-0001"
        browser_fill element="input[name='password']" value="PlaywrightTest1!"
        browser_fill element="input[name='confirmPassword']" value="PlaywrightTest1!"

STEP 6  browser_click element="button 'Registrarse'"
STEP 7  browser_snapshot
        ASSERT: either "Verificá tu email" screen shown (success, email verification required)
        OR: toast notification with success message
        ASSERT: no generic error alert visible
        ASSERT: if on verify screen — registered email shown, "Reenviar email de verificación" button visible
```

---

## Test 3: Client Login — Valid Credentials (P0)

**Goal:** Verify client login succeeds and redirects to calendar/agenda.

```
STEP 1  browser_navigate url="https://vinda.app/login"
STEP 2  browser_snapshot
        ASSERT: h2 text is "Iniciar sesión"
        ASSERT: Google sign-in button visible ABOVE the form (UX-LOCK)
        ASSERT: divider text "o" between Google and email form
        ASSERT: data-testid="login-email" input visible
        ASSERT: data-testid="login-password" input visible
        ASSERT: data-testid="login-submit" button with text "Iniciar sesión"
        ASSERT: "Olvidé mi contraseña" link visible → href="/forgot-password"
        ASSERT: "¿No tenés cuenta? Regístrate aquí" link → href="/register"

STEP 3  browser_fill element="[data-testid='login-email']" value="test@gmail.com"
        browser_fill element="[data-testid='login-password']" value="Coco1010"

STEP 4  browser_click element="[data-testid='login-submit']"
STEP 5  browser_snapshot
        ASSERT: current URL is https://vinda.app/client/agenda
        ASSERT: navbar visible with logo
        ASSERT: calendar component visible
        ASSERT: user is logged in (no login/register buttons in navbar)
        ASSERT: toast "Bienvenido" visible briefly
```

---

## Test 4: Client Login — Wrong Credentials (P0)

**Goal:** Verify login shows correct Spanish error for wrong credentials.

```
STEP 1  browser_navigate url="https://vinda.app/login"

STEP 2  browser_fill element="[data-testid='login-email']" value="noexiste@vinda.app"
        browser_fill element="[data-testid='login-password']" value="WrongPass123"
        browser_click element="[data-testid='login-submit']"

STEP 3  browser_snapshot
        ASSERT: error message visible with role="alert"
        ASSERT: error text contains "Email o contraseña incorrectos" (Spanish, not English)
        ASSERT: URL still /login (no redirect)
        ASSERT: form still visible (user can retry)
```

---

## Test 5: Client Agenda View (P0)

**Goal:** Verify client dashboard — agenda/calendar loads after login.

```
STEP 1  browser_navigate url="https://vinda.app/login"
        browser_fill element="[data-testid='login-email']" value="test@gmail.com"
        browser_fill element="[data-testid='login-password']" value="Coco1010"
        browser_click element="[data-testid='login-submit']"
        (wait for navigation)

STEP 2  browser_navigate url="https://vinda.app/client/agenda"
STEP 3  browser_snapshot
        ASSERT: page loaded without 401/403 redirect to /login
        ASSERT: calendar component visible (month/week/day view)
        ASSERT: navbar visible with "Calendario" link active
        ASSERT: "Nuevo Turno" link visible in navbar → href="/search"
        ASSERT: no error message or spinner stuck

STEP 4  browser_click element="navbar link 'Nuevo Turno'"
STEP 5  browser_snapshot
        ASSERT: URL is https://vinda.app/search
        ASSERT: search input visible
        ASSERT: category filter chips visible (FITNESS, BELLEZA, etc.)
```

---

## Test 6: Search + Business Discovery (P0)

**Goal:** Verify the unified search page loads initial cards and search works.

```
STEP 1  browser_navigate url="https://vinda.app/search"
STEP 2  browser_snapshot
        ASSERT: search input visible with placeholder
        ASSERT: category filter chips visible (at least: FITNESS, BELLEZA, PELUQUERIA)
        ASSERT: initial result cards visible (loaded from API without any search query)
        ASSERT: each card shows business name, category, and a booking CTA

STEP 3  browser_fill element="search input" value="pilates"
        (wait 500ms for debounce)
STEP 4  browser_snapshot
        ASSERT: results updated for query "pilates"
        ASSERT: result count shown (or "No encontramos resultados" if empty)

STEP 5  browser_click element="category chip 'Fitness'"
STEP 6  browser_snapshot
        ASSERT: results filtered by FITNESS category
        ASSERT: active chip visually highlighted

STEP 7  browser_click element="first result card" (any business card)
STEP 8  browser_snapshot
        ASSERT: booking modal OR company profile page opens
        ASSERT: business name and services visible
```

---

## Test 7: Owner Login + Dashboard (P0)

**Goal:** Verify owner/supervisor login redirects to owner home, not client agenda.
**Note:** Owner account must exist — use a pre-seeded demo account or create one first.

```
STEP 1  browser_navigate url="https://vinda.app/login"
        browser_fill element="[data-testid='login-email']" value="{OWNER_EMAIL}"
        browser_fill element="[data-testid='login-password']" value="{OWNER_PASSWORD}"
        browser_click element="[data-testid='login-submit']"

STEP 2  browser_snapshot
        ASSERT: URL is https://vinda.app/owner/home (not /client/agenda)
        ASSERT: navbar shows "Personal" / "Mi negocio" toggle
        ASSERT: active mode is "Mi negocio"
        ASSERT: owner subheader visible with operational links

STEP 3  browser_snapshot — check owner home content
        ASSERT: company name visible
        ASSERT: quick links visible: Agenda del día, Clientes, Profesionales (or similar)
        ASSERT: onboarding checklist visible if new account (or stats if existing)

STEP 4  browser_click element="navbar 'Mi negocio' toggle" (if not already active)
        browser_snapshot
        ASSERT: owner subheader expanded with business links
```

---

## Test 8: Owner Agenda (Día) View (P0)

**Goal:** Verify the owner's day-view agenda loads appointments correctly.
**Prerequisite:** Logged in as owner (session from Test 7 or fresh login).

```
STEP 1  browser_navigate url="https://vinda.app/owner/agenda"
STEP 2  browser_snapshot
        ASSERT: URL is /owner/agenda (no redirect to /login)
        ASSERT: date header visible (format: "Hoy — [DayName] [D] de [month]" or just date)
        ASSERT: left/right navigation arrows for previous/next day visible
        ASSERT: appointment list or empty state message visible
        ASSERT: "Walk-in" or new appointment button visible

STEP 3  browser_click element="next day arrow"
STEP 4  browser_snapshot
        ASSERT: date advances by 1 day
        ASSERT: appointment list updates (may be empty for future dates)

STEP 5  browser_navigate url="https://vinda.app/owner/home"
STEP 6  browser_snapshot
        ASSERT: summary/home page renders without crash
        ASSERT: stats cards or onboarding checklist visible
```

---

## Test 9: AI Chat Receptionist (P0)

**Goal:** Verify the public AI chat page loads and accepts messages.
**Note:** Replace {COMPANY_SLUG} with a real company ID from the demo seed (check DemoDataSeeder or DB).
**Common demo slug:** use the numeric companyId from the seeded demo company.

```
STEP 1  browser_navigate url="https://vinda.app/ai-chat/{COMPANY_SLUG}"
STEP 2  browser_snapshot
        ASSERT: AI chat interface loads (not a 404 or blank page)
        ASSERT: company name/header visible
        ASSERT: chat input visible at bottom of screen
        ASSERT: initial greeting message visible from AI assistant
        ASSERT: navbar is NOT shown (AI chat is fullscreen, no navbar)

STEP 3  browser_fill element="chat input" value="¿Cuáles son los servicios disponibles?"
        browser_click element="send button" (or press Enter)

STEP 4  browser_snapshot (wait 3-5 seconds for AI response)
        ASSERT: user message appears in chat bubble
        ASSERT: tool usage indicator visible ("Consultando servicios disponibles...")
        OR: AI response with service list visible
        ASSERT: no JavaScript error or blank response

STEP 5  browser_fill element="chat input" value="Quiero reservar un turno para mañana"
        browser_click element="send button"

STEP 6  browser_snapshot (wait 5 seconds)
        ASSERT: AI responds with availability or asks for clarification
        ASSERT: tool labels visible (e.g., "Consultando disponibilidad...", "Creando tu reserva...")
        ASSERT: no "undefined" or raw JSON visible to the user
```

---

## Test 10: Professional Login + Today's Briefing (P1)

**Goal:** Verify professional login redirects correctly and briefing view loads.
**Prerequisite:** Professional account assigned to a company.

```
STEP 1  browser_navigate url="https://vinda.app/login"
        browser_fill element="[data-testid='login-email']" value="{PROFESSIONAL_EMAIL}"
        browser_fill element="[data-testid='login-password']" value="{PROFESSIONAL_PASSWORD}"
        browser_click element="[data-testid='login-submit']"

STEP 2  browser_snapshot
        ASSERT: URL is /professional/agenda OR /client/agenda (depends on role setup)
        ASSERT: navbar shows "Personal" / "Mi negocio" toggle
        ASSERT: no error message visible

STEP 3  browser_click element="'Mi negocio' toggle"
        browser_navigate url="https://vinda.app/professional/agenda"
STEP 4  browser_snapshot
        ASSERT: professional agenda/briefing visible
        ASSERT: today's appointments listed or "No tenés turnos hoy" message
        ASSERT: no 403 error or redirect to /login

STEP 5  browser_navigate url="https://vinda.app/professional/my-week"
STEP 6  browser_snapshot
        ASSERT: weekly schedule grid visible
        ASSERT: days of the week labeled
        ASSERT: time slots shown
```

---

## Test 11: Client Profile Management (P1)

**Goal:** Verify client can view and update their profile.
**Prerequisite:** Logged in as client (test@gmail.com / Coco1010).

```
STEP 1  (login first if needed)
        browser_navigate url="https://vinda.app/login"
        browser_fill element="[data-testid='login-email']" value="test@gmail.com"
        browser_fill element="[data-testid='login-password']" value="Coco1010"
        browser_click element="[data-testid='login-submit']"

STEP 2  browser_navigate url="https://vinda.app/client/profile"
STEP 3  browser_snapshot
        ASSERT: URL is /client/profile (no redirect)
        ASSERT: profile form visible with fields: fullName, email, phone, birthDate
        ASSERT: current user data pre-filled in form
        ASSERT: "Editar" or edit button visible
        ASSERT: strikes section visible (even if empty: "No tenés strikes")

STEP 4  browser_click element="'Editar' button"
STEP 5  browser_snapshot
        ASSERT: form fields become editable
        ASSERT: save/cancel buttons visible

STEP 6  browser_click element="'Cancelar' button" (do not save changes)
STEP 7  browser_snapshot
        ASSERT: form returns to read-only view
        ASSERT: original data restored
```

---

## Test 12: Owner Company Settings (P1)

**Goal:** Verify owner company settings page loads all tabs.
**Prerequisite:** Logged in as owner.

```
STEP 1  browser_navigate url="https://vinda.app/owner/company-settings"
STEP 2  browser_snapshot
        ASSERT: URL is /owner/company-settings (no redirect)
        ASSERT: tab navigation visible with tabs:
                "Perfil público", "Configuración", "Cierre temporal",
                "Mensajes", "Reservas", "Cancelaciones", "Ausencias",
                "Calificaciones", "Horarios de trabajo", "Recordatorios",
                "Feriados", "Slots dinámicos", "Integraciones", "Briefing matutino"
        ASSERT: "Perfil público" tab is active by default
        ASSERT: company name field visible and pre-filled

STEP 3  browser_click element="tab 'Configuración'"
STEP 4  browser_snapshot
        ASSERT: configuration settings visible (toggles or input fields)
        ASSERT: no 500 error or crash

STEP 5  browser_click element="tab 'Reservas'"
STEP 6  browser_snapshot
        ASSERT: booking configuration visible
        ASSERT: no crash or empty white screen

STEP 7  browser_click element="tab 'Integraciones'"
STEP 8  browser_snapshot
        ASSERT: integrations section visible (MercadoPago connect option expected)
        ASSERT: no unhandled errors
```

---

## Test 13: Pricing Page (P1)

**Goal:** Verify pricing page renders all plans with correct copy and CTAs.

```
STEP 1  browser_navigate url="https://vinda.app/pricing"
STEP 2  browser_snapshot
        ASSERT: page renders (no blank screen, no 404)
        ASSERT: VINDA logo/branding visible at top
        ASSERT: 3 plan cards visible:
                - "Agenda" — "Gratis" — CTA "Empezar gratis" → /owner/register
                - "Asistente" — "$29.900/mes" — "30 días gratis"
                - (third plan — check for "Pro" or "Premium")
        ASSERT: feature lists visible under each plan card
        ASSERT: FAQ section visible (expandable questions)

STEP 3  browser_click element="first FAQ question"
STEP 4  browser_snapshot
        ASSERT: FAQ answer expands/collapses on click
        ASSERT: no JavaScript error

STEP 5  browser_click element="CTA 'Empezar gratis'"
STEP 6  browser_snapshot
        ASSERT: redirected to https://vinda.app/owner/register
        ASSERT: owner registration form visible
```

---

## Test 14: Privacy Policy Page (P2)

**Goal:** Verify legal pages load without errors and contain required content.

```
STEP 1  browser_navigate url="https://vinda.app/privacy"
STEP 2  browser_snapshot
        ASSERT: page renders (no 404 or blank screen)
        ASSERT: page title or h1 contains "Privacidad" or "Política"
        ASSERT: content visible (actual legal text, not placeholder)
        ASSERT: no navbar shown on this page (hideNavbarRoutes includes /privacy)

STEP 3  browser_navigate url="https://vinda.app/terms"
STEP 4  browser_snapshot
        ASSERT: page renders
        ASSERT: page title or h1 contains "Términos"
        ASSERT: content visible
```

---

## Test 15: Admin Login + Overview (P2)

**Goal:** Verify admin login leads to admin dashboard with correct reduced navbar.
**Note:** Admin credentials must be sourced from DataSeeder — ask CEO or check backend seed.

```
STEP 1  browser_navigate url="https://vinda.app/login"
        browser_fill element="[data-testid='login-email']" value="{ADMIN_EMAIL}"
        browser_fill element="[data-testid='login-password']" value="{ADMIN_PASSWORD}"
        browser_click element="[data-testid='login-submit']"

STEP 2  browser_snapshot
        ASSERT: URL is https://vinda.app/admin
        ASSERT: admin navbar visible (minimal: logo + "Admin" link + "Ayuda" link + user menu)
        ASSERT: full client/owner navbar NOT visible (admin has its own navbar-admin)
        ASSERT: dashboard metric cards visible (companies, users, appointments counts)
        ASSERT: health alerts section visible (or "Sin alertas activas")

STEP 3  browser_navigate url="https://vinda.app/admin/companies"
STEP 4  browser_snapshot
        ASSERT: companies list visible (table or card list)
        ASSERT: search/filter controls visible
        ASSERT: company data includes: name, plan, status

STEP 5  browser_navigate url="https://vinda.app/admin/users"
STEP 6  browser_snapshot
        ASSERT: users list visible
        ASSERT: search input visible

STEP 7  browser_navigate url="https://vinda.app/admin/health"
STEP 8  browser_snapshot
        ASSERT: health monitoring page visible
        ASSERT: system signal cards visible (or "Sistema saludable" empty state)
```

---

## Test 16: Owner Register Flow (P1)

**Goal:** Verify owner registration form renders and validates correctly.

```
STEP 1  browser_navigate url="https://vinda.app/owner/register"
STEP 2  browser_snapshot
        ASSERT: page renders (no redirect to /login)
        ASSERT: form visible with fields: fullName, email, phone, password, confirmPassword
        ASSERT: NO firstName/lastName split (owner form uses single fullName field)
        ASSERT: Google OAuth button visible at top
        ASSERT: link "¿Ya tenés cuenta?" visible

STEP 3  browser_fill element="input[name='fullName']" value="Dueño Test"
        browser_fill element="input[name='email']" value="owner-test@example.com"
        browser_fill element="input[name='phone']" value="+54 11 9999-0002"
        browser_fill element="input[name='password']" value="OwnerTest1!"
        browser_fill element="input[name='confirmPassword']" value="OwnerTest1!"

STEP 4  browser_snapshot
        ASSERT: all fields filled, no validation errors yet

STEP 5  (Optional — do NOT submit to avoid creating real accounts)
        ASSERT: submit button visible and enabled
```

---

## Test 17: Navbar Links — Authenticated Client (P1)

**Goal:** Verify all expected navbar links are present and functional after login.

```
STEP 1  (login as client first — see Test 3)

STEP 2  browser_navigate url="https://vinda.app/client/agenda"
STEP 3  browser_snapshot
        ASSERT: navbar visible (fixed/sticky at top)
        ASSERT: VINDA animated logo visible, links to /client/agenda
        ASSERT: "Calendario" link active (current page)
        ASSERT: "Nuevo Turno" link → /search
        ASSERT: "Negocios" link → /companies
        ASSERT: "Familiares" link → /client/family-members
        ASSERT: notification bell icon visible
        ASSERT: user avatar/menu visible

STEP 4  browser_click element="'Negocios' link"
STEP 5  browser_snapshot
        ASSERT: URL is /companies
        ASSERT: company list/grid renders

STEP 6  browser_click element="VINDA logo"
STEP 7  browser_snapshot
        ASSERT: URL returns to /client/agenda
```

---

## Test 18: Forgot Password Flow (P1)

**Goal:** Verify password recovery entry point works and shows correct UI.

```
STEP 1  browser_navigate url="https://vinda.app/forgot-password"
STEP 2  browser_snapshot
        ASSERT: page renders (no redirect)
        ASSERT: email input field visible
        ASSERT: submit button visible
        ASSERT: "Volver al login" or similar link visible

STEP 3  browser_fill element="email input" value="test@gmail.com"
        browser_click element="submit button"

STEP 4  browser_snapshot
        ASSERT: success message visible: email sent confirmation
        OR: loading state → then success
        ASSERT: no JavaScript error
        ASSERT: message in Spanish
```

---

## EXECUTION CHECKLIST

Use this to track results across sessions:

| Test | Name                          | Priority | Last Run   | Result |
|------|-------------------------------|----------|------------|--------|
| 1    | Landing Page                  | P0       |            |        |
| 2    | Client Registration           | P0       |            |        |
| 3    | Client Login Valid            | P0       |            |        |
| 4    | Client Login Invalid          | P0       |            |        |
| 5    | Client Agenda View            | P0       |            |        |
| 6    | Search + Discovery            | P0       |            |        |
| 7    | Owner Login + Dashboard       | P0       |            |        |
| 8    | Owner Agenda Day View         | P0       |            |        |
| 9    | AI Chat Receptionist          | P0       |            |        |
| 10   | Professional Login + Briefing | P1       |            |        |
| 11   | Client Profile Management     | P1       |            |        |
| 12   | Owner Company Settings        | P1       |            |        |
| 13   | Pricing Page                  | P1       |            |        |
| 14   | Privacy/Terms Pages           | P2       |            |        |
| 15   | Admin Login + Overview        | P2       |            |        |
| 16   | Owner Register Flow           | P1       |            |        |
| 17   | Navbar Links (Client)         | P1       |            |        |
| 18   | Forgot Password               | P1       |            |        |

---

## COMMON FAILURE PATTERNS TO WATCH FOR

1. **Blank white screen** — React crash, check console for uncaught errors
2. **Redirect loop to /login** — JWT expired or ProtectedRoute role mismatch
3. **"undefined" in UI** — API response field mismatch or null not handled
4. **Spanish vs English errors** — Any English error message is a bug (should be Spanish)
5. **Spinner stuck** — API call hanging, check network tab
6. **Navbar missing** — hideNavbarRoutes list may need updating
7. **Google OAuth button below form** — UX-LOCK violation (must be above form)
8. **404 on /owner/home or /professional/agenda** — Route not registered in App.jsx
9. **companyId missing in API calls** — Multi-tenant filter bug (critical)
10. **AI chat navbar visible** — Should be hidden on /ai-chat/* routes

---

## TIPS FOR PLAYWRIGHT MCP EXECUTION

- Use `browser_snapshot` liberally — it gives full DOM state for assertions
- Use `browser_take_screenshot` for visual documentation of failures
- For form fills, prefer `[data-testid='...']` selectors when available
- For buttons without testid, use text content: `element="button containing 'Iniciar sesión'"`
- When waiting for async navigation, call `browser_snapshot` after navigation — MCP waits for page load
- For the AI chat tests, allow 5-10 seconds for Claude API responses
- Session state persists within a single MCP session — login once, run multiple tests
- To reset state between tests, either navigate to /login or call logout endpoint directly

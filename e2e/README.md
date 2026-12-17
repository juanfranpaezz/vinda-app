# E2E — Playwright (VINDA)

## Dónde está esta carpeta

En tu PC el proyecto suele ser:

`C:\Users\pezfr\OneDrive\Escritorio\VINDA`

Los E2E están **siempre** en la subcarpeta:

**`...\VINDA\e2e`**

Ejemplo absoluto:

`C:\Users\pezfr\OneDrive\Escritorio\VINDA\e2e`

---

## Requisitos

1. **MySQL** corriendo (como en `application-dev.properties`).
2. **Backend** en **`http://127.0.0.1:8080`** — perfil `dev`.
3. **Frontend** — `npm run dev` en `frontend\` (casi siempre **puerto 5173** con Vite; a veces 3000).

Comprobar API listo: en el navegador o con curl, debe responder **200**  
`http://127.0.0.1:8080/api/public/companies`

---

## FAQ plataforma VINDA (`tests/vinda-platform-faq.spec.ts`)

- **API:** `GET /api/public/help/faqs`, `GET /api/admin/faqs/**` (JWT `ADMINISTRATOR`). Si el backend **no** está en `E2E_API_URL` (default `http://127.0.0.1:8080/api`), los tests de API hacen **skip** (no fallan por `ECONNREFUSED`).
- **UI:** `/ayuda` (título); `/admin/faqs` con admin seed (`vindaappteam@gmail.com` / `REDACTED_DEV_ADMIN_PASSWORD` o `E2E_ADMIN_EMAIL` / `E2E_ADMIN_PASSWORD`).
- Ejemplo: `npx playwright test tests/vinda-platform-faq.spec.ts --project=chromium`

---

## Amigos — Fase B.4 (`tests/friends-api.spec.ts`)

- **API:** solicitud de amistad → lista entrantes → aceptar → listar amigos → eliminar; invitación con `POST /friends/invite-link`, `GET /friends/invite/{token}` **sin JWT**, y `POST /friends/invite/{token}/accept` con el invitado; token inválido → `valid: false`.
- **Usuarios:** el cliente seed `E2E_TEST_EMAIL` (default `test@gmail.com`) como usuario A; usuarios B se **registran en caliente** con `POST /auth/register` (emails `e2e.friend.*@example.com`).
- **UI:** un test abre `/client/friends` y comprueba el heading **Mis amigos** (necesita **frontend** en `E2E_BASE_URL`, p. ej. `http://localhost:5173`).
- Si el backend no está en `E2E_API_URL`, los tests hacen **skip** (no rompen CI local sin stack).
- Ejemplo: `npx playwright test tests/friends-api.spec.ts --project=chromium`

---

## Coordinación — Fase C.4 (`tests/coordination-api.spec.ts`)

- **API:** amistad entre seed + usuario auxiliar → `POST /coordination/sessions` → overlay como organizador → invitado sin join no ve overlay (400) → `join` → overlay como invitado (200). Segundo caso: primer slot `FREE` del overlay → `POST .../proposals` (A) → `POST .../proposals/{id}/respond` `ACCEPTED` (B) → `GET .../sessions/{id}` espera `RESOLVED`.
- **Sin frontend:** `npx playwright test tests/coordination-api.spec.ts --project=api` (proyecto `api` en `playwright.config.ts`, solo specs `*-api.spec.ts`).
- Con UI + auth setup: `npx playwright test tests/coordination-api.spec.ts --project=chromium`

---

## Stats owner + FAQ plataforma — BK-4 (`*-api.spec.ts`)

- **`tests/owner-stats-api.spec.ts`:** `GET /owner/companies/{id}/stats/{summary,appointments-over-time,top-services,professional-performance}` con JWT owner; cliente → 403.
- **`tests/vinda-faq-api.spec.ts`:** `GET /public/help/faqs`; admin CRUD categoría + FAQ (requiere seed `vindaappteam@gmail.com`); anon → 401/403.
- **Solo API:** `npx playwright test tests/owner-stats-api.spec.ts tests/vinda-faq-api.spec.ts --project=api`
- Sin backend: los tests hacen **skip** (no fallan por `ECONNREFUSED`).

---

## Paso 3 resuelto: FAQ presets sin adivinar URL (Windows)

**No hace falta** escribir a mano `E2E_BASE_URL` si usás el script.

### Opción A — Desde la carpeta `e2e` (recomendado)

Abrí **PowerShell** y pegá (ajustá la ruta si tu disco o carpeta distinta):

```powershell
cd C:\Users\pezfr\OneDrive\Escritorio\VINDA\e2e
npm install
npx playwright install
.\run-company-faq.ps1
```

El script:

- Se queda solo en la carpeta correcta.
- Comprueba el **backend** (`/public/companies`).
- **Detecta** el frontend (`localhost` primero, luego `127.0.0.1`; si queda `127.0.0.1`, lo **normaliza a `localhost`** para CORS).
- Ejecuta **`company-faq-presets.spec.ts`**.

### Opción B — Desde la raíz del repo VINDA

```powershell
cd C:\Users\pezfr\OneDrive\Escritorio\VINDA
.\e2e\run-company-faq.ps1
```

(Si Windows bloquea scripts: clic derecho → Propiedades → desbloquear, o ya usamos `Bypass` en npm.)

### Opción C — Con npm (misma lógica que el script)

```powershell
cd C:\Users\pezfr\OneDrive\Escritorio\VINDA\e2e
npm run test:company-faq:local
```

### Si tu Vite usa otro puerto (ej. 5174)

Usá **`localhost`** en la URL del **navegador** (Playwright) para que coincida con CORS del backend:

```powershell
cd C:\Users\pezfr\OneDrive\Escritorio\VINDA\e2e
$env:E2E_BASE_URL = "http://localhost:5174"
npm run test:company-faq
```

### Si el API no está en 127.0.0.1:8080

```powershell
$env:E2E_API_URL = "http://127.0.0.1:8080/api"
```

(ajustá host/puerto).

---

## Variables (referencia)

| Variable | Valor típico |
|----------|----------------|
| `E2E_API_URL` | `http://127.0.0.1:8080/api` (peticiones **Node**/Playwright `request`) |
| `E2E_BASE_URL` | **`http://localhost:5173`** (Vite) — el **browser** debe usar `localhost` para que el `Origin` coincida con CORS del backend |

> **Windows:** `127.0.0.1` en **`E2E_API_URL`** evita `ECONNREFUSED ::1` en llamadas desde Node. Si abrís el front con **`http://127.0.0.1:5173`**, las fetch del browser suelen fallar con CORS (el backend lista `http://localhost:5173`, no `127.0.0.1`).

---

## Toda la suite E2E

```powershell
cd C:\Users\pezfr\OneDrive\Escritorio\VINDA\e2e
npx playwright test
```

O desde la raíz del repo:

```powershell
.\qa\run-e2e.ps1
```

---

## Qué cubre `company-faq-presets.spec.ts`

- Login owner; elige empresa **owned** vía `GET .../settings/visibility` por cada company del listado; luego `PUT .../visibility` con `visibleInPublicSearch: true`.
- API: presets, `presetFaqs` público, POST view, toggle visibilidad.
- UI: perfil público pestaña FAQ + “Sugerida”; muro `/owner/company-wall` (bloque VINDA + “vistas”).

Requiere `playwright/.auth/owner.json` (el proyecto **setup** corre antes de **chromium**).

---

## Nota sobre el asistente en Cursor

A veces el terminal integrado **sí** alcanza tu backend/front en la misma PC (Node/Playwright pueden conectar). Otras veces el sandbox **no** expone tu loopback: en ese caso corré los E2E en **tu** PowerShell. Este README y `run-company-faq.ps1` están pensados para que funcione en ambos casos sin adivinar URLs.

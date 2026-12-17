import { type Page, type APIRequestContext, type APIResponse } from '@playwright/test';

/** Default 127.0.0.1 evita ECONNREFUSED ::1 en Windows cuando Tomcat solo escucha IPv4. */
const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

/** Login solo por API; devuelve el body (token, etc.) sin tocar la página. */
export async function loginViaRequest(
  request: APIRequestContext,
  email: string,
  password: string
): Promise<LoginResponse> {
  const res = await request.post(`${API_BASE}/auth/login`, {
    data: { email, password },
  });
  if (!res.ok()) {
    throw new Error(`Login API falló: ${res.status()} — ${await res.text()}`);
  }
  return res.json();
}

/**
 * Asegura que el owner tenga al menos una empresa (para que /search muestre tarjetas).
 * Si ya tiene empresa (check-setup), no hace nada. Si no, llama a complete-setup.
 * Si complete-setup devuelve newToken (JWT con role=OWNER), lo retorna para que el caller
 * lo use en las siguientes peticiones; si no, retorna undefined (seguir con el token actual).
 */
export async function ensureOwnerCompany(
  request: APIRequestContext,
  token: string
): Promise<string | undefined> {
  const headers = { Authorization: `Bearer ${token}` };
  const check = await request.get(`${API_BASE}/auth/owner/check-setup`, { headers });
  if (!check.ok()) return undefined;
  const checkBody = await check.json();
  if (checkBody.hasCompany) return undefined;

  const config = {
    ownerType: 'COMPANY_OWNER',
    ownerIsProfessional: true,
    hasEmployees: false,
    branchType: 'SINGLE',
    hasMultipleRooms: false,
    professionalsPerAppointment: 'ONE',
    clientsPerAppointment: 'ONE',
    branchAddress: 'Av. E2E Test 123',
    defaultSlotMinutes: 45,
    minHoursBeforeCancel: 24,
    maxStrikes: 3,
    allowEmergencyBooking: false,
  };
  const res = await request.post(
    `${API_BASE}/auth/owner/complete-setup?companyName=E2E+Test+Company`,
    { headers, data: config }
  );
  if (res.ok()) {
    const body = await res.json();
    return body?.newToken ?? undefined;
  }
  const text = await res.text();
  if (res.status() === 400) return undefined;
  console.warn(`⚠️ ensureOwnerCompany: ${res.status()} — ${text.slice(0, 200)}`);
  return undefined;
}

/**
 * Retry wrapper for API calls that may hit rate limiting (429).
 * Waits and retries up to `maxRetries` times with exponential backoff.
 */
export async function withRetry(
  fn: () => Promise<APIResponse>,
  maxRetries = 2,
  baseDelayMs = 2000
): Promise<APIResponse> {
  let res = await fn();
  for (let i = 0; i < maxRetries && res.status() === 429; i++) {
    await new Promise(r => setTimeout(r, baseDelayMs * (i + 1)));
    res = await fn();
  }
  return res;
}

export interface LoginResponse {
  token: string;
  refreshToken?: string;
  userId: number;
  email: string;
  role: string;
  profileId?: number;
}

/**
 * Credenciales de test por defecto.
 * Coinciden con los defaultValues hardcodeados en Login.jsx para dev.
 * Sobreescribibles con variables de entorno E2E_TEST_EMAIL / E2E_TEST_PASSWORD.
 */
export const TEST_CREDENTIALS = {
  email: process.env.E2E_TEST_EMAIL ?? 'test@gmail.com',
  password: process.env.E2E_TEST_PASSWORD ?? 'Coco1010',
};

export const OWNER_CREDENTIALS = {
  email: process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com',
  password: process.env.E2E_OWNER_PASSWORD ?? 'Coco1010',
};

export const PROF_CREDENTIALS = {
  email: process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com',
  password: process.env.E2E_PROF_PASSWORD ?? 'Coco1010',
};

/** Cliente A — seeded con ChatRoom activa. Usar en tests de chat. */
export const CLIENT_A_CREDENTIALS = {
  email: process.env.E2E_CLIENT_A_EMAIL ?? 'cliente_a@test.com',
  password: process.env.E2E_CLIENT_A_PASSWORD ?? 'Test1234!',
};

/** Plataforma FAQ admin — coincide con AdminSeeder (runs in all profiles). */
export const ADMIN_CREDENTIALS = {
  email: process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com',
  password: process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD',
};

/**
 * Login vía API: obtiene JWT e inyecta en localStorage.
 * Evita pasar por la UI de login en tests que necesitan estar autenticados
 * pero no están probando el flujo de login en sí.
 *
 * @param navigateTo  Ruta a la que navegar después de inyectar el token.
 *                    Pasar null para no navegar.
 */
export async function loginViaAPI(
  page: Page,
  request: APIRequestContext,
  email: string,
  password: string,
  navigateTo: string | null = '/client/agenda'
): Promise<LoginResponse> {
  const res = await request.post(`${API_BASE}/auth/login`, {
    data: { email, password },
  });

  if (!res.ok()) {
    throw new Error(
      `Login API falló: ${res.status()} — ` +
        `¿Backend corriendo en ${API_BASE}? Body: ${await res.text()}`
    );
  }

  const body: LoginResponse = await res.json();

  // El frontend requiere vinda_user para considerar la sesión válida (AuthContext).
  const userData = {
    id: body.userId,
    email: body.email,
    role: body.role ?? 'CLIENT',
  };

  // Pre-fetch company context for OWNER/PROFESSIONAL roles so that
  // AuthContext.currentCompany is available immediately (avoids timeouts
  // waiting for the async role-fetch on page load).
  let companyId: string | null = null;
  let companyRole: string | null = null;
  try {
    const rolesRes = await request.get(`${API_BASE}/auth/user/roles`, {
      headers: { Authorization: `Bearer ${body.token}` },
    });
    if (rolesRes.ok()) {
      const rolesBody = await rolesRes.json();
      const companies: Array<{ companyId: number; role: string }> =
        rolesBody.companies || [];
      if (companies.length > 0) {
        // Match the priority used by AuthContext: OWNER > SUPERVISOR > PROFESSIONAL
        const ROLE_PRIORITY = ['OWNER', 'SUPERVISOR', 'PROFESSIONAL'];
        const best =
          ROLE_PRIORITY.map((r) => companies.find((c) => c.role === r)).find(
            Boolean,
          ) || companies[0];
        companyId = best.companyId.toString();
        companyRole = best.role;
      }
    }
  } catch {
    // Non-fatal: AuthContext will fetch roles on its own
  }

  // Primero navegar al origen para tener acceso al localStorage del dominio correcto.
  // Timeout corto para que el auth setup falle rápido si el frontend no está (y pueda hacer skip).
  await page.goto('/', { timeout: 8000 });
  await page.evaluate(
    ({ token, refreshToken, user, cId, cRole }) => {
      localStorage.setItem('vinda_token', token);
      if (refreshToken) localStorage.setItem('vinda_refresh_token', refreshToken);
      localStorage.setItem('vinda_user', JSON.stringify(user));
      if (cId) localStorage.setItem('vinda_current_company_id', cId);
      if (cRole) localStorage.setItem('vinda_current_role', cRole);
    },
    {
      token: body.token,
      refreshToken: body.refreshToken ?? null,
      user: userData,
      cId: companyId,
      cRole: companyRole,
    },
  );

  if (navigateTo) {
    await page.goto(navigateTo, { timeout: 10000 });
  }

  return body;
}

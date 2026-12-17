/**
 * FAQ plataforma VINDA: API pública /admin + smoke UI /ayuda y /admin/faqs.
 *
 * Requiere backend (E2E_API_URL). Tests de admin hacen skip si no existe usuario
 * admin seed (p. ej. vindaappteam@gmail.com — AdminSeeder runs in all profiles).
 */
import { test, expect, type APIRequestContext } from '@playwright/test';
import {
  loginViaAPI,
  loginViaRequest,
  ADMIN_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

async function tryAdminLogin(request: APIRequestContext) {
  try {
    const login = await loginViaRequest(
      request,
      ADMIN_CREDENTIALS.email,
      ADMIN_CREDENTIALS.password
    );
    if (login.role !== 'ADMINISTRATOR') return null;
    return login;
  } catch {
    return null;
  }
}

test.describe('VINDA FAQ plataforma — API pública', () => {
  let backendUp = false;

  test.beforeAll(async ({ request }) => {
    try {
      const r = await request.get(`${API_BASE}/public/help/faqs`, {
        timeout: 8000,
      });
      backendUp = r.status() > 0;
    } catch {
      backendUp = false;
    }
  });

  test('GET /public/help/faqs?locale=es — 200 y estructura', async ({
    request,
  }) => {
    test.skip(!backendUp, 'Backend no alcanzable (¿8080 + E2E_API_URL?)');
    const res = await request.get(`${API_BASE}/public/help/faqs`, {
      params: { locale: 'es' },
    });
    const text = await res.text();
    expect(res.status(), text).toBe(200);
    const body = JSON.parse(text) as unknown[];
    expect(Array.isArray(body)).toBeTruthy();
    for (const cat of body) {
      const c = cat as Record<string, unknown>;
      expect(typeof c.name).toBe('string');
      expect(Array.isArray(c.faqs)).toBeTruthy();
    }
  });

  test('GET /public/help/faqs sin locale — 200', async ({ request }) => {
    test.skip(!backendUp, 'Backend no alcanzable');
    const res = await request.get(`${API_BASE}/public/help/faqs`);
    expect(res.ok(), await res.text()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
  });
});

test.describe('VINDA FAQ plataforma — API admin', () => {
  let backendUp = false;

  test.beforeAll(async ({ request }) => {
    try {
      const r = await request.get(`${API_BASE}/public/help/faqs`, {
        timeout: 8000,
      });
      backendUp = r.status() > 0;
    } catch {
      backendUp = false;
    }
  });

  test('GET /admin/faqs/categories — JWT ADMINISTRATOR', async ({ request }) => {
    test.skip(!backendUp, 'Backend no alcanzable');
    const login = await tryAdminLogin(request);
    test.skip(!login, 'Admin seed no disponible (login falló o rol distinto)');

    const res = await request.get(`${API_BASE}/admin/faqs/categories`, {
      headers: { Authorization: `Bearer ${login!.token}` },
    });
    expect(res.ok(), await res.text()).toBeTruthy();
    const cats = await res.json();
    expect(Array.isArray(cats)).toBeTruthy();
  });

  test('GET /admin/faqs — lista preguntas', async ({ request }) => {
    test.skip(!backendUp, 'Backend no alcanzable');
    const login = await tryAdminLogin(request);
    test.skip(!login, 'Admin seed no disponible');

    const res = await request.get(`${API_BASE}/admin/faqs`, {
      headers: { Authorization: `Bearer ${login!.token}` },
    });
    expect(res.ok(), await res.text()).toBeTruthy();
    const list = await res.json();
    expect(Array.isArray(list)).toBeTruthy();
  });

  test('sin JWT — /admin/faqs/categories debe ser 401 o 403', async ({
    request,
  }) => {
    test.skip(!backendUp, 'Backend no alcanzable');
    const res = await request.get(`${API_BASE}/admin/faqs/categories`);
    expect([401, 403]).toContain(res.status());
  });
});

test.describe('VINDA FAQ plataforma — UI', () => {
  test('/ayuda — título Centro de ayuda o Help center', async ({ page }) => {
    await page.goto('/ayuda');
    await expect(
      page.getByRole('heading', {
        level: 1,
        name: /Centro de ayuda|Help center/,
      })
    ).toBeVisible({ timeout: 20000 });
  });

  test('/admin/faqs — panel admin (requiere seed admin)', async ({
    page,
    request,
  }) => {
    const login = await tryAdminLogin(request);
    test.skip(!login, 'Admin seed no disponible');

    await loginViaAPI(
      page,
      request,
      ADMIN_CREDENTIALS.email,
      ADMIN_CREDENTIALS.password,
      '/admin/faqs'
    );
    await expect(
      page.getByRole('heading', { name: 'FAQ plataforma VINDA' })
    ).toBeVisible({ timeout: 20000 });
  });
});

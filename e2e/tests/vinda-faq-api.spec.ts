/**
 * FAQ plataforma VINDA — API pública + admin CRUD (solo request).
 * Proyecto Playwright `api`. Admin requiere seed vindaappteam@gmail.com (AdminSeeder runs in all profiles).
 */
import { test, expect, type APIRequestContext } from '@playwright/test';
import { loginViaRequest, ADMIN_CREDENTIALS } from '../helpers/auth';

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

test.describe('vinda-faq-api — público', () => {
  let backendUp = false;

  test.beforeAll(async ({ request }) => {
    try {
      const r = await request.get(`${API_BASE}/public/help/faqs`, { timeout: 8000 });
      backendUp = r.ok() || r.status() === 404;
    } catch {
      backendUp = false;
    }
  });

  test('GET /public/help/faqs — 200 array categorías', async ({ request }) => {
    test.skip(!backendUp, 'Backend no disponible');
    const res = await request.get(`${API_BASE}/public/help/faqs`);
    expect(res.ok(), await res.text()).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body)).toBeTruthy();
  });
});

test.describe('vinda-faq-api — admin CRUD', () => {
  let backendUp = false;

  test.beforeAll(async ({ request }) => {
    try {
      const r = await request.get(`${API_BASE}/public/help/faqs`, { timeout: 8000 });
      backendUp = r.ok() || r.status() === 404;
    } catch {
      backendUp = false;
    }
  });

  test('categoría + FAQ crear / actualizar / eliminar', async ({ request }) => {
    test.skip(!backendUp, 'Backend no disponible');
    const login = await tryAdminLogin(request);
    test.skip(!login, 'Admin seed no disponible');

    const h = { Authorization: `Bearer ${login!.token}`, 'Content-Type': 'application/json' };
    const suffix = Date.now();
    const slug = `e2e-api-${suffix}`;

    const catRes = await request.post(`${API_BASE}/admin/faqs/categories`, {
      headers: h,
      data: {
        slug,
        nameEs: `E2E API ${suffix}`,
        nameEn: `E2E API ${suffix}`,
        displayOrder: 999,
        isActive: true,
      },
    });
    expect(catRes.status(), await catRes.text()).toBe(201);
    const category = await catRes.json();
    const categoryId = category.id as number;
    expect(categoryId).toBeTruthy();

    const faqRes = await request.post(`${API_BASE}/admin/faqs`, {
      headers: h,
      data: {
        categoryId,
        translationKey: `e2e.faq.api.${suffix}`,
        locale: 'es',
        question: '¿Pregunta E2E API?',
        answer: 'Respuesta E2E API.',
        displayOrder: 0,
        isActive: true,
      },
    });
    expect(faqRes.status(), await faqRes.text()).toBe(201);
    const faq = await faqRes.json();
    const faqId = faq.id as number;
    expect(faqId).toBeTruthy();

    const putRes = await request.put(`${API_BASE}/admin/faqs/${faqId}`, {
      headers: h,
      data: {
        categoryId,
        translationKey: `e2e.faq.api.${suffix}`,
        locale: 'es',
        question: '¿Pregunta E2E API actualizada?',
        answer: 'Respuesta actualizada.',
        displayOrder: 1,
        isActive: true,
      },
    });
    expect(putRes.ok(), await putRes.text()).toBeTruthy();

    const delFaq = await request.delete(`${API_BASE}/admin/faqs/${faqId}`, { headers: h });
    expect(delFaq.status()).toBe(204);

    const delCat = await request.delete(`${API_BASE}/admin/faqs/categories/${categoryId}`, {
      headers: h,
    });
    expect(delCat.status()).toBe(204);
  });

  test('sin JWT — POST /admin/faqs debe ser 401 o 403', async ({ request }) => {
    test.skip(!backendUp, 'Backend no disponible');
    const res = await request.post(`${API_BASE}/admin/faqs`, {
      data: {
        categoryId: 1,
        translationKey: 'x',
        locale: 'es',
        question: 'q',
        answer: 'a',
        displayOrder: 0,
        isActive: true,
      },
    });
    expect([401, 403]).toContain(res.status());
  });
});

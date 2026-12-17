/**
 * FAQ presets VINDA: API owner/público + smoke UI (muro owner + perfil público).
 *
 * Requiere: backend en E2E_API_URL (default http://127.0.0.1:8080/api) y seed/owner con empresa.
 * UI requiere: frontend en E2E_BASE_URL (default http://localhost:3000; Vite suele usar :5173) y auth setup (owner.json).
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

/** Preset que siempre existe en buildGeneratedPresets (cancelación). */
const STABLE_PRESET_KEY = 'CANCELLATION_POLICY';

test.describe('Company FAQ presets', () => {
  let ownerToken: string;
  let companyId: number;

  test.beforeAll(async ({ request }) => {
    const login = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = login.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'GET /owner/companies debe responder OK').toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content ?? companies.data ?? [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);

    // GET /owner/companies puede devolver empresas donde el user es profesional
    // además de las que posee. Encontramos la que realmente nos pertenece
    // probando un GET settings/visibility (usa resolveAndValidate → 403 si no es owner).
    for (const c of list) {
      const probe = await request.get(
        `${API_BASE}/owner/companies/${c.id}/settings/visibility`,
        { headers: { Authorization: `Bearer ${ownerToken}` } }
      );
      if (probe.ok()) {
        companyId = c.id;
        break;
      }
    }
    expect(companyId, 'Debe haber al menos una empresa owned por este user').toBeTruthy();

    // Perfil público GET /public/companies/{id} exige visibleInPublicSearch=true
    const visRes = await request.put(
      `${API_BASE}/owner/companies/${companyId}/settings/visibility`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: { visibleInPublicSearch: true },
      }
    );
    expect(
      visRes.ok(),
      `PUT settings/visibility debe OK para E2E público (status ${visRes.status()})`
    ).toBeTruthy();
  });

  const ownerJsonHeaders = () => ({
    Authorization: `Bearer ${ownerToken}`,
    'Content-Type': 'application/json',
  });

  const wallPresetsBase = () => `${API_BASE}/owner/companies/${companyId}/faqs/presets`;

  test('API: owner lista presets — GET /faqs/presets → array con presetKey', async ({
    request,
  }) => {
    const res = await request.get(wallPresetsBase(), {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), `GET presets debe ser OK (status ${res.status()})`).toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Presets debe ser array').toBeTruthy();
    expect(body.length, 'Debe haber al menos un preset generado').toBeGreaterThan(0);
    const keys = body.map((p: { presetKey?: string }) => p.presetKey);
    expect(keys).toContain(STABLE_PRESET_KEY);
    const row = body.find((p: { presetKey?: string }) => p.presetKey === STABLE_PRESET_KEY);
    expect(row).toHaveProperty('question');
    expect(row).toHaveProperty('answer');
    expect(row).toHaveProperty('hidden');
  });

  test('API: perfil público incluye presetFaqs', async ({ request }) => {
    const res = await request.get(`${API_BASE}/public/companies/${companyId}`);
    expect(res.ok(), `GET público empresa ${res.status()}`).toBeTruthy();
    const body = await res.json();
    expect(body).toHaveProperty('presetFaqs');
    expect(Array.isArray(body.presetFaqs)).toBeTruthy();
    expect(body.presetFaqs.length, 'Al menos un preset visible al público').toBeGreaterThan(0);
    const pubKeys = body.presetFaqs.map((p: { presetKey: string }) => p.presetKey);
    expect(pubKeys).toContain(STABLE_PRESET_KEY);
  });

  test('API: POST tracking vista preset — 204', async ({ request }) => {
    const url = `${API_BASE}/public/companies/${companyId}/faqs/presets/${encodeURIComponent(STABLE_PRESET_KEY)}/view`;
    const res = await request.post(url);
    expect(res.status(), 'Track preset view debe ser 204').toBe(204);
  });

  test('API: ocultar/mostrar preset afecta presetFaqs públicos', async ({ request }) => {
    const visibilityUrl = `${wallPresetsBase()}/${encodeURIComponent(STABLE_PRESET_KEY)}/visibility`;

    const hideRes = await request.put(visibilityUrl, {
      headers: ownerJsonHeaders(),
      data: { hidden: true },
    });
    expect([200, 204], 'Ocultar preset').toContain(hideRes.status());

    const pubHidden = await request.get(`${API_BASE}/public/companies/${companyId}`);
    expect(pubHidden.ok()).toBeTruthy();
    const bodyHidden = await pubHidden.json();
    const keysHidden = (bodyHidden.presetFaqs ?? []).map((p: { presetKey: string }) => p.presetKey);
    expect(keysHidden).not.toContain(STABLE_PRESET_KEY);

    const showRes = await request.put(visibilityUrl, {
      headers: ownerJsonHeaders(),
      data: { hidden: false },
    });
    expect([200, 204], 'Mostrar preset').toContain(showRes.status());

    const pubShown = await request.get(`${API_BASE}/public/companies/${companyId}`);
    expect(pubShown.ok()).toBeTruthy();
    const bodyShown = await pubShown.json();
    const keysShown = (bodyShown.presetFaqs ?? []).map((p: { presetKey: string }) => p.presetKey);
    expect(keysShown).toContain(STABLE_PRESET_KEY);
  });

  test('UI: perfil público — pestaña FAQ y acordeón (sin login)', async ({ page }) => {
    test.setTimeout(60000);

    await page.goto(`/companies/${companyId}`, { waitUntil: 'domcontentloaded', timeout: 30000 });
    await page.getByRole('button', { name: /FAQ/i }).first().click();
    await expect(page.getByRole('heading', { name: /Preguntas frecuentes/i })).toBeVisible({
      timeout: 20000,
    });
    const presetRow = page.getByRole('button', { name: /Sugerida/i }).first();
    await expect(presetRow).toBeVisible({ timeout: 15000 });
    await presetRow.click();
    await expect(
      page.getByText(/anticipación|Podés cancelar|cancelar tu turno/i).first()
    ).toBeVisible({ timeout: 10000 });
  });

  test.describe('UI owner (storageState)', () => {
    test.use({ storageState: 'playwright/.auth/owner.json' });

    test('UI: muro empresa — pestaña FAQs y bloque VINDA', async ({ page }) => {
      test.setTimeout(90000);

      await page.goto('/owner/company-wall', { waitUntil: 'domcontentloaded', timeout: 30000 });
      if (page.url().includes('/login')) {
        throw new Error(
          'Sesión owner inválida (redirigió a /login). Corré auth.setup con frontend+backend encendidos.'
        );
      }
      await page.getByRole('button', { name: /Preguntas Frecuentes/i }).click();
      await expect(page.getByText('Preguntas sugeridas (VINDA)')).toBeVisible({ timeout: 25000 });
      await expect(page.getByText(/vistas ·/i).first()).toBeVisible({ timeout: 20000 });
    });
  });
});

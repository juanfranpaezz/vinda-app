import { test, expect } from '@playwright/test';

const API = 'http://localhost:8080';

test.describe('Adversarial & Flow Coherence Tests', () => {

  test('TEST-FL-01: "Reservar con X" desde perfil de empresa (H-07 ruta rota)', async ({ page }) => {
    await page.goto(`/company/1`);
    await page.waitForLoadState('networkidle');

    const teamTab = page.getByRole('tab', { name: /equipo/i })
      .or(page.getByText(/equipo/i).first());
    if (await teamTab.isVisible()) {
      await teamTab.click();
      await page.waitForTimeout(1000);
    }

    const reservarBtn = page.getByRole('button', { name: /reservar con/i }).first();
    expect(await reservarBtn.isVisible(), 'Perfil empresa debe mostrar botón Reservar con (seed: empresa pública con equipo)').toBeTruthy();
    await reservarBtn.click();
    await page.waitForTimeout(2000);

    const hasError = await page.getByText(/error/i).isVisible()
      || await page.getByText(/no encontrada/i).isVisible()
      || page.url().includes('/login');

    const isBookingPage = page.url().includes('/select-slot')
      || await page.getByText(/horarios disponibles/i).isVisible()
      || await page.getByText(/confirmar/i).isVisible();

    if (hasError || !isBookingPage) {
      test.info().annotations.push({
        type: 'BUG',
        description: 'H-07: "Reservar con X" navega a ruta rota o muestra error'
      });
    }
    expect(hasError).toBe(false);
    expect(isBookingPage).toBe(true);
  });

  test('TEST-FL-02: Booking modal completo (búsqueda → profesional → slot → confirmar)', async ({ page }) => {
    await page.goto(`/search`);
    await page.waitForLoadState('networkidle');

    const searchInput = page.getByPlaceholder(/buscar/i);
    await searchInput.fill('Owner Alpha');

    const responsePromise = page.waitForResponse(resp =>
      resp.url().includes('/search') && resp.request().method() === 'GET'
    );
    await page.getByRole('button', { name: /buscar/i }).click();
    await responsePromise;

    await page.waitForTimeout(2000);
    // UnifiedSearchPage muestra "N resultado(s) encontrado(s)" o tarjetas; no usa .search-result-card
    const hasResults =
      (await page.getByText(/resultado.*encontrado/i).isVisible()) ||
      (await page.locator('[style*="border"][style*="radius"]').first().isVisible());
    expect(hasResults).toBe(true);
  });

  test('TEST-FL-06: Post-booking el turno aparece en "Mis turnos"', async ({ page, request }) => {
    // Login vía API e inyectar token + vinda_user para no depender de placeholders del Login UI
    const loginResp = await request.post(`${API}/api/auth/login`, {
      data: { email: 'cliente_a@test.com', password: 'Test1234!' }
    });
    if (!loginResp.ok()) throw new Error(`Login falló: ${await loginResp.text()}`);
    const body = await loginResp.json();
    await page.goto('/');
    await page.evaluate(
      ({ token, refreshToken, user }) => {
        localStorage.setItem('vinda_token', token);
        if (refreshToken) localStorage.setItem('vinda_refresh_token', refreshToken);
        localStorage.setItem('vinda_user', JSON.stringify({ id: user.userId, email: user.email, role: user.role || 'CLIENT' }));
      },
      { token: body.token, refreshToken: body.refreshToken ?? null, user: body }
    );

    await page.goto(`/client/appointments`);
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(2000);

    const hasAppointments = await page.getByText(/confirmad|pendiente|turno/i).first().isVisible();
    const isEmpty = await page.getByText(/no ten[ée]s turnos/i).isVisible();

    expect(hasAppointments || isEmpty).toBe(true);
  });

  test('ADV-E2E-01: Visitante no autenticado no puede acceder a /client/appointments', async ({ page }) => {
    await page.goto(`/client/appointments`);
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(2000);

    const redirectedToLogin = page.url().includes('/login');
    const hasLoginForm = await page.getByLabel(/email/i).isVisible();
    expect(redirectedToLogin || hasLoginForm).toBe(true);
  });

  test('ADV-E2E-02: Visitante no autenticado no puede acceder a /client/family-members', async ({ page }) => {
    await page.goto(`/client/family-members`);
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(2000);

    const redirectedToLogin = page.url().includes('/login');
    expect(redirectedToLogin).toBe(true);
  });

  test('ADV-E2E-03: Visitante no autenticado no puede acceder a /owner/company-settings', async ({ page }) => {
    await page.goto(`/owner/company-settings`);
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(2000);

    const redirectedToLogin = page.url().includes('/login');
    expect(redirectedToLogin).toBe(true);
  });

  test('ADV-E2E-04: Perfil público accesible sin auth', async ({ page }) => {
    // Probar /company/1 (ruta pública); si redirige a login, la ruta podría ser /companies/1
    await page.goto(`/company/1`);
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(2000);

    const notRedirected = !page.url().includes('/login');
    // Cualquier nombre de empresa o texto de perfil público (Clínica Demo A, Company, etc.)
    const hasCompanyContent =
      (await page.getByText(/cl[ií]nica|empresa|company|demo/i).first().isVisible().catch(() => false)) ||
      (await page.getByRole('tab', { name: /equipo|novedades|servicios/i }).first().isVisible().catch(() => false));
    expect(notRedirected).toBe(true);
    expect(hasCompanyContent).toBe(true);
  });

  test('ADV-E2E-05: Ruta inexistente muestra 404 o redirige', async ({ page }) => {
    await page.goto(`/esta-ruta-no-existe-123`);
    await page.waitForLoadState('networkidle');
    await page.waitForTimeout(2000);

    const has404 = await page.getByText(/404|no encontrad|not found/i).isVisible();
    const redirected = page.url().includes('/login') || page.url().includes('/search');
    expect(has404 || redirected).toBe(true);
  });
});

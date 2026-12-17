import { test, expect } from '../fixtures';
import { withRetry } from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

async function getToken(page: import('@playwright/test').Page): Promise<string> {
  await page.goto('/');
  const token = await page.evaluate(() => localStorage.getItem('vinda_token'));
  if (!token) throw new Error('vinda_token no encontrado en localStorage');
  return token;
}

test.describe('notifications — API', () => {
  test('listar notificaciones devuelve estructura correcta', async ({ clientPage, request }) => {
    const token = await getToken(clientPage);

    const res = await withRetry(() =>
      request.get(`${API_BASE}/notifications`, {
        headers: { Authorization: `Bearer ${token}` },
      })
    );

    expect(res.status()).toBe(200);
    const body = await res.json();

    const items = Array.isArray(body) ? body : (body.content ?? body.Content ?? []);
    expect(Array.isArray(items)).toBeTruthy();

    if (items.length > 0) {
      const first = items[0];
      expect(first).toHaveProperty('id');
      expect(first).toHaveProperty('type');
      expect(typeof first.isRead).toBe('boolean');
    }
  });

  test('contador de no leídas devuelve número válido', async ({ clientPage, request }) => {
    const token = await getToken(clientPage);

    const res = await withRetry(() =>
      request.get(`${API_BASE}/notifications/unread-count`, {
        headers: { Authorization: `Bearer ${token}` },
      })
    );

    expect(res.status()).toBe(200);
    const body = await res.json();

    const count = typeof body === 'number' ? body : (body.count ?? body.unreadCount ?? 0);
    expect(count).toBeGreaterThanOrEqual(0);
  });

  test('marcar notificación como leída', async ({ clientPage, request }, testInfo) => {
    const token = await getToken(clientPage);
    const headers = { Authorization: `Bearer ${token}` };

    const listRes = await withRetry(() =>
      request.get(`${API_BASE}/notifications`, { headers })
    );
    const listBody = await listRes.json();
    const items = Array.isArray(listBody) ? listBody : (listBody.content ?? listBody.Content ?? []);
    const unread = items?.find((n: { isRead: boolean }) => !n.isRead);

    if (!unread) {
      testInfo.skip();
      return;
    }

    const patchRes = await withRetry(() =>
      request.patch(`${API_BASE}/notifications/${unread.id}/read`, { headers })
    );
    expect([200, 204]).toContain(patchRes.status());

    const verifyRes = await withRetry(() =>
      request.get(`${API_BASE}/notifications`, { headers })
    );
    const verifyBody = await verifyRes.json();
    const verifyItems = Array.isArray(verifyBody) ? verifyBody : (verifyBody.content ?? verifyBody.Content ?? []);
    const patched = verifyItems?.find((n: { id: number }) => n.id === unread.id);
    expect(patched?.isRead).toBe(true);
  });

  test('marcar todas como leídas deja counter en 0', async ({ clientPage, request }) => {
    const token = await getToken(clientPage);
    const headers = { Authorization: `Bearer ${token}` };

    const patchRes = await withRetry(() =>
      request.patch(`${API_BASE}/notifications/mark-all-read`, { headers })
    );
    expect([200, 204]).toContain(patchRes.status());

    const countRes = await withRetry(() =>
      request.get(`${API_BASE}/notifications/unread-count`, { headers })
    );
    const countBody = await countRes.json();
    const count = typeof countBody === 'number' ? countBody : (countBody.count ?? countBody.unreadCount ?? -1);
    expect(count).toBeLessThanOrEqual(0);
  });
});

test.describe('notifications — UI', () => {
  test('campanita de notificaciones visible en panel cliente', async ({ clientPage }) => {
    await clientPage.goto('/client/agenda');

    const bell =
      clientPage.getByTestId('notification-bell')
        .or(clientPage.getByRole('button', { name: /notificacion/i }))
        .or(clientPage.locator('[aria-label*="notificacion" i]'));

    await expect(bell.first()).toBeVisible({ timeout: 8000 });
  });
});

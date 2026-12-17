import { test, expect } from '@playwright/test';
import { smokeLogin, rateLimitDelay } from '../../helpers/smoke-auth';

/**
 * Config-divergence smoke test — Owner Notes Privacy
 *
 * Tests that the client notes endpoint returns STRUCTURALLY DIFFERENT data
 * based on the ownerCanReadNotes setting.
 *
 * Axes covered:
 *   I — ownerCanReadNotes (Company field)
 *       - true: GET /owner/clients/{id}/notes returns full note content
 *       - false: returns count only, content=null (Ley 25.326 compliance)
 *
 * Special case:
 *   N-03 — Health category companies: ownerCanReadNotes forced to false
 *   regardless of what the owner sets.
 *   Evidence: CompanyConfigurationServiceImpl.java:137-141
 *
 * Evidence:
 *   OwnerClientsController.java:246 — conditional content vs count
 *   ClientNoteServiceImpl.java:129 — response DTO shaped differently
 *   ClientNote.java:79 — archived flag behavior differs on professional departure
 */

const OWNER_EMAIL = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
const OWNER_PASSWORD = process.env.E2E_OWNER_PASSWORD ?? 'Coco1010';
const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
const CLIENT_PASSWORD = process.env.E2E_TEST_PASSWORD ?? 'Coco1010';

test.describe('Config-Divergence: Owner Notes Privacy', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let firstClientId: number | undefined;

  // Config snapshot
  let ownerCanReadNotes: boolean | undefined;
  let companyCategory: string | undefined;

  /** Health-related categories where ownerCanReadNotes is forced to false per Ley 25.326 */
  const HEALTH_CATEGORIES = ['health', 'salud', 'clinic', 'medico', 'medicina', 'psychology', 'psicologia'];

  test.beforeAll(async ({ request }) => {
    ownerToken = await smokeLogin(request, OWNER_EMAIL, OWNER_PASSWORD);
    await rateLimitDelay(2000);
    clientToken = await smokeLogin(request, CLIENT_EMAIL, CLIENT_PASSWORD);

    if (!ownerToken) return;

    // Resolve companyId
    const companiesRes = await request.get('/api/owner/companies', {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (companiesRes.ok()) {
      const data = await companiesRes.json();
      const list = Array.isArray(data) ? data : (data.content ?? []);
      if (list.length > 0) {
        const company = list[0] as Record<string, unknown>;
        companyId = company.id as number;
        companyCategory = company.category as string ?? company.industryCategory as string;
      }
    }

    if (!companyId) return;

    // Read configuration to get ownerCanReadNotes
    const configRes = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (configRes.ok()) {
      const body = await configRes.json() as Record<string, unknown>;
      ownerCanReadNotes = body.ownerCanReadNotes as boolean ?? true;
    }

    // Fallback: read from company detail
    if (ownerCanReadNotes === undefined) {
      const companyRes = await request.get(`/api/owner/companies/${companyId}`, {
        headers: { Authorization: `Bearer ${ownerToken}` },
      });
      if (companyRes.ok()) {
        const body = await companyRes.json() as Record<string, unknown>;
        ownerCanReadNotes = body.ownerCanReadNotes as boolean ?? true;
      }
    }

    // Find a real client to use in notes tests
    const clientsRes = await request.get(`/api/owner/companies/${companyId}/clients`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (clientsRes.ok()) {
      const data = await clientsRes.json();
      const list = Array.isArray(data) ? data : (data.content ?? []);
      if (list.length > 0) {
        const firstClient = list[0] as Record<string, unknown>;
        firstClientId = firstClient.id as number ?? firstClient.userId as number;
      }
    }
  });

  // ─── CONFIG-N01/N02: ownerCanReadNotes divergence ────────────────────────

  test('CONFIG-N01: ownerCanReadNotes field exists in company configuration', async ({ request }) => {
    if (!ownerToken || !companyId) return;

    const res = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      const hasField =
        'ownerCanReadNotes' in body ||
        'canReadNotes' in body ||
        'notesPrivacy' in body;
      expect(hasField).toBeTruthy();

      const val = body.ownerCanReadNotes ?? body.canReadNotes;
      if (val !== undefined) {
        expect(typeof val).toBe('boolean');
      }
    }
  });

  test('CONFIG-N01: When ownerCanReadNotes=true, notes endpoint returns note content', async ({ request }) => {
    if (!ownerToken || !companyId || !firstClientId) return;
    if (ownerCanReadNotes !== true) return; // Only test positive path when setting is true

    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}/notes`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json();
      const list = Array.isArray(body) ? body : (body.content ?? []);
      // When ownerCanReadNotes=true: each note must have content field populated
      for (const note of list.slice(0, 5) as Record<string, unknown>[]) {
        // content must be a string (may be empty but must not be null/undefined)
        const hasContent = 'content' in note || 'text' in note || 'note' in note;
        expect(hasContent).toBeTruthy();
        const content = note.content ?? note.text ?? note.note;
        // When readable: content must not be null (may be empty string)
        expect(content).not.toBeNull();
      }
    }
  });

  test('CONFIG-N02: When ownerCanReadNotes=false, notes endpoint returns count only (content=null)', async ({ request }) => {
    if (!ownerToken || !companyId || !firstClientId) return;
    if (ownerCanReadNotes !== false) return; // Only test negative path when setting is false

    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}/notes`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    expect([200, 404]).toContain(res.status());

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;

      // When ownerCanReadNotes=false: response shape changes
      // Either: { count: N, notes: null } OR an array with null content fields
      if (Array.isArray(body)) {
        for (const note of (body as Record<string, unknown>[]).slice(0, 5)) {
          // Content must be null when privacy is enforced
          const content = note.content ?? note.text ?? note.note;
          expect(content, `ownerCanReadNotes=false but note content is exposed: "${content}"`).toBeNull();
        }
      } else {
        // May be a summary object with count only
        const hasCount = 'count' in body || 'noteCount' in body || 'total' in body;
        expect(hasCount, 'ownerCanReadNotes=false should return count summary').toBeTruthy();
      }
    }
  });

  test('CONFIG-N01-N02: Notes response shape differs based on ownerCanReadNotes config', async ({ request }) => {
    if (!ownerToken || !companyId || !firstClientId) return;

    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}/notes`,
      { headers: { Authorization: `Bearer ${ownerToken}` } }
    );
    expect(res.status()).not.toBe(500);
    if (!res.ok()) return;

    const body = await res.json();
    const list = Array.isArray(body) ? body : (body.notes ?? body.content ?? []);

    if (ownerCanReadNotes === true) {
      // Content must be accessible
      if (list.length > 0) {
        const firstNote = list[0] as Record<string, unknown>;
        const content = firstNote.content ?? firstNote.text ?? firstNote.note;
        expect(content).not.toBeNull();
      }
    } else if (ownerCanReadNotes === false) {
      // Content must be masked
      if (list.length > 0) {
        const firstNote = list[0] as Record<string, unknown>;
        const content = firstNote.content ?? firstNote.text ?? firstNote.note;
        expect(
          content === null || content === undefined,
          `ownerCanReadNotes=false but content exposed: ${JSON.stringify(content)}`
        ).toBeTruthy();
      }
    }
  });

  // ─── CONFIG-N03: Health category forces ownerCanReadNotes=false ──────────

  test('CONFIG-N03: Health-category company has ownerCanReadNotes=false enforced', async ({ request }) => {
    if (!ownerToken || !companyId || !companyCategory) return;

    const categoryLower = companyCategory.toLowerCase();
    const isHealthCategory = HEALTH_CATEGORIES.some(h => categoryLower.includes(h));

    if (!isHealthCategory) {
      // Not a health category — this test doesn't apply
      return;
    }

    // Health category: ownerCanReadNotes must be false (Ley 25.326)
    expect(
      ownerCanReadNotes,
      `Health category company must have ownerCanReadNotes=false (Ley 25.326) but got ${ownerCanReadNotes}`
    ).toBe(false);

    // Additional check: attempting to set ownerCanReadNotes=true for health company
    // should either be rejected (400) or silently coerced back to false
    const configRes = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!configRes.ok()) return;
    const currentConfig = await configRes.json() as Record<string, unknown>;

    const putRes = await request.put(
      `/api/owner/companies/${companyId}/settings/configuration`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: {
          ...currentConfig,
          ownerCanReadNotes: true, // Attempt to override health protection
        },
      }
    );
    expect(putRes.status()).not.toBe(500);

    if (putRes.ok()) {
      const updated = await putRes.json() as Record<string, unknown>;
      // Health category: must be coerced back to false
      expect(
        updated.ownerCanReadNotes,
        'Health category must not allow ownerCanReadNotes=true'
      ).toBe(false);
    }
    // If 400: validation correctly rejected the attempt
  });

  // ─── Access control ───────────────────────────────────────────────────────

  test('CONFIG-N04: Client cannot access notes endpoint for other clients → 403', async ({ request }) => {
    if (!clientToken || !companyId || !firstClientId) return;

    // Client should not be able to read another client's notes via owner endpoint
    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}/notes`,
      { headers: { Authorization: `Bearer ${clientToken}` } }
    );
    expect([401, 403]).toContain(res.status());
  });

  test('CONFIG-N05: Unauthenticated access to notes → 401', async ({ request }) => {
    if (!companyId || !firstClientId) return;

    const res = await request.get(
      `/api/owner/companies/${companyId}/clients/${firstClientId}/notes`
    );
    expect(res.status()).toBe(401);
  });

  // ─── Configuration round-trip ─────────────────────────────────────────────

  test('CONFIG-N06: ownerCanReadNotes is preserved after configuration round-trip', async ({ request }) => {
    if (!ownerToken || !companyId || ownerCanReadNotes === undefined) return;

    // Check if this is a health category (would coerce to false)
    const categoryLower = (companyCategory ?? '').toLowerCase();
    const isHealthCategory = HEALTH_CATEGORIES.some(h => categoryLower.includes(h));
    if (isHealthCategory) return; // Skip — health category has forced value

    const configRes = await request.get(`/api/owner/companies/${companyId}/settings/configuration`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (!configRes.ok()) return;
    const currentConfig = await configRes.json() as Record<string, unknown>;

    const putRes = await request.put(
      `/api/owner/companies/${companyId}/settings/configuration`,
      {
        headers: {
          Authorization: `Bearer ${ownerToken}`,
          'Content-Type': 'application/json',
        },
        data: currentConfig,
      }
    );
    expect(putRes.status()).not.toBe(500);
    expect([200, 201, 400]).toContain(putRes.status());

    if (putRes.ok()) {
      const updated = await putRes.json() as Record<string, unknown>;
      const updatedVal = updated.ownerCanReadNotes ?? updated.canReadNotes;
      const originalVal = currentConfig.ownerCanReadNotes ?? currentConfig.canReadNotes;
      expect(updatedVal).toBe(originalVal);
    }
  });
});

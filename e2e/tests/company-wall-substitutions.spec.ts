/**
 * E2E tests for Company Wall (updates, FAQs, social links, profile) and Substitutions.
 *
 * Company Wall: CompanyWallController at /api/owner/companies/{companyId}
 * - Updates: list, create, publish, edit, delete
 * - FAQs: list, create, edit, delete
 * - Social links: get, put
 * - Profile: PATCH
 *
 * Substitutions: OwnerSubstitutionController at /api/owner/substitutions
 * - list, create, delete
 *
 * Security: client cannot create updates or manage substitutions (403).
 */
import { test, expect } from '@playwright/test';
import {
  loginViaRequest,
  ensureOwnerCompany,
  OWNER_CREDENTIALS,
  TEST_CREDENTIALS,
} from '../helpers/auth';

const API_BASE = process.env.E2E_API_URL ?? 'http://localhost:8080/api';

test.describe('Company Wall & Substitutions', () => {
  let ownerToken: string;
  let clientToken: string;
  let companyId: number;
  let createdUpdateId: number;
  let createdFaqId: number;
  let createdSubstitutionId: number;
  let originalSocialLinks: { instagram?: string; whatsapp?: string } | null = null;

  test.beforeAll(async ({ request }) => {
    const ownerLogin = await loginViaRequest(
      request,
      OWNER_CREDENTIALS.email,
      OWNER_CREDENTIALS.password
    );
    ownerToken = ownerLogin.token;
    const newToken = await ensureOwnerCompany(request, ownerToken);
    if (newToken) ownerToken = newToken;

    const clientLogin = await loginViaRequest(
      request,
      TEST_CREDENTIALS.email,
      TEST_CREDENTIALS.password
    );
    clientToken = clientLogin.token;

    const companiesRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(companiesRes.ok(), 'GET /owner/companies debe responder OK').toBeTruthy();
    const companies = await companiesRes.json();
    const list = Array.isArray(companies) ? companies : companies.content ?? companies.data ?? [];
    expect(list.length, 'Owner debe tener al menos una empresa').toBeGreaterThan(0);
    companyId = list[0].id;
  });

  const ownerHeaders = () => ({
    Authorization: `Bearer ${ownerToken}`,
    'Content-Type': 'application/json',
  });

  const wallBase = () => `${API_BASE}/owner/companies/${companyId}`;

  // ─── Company Wall — Updates ────────────────────────────────────────────────

  test('1. Owner lists updates — GET /updates → array', async ({ request }) => {
    const res = await request.get(`${wallBase()}/updates`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /updates debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser array de novedades').toBeTruthy();
  });

  test('2. Owner creates update — POST /updates with title and content', async ({ request }) => {
    const res = await request.post(`${wallBase()}/updates`, {
      headers: ownerHeaders(),
      data: {
        title: 'Novedad E2E',
        content: 'Contenido de prueba',
      },
    });
    expect(res.status(), 'POST /updates debe retornar 201 Created').toBe(201);
    const body = await res.json();
    expect(body, 'Respuesta debe tener id').toHaveProperty('id');
    expect(body.title, 'title debe coincidir con Novedad E2E').toBe('Novedad E2E');
    expect(body.content, 'content debe coincidir con Contenido de prueba').toBe('Contenido de prueba');
    createdUpdateId = body.id;
  });

  test('3. Owner publishes update — POST /updates/{id}/publish', async ({ request }) => {
    expect(createdUpdateId, 'Debe existir update creado en test 2').toBeTruthy();
    const res = await request.post(`${wallBase()}/updates/${createdUpdateId}/publish`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'POST /updates/{id}/publish debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(
      body.publishedAt != null || body.isPublished === true,
      'Novedad debe quedar publicada (publishedAt o isPublished)'
    ).toBeTruthy();
  });

  test('4. Owner edits update — PUT /updates/{id}', async ({ request }) => {
    expect(createdUpdateId, 'Debe existir update creado en test 2').toBeTruthy();
    const res = await request.put(`${wallBase()}/updates/${createdUpdateId}`, {
      headers: ownerHeaders(),
      data: {
        title: 'Novedad E2E editada',
        content: 'Contenido actualizado',
      },
    });
    expect(res.ok(), 'PUT /updates/{id} debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.title, 'title debe haberse actualizado').toBe('Novedad E2E editada');
    expect(body.content, 'content debe haberse actualizado').toBe('Contenido actualizado');
  });

  test('5. Owner deletes update — DELETE /updates/{id}', async ({ request }) => {
    expect(createdUpdateId, 'Debe existir update creado en test 2').toBeTruthy();
    const res = await request.delete(`${wallBase()}/updates/${createdUpdateId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([200, 204], 'DELETE /updates/{id} debe retornar 200 o 204').toContain(res.status());
  });

  // ─── Company Wall — FAQs ────────────────────────────────────────────────────

  test('6. Owner lists FAQs — GET /faqs → array', async ({ request }) => {
    const res = await request.get(`${wallBase()}/faqs`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /faqs debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser array de FAQs').toBeTruthy();
  });

  test('7. Owner creates FAQ — POST /faqs with question and answer', async ({ request }) => {
    const res = await request.post(`${wallBase()}/faqs`, {
      headers: ownerHeaders(),
      data: {
        question: 'Pregunta E2E?',
        answer: 'Respuesta E2E',
      },
    });
    expect(res.status(), 'POST /faqs debe retornar 201 Created').toBe(201);
    const body = await res.json();
    expect(body, 'Respuesta debe tener id').toHaveProperty('id');
    expect(body.question, 'question debe coincidir').toBe('Pregunta E2E?');
    expect(body.answer, 'answer debe coincidir').toBe('Respuesta E2E');
    createdFaqId = body.id;
  });

  test('8. Owner edits FAQ — PUT /faqs/{id}', async ({ request }) => {
    expect(createdFaqId, 'Debe existir FAQ creada en test 7').toBeTruthy();
    const res = await request.put(`${wallBase()}/faqs/${createdFaqId}`, {
      headers: ownerHeaders(),
      data: {
        question: 'Pregunta E2E editada?',
        answer: 'Respuesta E2E actualizada',
      },
    });
    expect(res.ok(), 'PUT /faqs/{id} debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.question, 'question debe haberse actualizado').toBe('Pregunta E2E editada?');
    expect(body.answer, 'answer debe haberse actualizado').toBe('Respuesta E2E actualizada');
  });

  test('9. Owner deletes FAQ — DELETE /faqs/{id}', async ({ request }) => {
    expect(createdFaqId, 'Debe existir FAQ creada en test 7').toBeTruthy();
    const res = await request.delete(`${wallBase()}/faqs/${createdFaqId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect([200, 204], 'DELETE /faqs/{id} debe retornar 200 o 204').toContain(res.status());
  });

  // ─── Company Wall — Social Links ─────────────────────────────────────────────

  test('10. Owner gets social links — GET /social-links', async ({ request }) => {
    const res = await request.get(`${wallBase()}/social-links`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /social-links debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body, 'Respuesta debe ser objeto de social links').toBeTypeOf('object');
    originalSocialLinks = { instagram: body.instagram, whatsapp: body.whatsapp };
  });

  test('11. Owner updates social links — PUT /social-links', async ({ request }) => {
    const res = await request.put(`${wallBase()}/social-links`, {
      headers: ownerHeaders(),
      data: {
        instagram: '@vindatest',
        whatsapp: '+5491100000000',
      },
    });
    expect(res.ok(), 'PUT /social-links debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(body.instagram, 'instagram debe coincidir con @vindatest').toBe('@vindatest');
    expect(body.whatsapp, 'whatsapp debe coincidir con +5491100000000').toBe('+5491100000000');

    // Restore original values
    if (originalSocialLinks) {
      await request.put(`${wallBase()}/social-links`, {
        headers: ownerHeaders(),
        data: originalSocialLinks,
      });
    }
  });

  // ─── Company Profile ───────────────────────────────────────────────────────

  test('12. Owner updates company profile — PATCH /profile with description', async ({
    request,
  }) => {
    let originalDescription: string | undefined;
    const getRes = await request.get(`${API_BASE}/owner/companies`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    if (getRes.ok()) {
      const companies = await getRes.json();
      const list = Array.isArray(companies) ? companies : companies.content ?? companies.data ?? [];
      if (list[0]) originalDescription = list[0].description;
    }

    const res = await request.patch(`${wallBase()}/profile`, {
      headers: ownerHeaders(),
      data: { description: 'Descripción E2E de prueba temporal' },
    });
    expect([200, 204], 'PATCH /profile debe retornar 200 o 204').toContain(res.status());

    // Restore original description
    if (originalDescription !== undefined) {
      await request.patch(`${wallBase()}/profile`, {
        headers: ownerHeaders(),
        data: { description: originalDescription ?? '' },
      });
    }
  });

  // ─── Substitutions ──────────────────────────────────────────────────────────

  test('13. Owner lists substitutions — GET /substitutions → array', async ({ request }) => {
    const res = await request.get(`${API_BASE}/owner/substitutions`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'GET /substitutions debe responder OK').toBeTruthy();
    const body = await res.json();
    expect(Array.isArray(body), 'Respuesta debe ser array de suplencias').toBeTruthy();
  });

  test('14. Owner creates substitution — POST /substitutions with valid data', async ({
    request,
  }) => {
    const profsRes = await request.get(`${API_BASE}/owner/professionals?companyId=${companyId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(profsRes.ok(), 'GET /owner/professionals debe responder OK para obtener profesionales').toBeTruthy();
    const profs = await profsRes.json();
    const profList = Array.isArray(profs) ? profs : profs.content ?? profs.data ?? [];
    expect(profList.length, 'Debe haber al menos 2 profesionales para crear suplencia').toBeGreaterThanOrEqual(2);

    const orig = profList[0];
    const subst = profList[1];
    const origId = orig.id ?? orig.professionalId ?? orig.professional?.id;
    const substId = subst.id ?? subst.professionalId ?? subst.professional?.id;
    expect(origId, 'originalProfessionalId es obligatorio').toBeTruthy();
    expect(substId, 'substituteProfessionalId es obligatorio').toBeTruthy();
    expect(origId).not.toBe(substId);

    const startDate = new Date();
    startDate.setDate(startDate.getDate() + 30);
    const endDate = new Date(startDate);
    endDate.setDate(endDate.getDate() + 2);
    const startStr = startDate.toISOString().split('T')[0];
    const endStr = endDate.toISOString().split('T')[0];

    const res = await request.post(`${API_BASE}/owner/substitutions`, {
      headers: ownerHeaders(),
      data: {
        originalProfessionalId: origId,
        substituteProfessionalId: substId,
        startDate: startStr,
        endDate: endStr,
        reason: 'E2E test suplencia',
      },
    });
    expect(res.status(), 'POST /substitutions debe retornar 201 Created').toBe(201);
    const body = await res.json();
    expect(body, 'Respuesta debe tener id').toHaveProperty('id');
    createdSubstitutionId = body.id;
  });

  test('15. Owner deletes substitution — DELETE /substitutions/{id}', async ({ request }) => {
    expect(createdSubstitutionId, 'Debe existir suplencia creada en test 14').toBeTruthy();
    const res = await request.delete(`${API_BASE}/owner/substitutions/${createdSubstitutionId}`, {
      headers: { Authorization: `Bearer ${ownerToken}` },
    });
    expect(res.ok(), 'DELETE /substitutions/{id} debe responder OK (200)').toBeTruthy();
  });

  // ─── Security ───────────────────────────────────────────────────────────────

  test('16. Client cannot create updates — POST /updates with client token → 403', async ({
    request,
  }) => {
    const res = await request.post(`${wallBase()}/updates`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        title: 'Novedad desde cliente',
        content: 'No debería poder',
      },
    });
    expect(
      [401, 403].includes(res.status()),
      'Cliente con token debe recibir 401 o 403 al crear updates'
    ).toBeTruthy();
  });

  test('17. Client cannot manage substitutions — POST /substitutions with client token → 403', async ({
    request,
  }) => {
    const res = await request.post(`${API_BASE}/owner/substitutions`, {
      headers: {
        Authorization: `Bearer ${clientToken}`,
        'Content-Type': 'application/json',
      },
      data: {
        originalProfessionalId: 1,
        substituteProfessionalId: 2,
        startDate: '2030-01-01',
        endDate: '2030-01-03',
        reason: 'Test',
      },
    });
    expect(
      [401, 403].includes(res.status()),
      'Cliente con token debe recibir 401 o 403 al crear suplencias'
    ).toBeTruthy();
  });
});

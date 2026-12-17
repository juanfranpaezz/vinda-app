import { test as setup } from '@playwright/test';
import { loginViaAPI, loginViaRequest, ensureOwnerCompany } from '../helpers/auth';
import * as fs from 'fs';
import * as path from 'path';

const ROLES = [
  {
    name: 'client',
    email: process.env.E2E_TEST_EMAIL ?? 'test@gmail.com',
    password: process.env.E2E_TEST_PASSWORD ?? 'Coco1010',
    landingUrl: '/client/agenda',
    storageStatePath: 'playwright/.auth/client.json',
  },
  {
    name: 'owner',
    email: process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com',
    password: process.env.E2E_OWNER_PASSWORD ?? 'Coco1010',
    landingUrl: '/owner/dashboard',
    storageStatePath: 'playwright/.auth/owner.json',
  },
  {
    name: 'professional',
    email: process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com',
    password: process.env.E2E_PROF_PASSWORD ?? 'Coco1010',
    landingUrl: '/professional/agenda',
    storageStatePath: 'playwright/.auth/professional.json',
  },
];

fs.mkdirSync(path.resolve(__dirname, '../playwright/.auth'), { recursive: true });

setup.describe('auth setup — storageState por rol', () => {
  setup.setTimeout(25000); // owner hace ensureOwnerCompany (API) + goto; goto 6s si frontend caído
  for (const role of ROLES) {
    setup(`authenticate as ${role.name}`, async ({ page, request }) => {
      try {
        if (role.name === 'owner') {
          const body = await loginViaRequest(request, role.email, role.password);
          await ensureOwnerCompany(request, body.token);
        }
        await loginViaAPI(page, request, role.email, role.password, role.landingUrl);
        await page.context().storageState({ path: role.storageStatePath });
      } catch (e) {
        console.warn(`⚠️ Auth setup for ${role.name} failed: ${(e as Error).message}`);
        setup.skip();
      }
    });
  }
});

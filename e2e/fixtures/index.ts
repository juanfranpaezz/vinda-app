import { test as base, expect } from '@playwright/test';
import type { Page } from '@playwright/test';

type RoleFixtures = {
  clientPage: Page;
  ownerPage: Page;
  profPage: Page;
};

export const test = base.extend<RoleFixtures>({
  clientPage: async ({ browser }, use) => {
    const ctx = await browser.newContext({
      storageState: 'playwright/.auth/client.json',
    });
    const page = await ctx.newPage();
    await use(page);
    await ctx.close();
  },

  ownerPage: async ({ browser }, use) => {
    const ctx = await browser.newContext({
      storageState: 'playwright/.auth/owner.json',
    });
    const page = await ctx.newPage();
    await use(page);
    await ctx.close();
  },

  profPage: async ({ browser }, use) => {
    const ctx = await browser.newContext({
      storageState: 'playwright/.auth/professional.json',
    });
    const page = await ctx.newPage();
    await use(page);
    await ctx.close();
  },
});

export { expect };

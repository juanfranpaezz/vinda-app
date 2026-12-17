// GUARDRAILS E2E:
// - Tests apuntan a localhost o E2E_BASE_URL — NUNCA a producción
// - Credenciales: solo de usuarios de prueba, nunca reales
// - playwright/.auth/ está en .gitignore (contiene tokens de sesión)
// - artifacts/e2e/ está en .gitignore

import { defineConfig, devices } from '@playwright/test';

/**
 * Configuración de Playwright para VINDA.
 *
 * Variables de entorno:
 *   E2E_BASE_URL      → URL del frontend (staging o local). Fallback: http://localhost:3000
 *   E2E_API_URL       → URL del backend API. Fallback: http://127.0.0.1:8080/api (IPv4; evita ::1 en Windows)
 *   E2E_TEST_EMAIL    → Email de usuario de test (CLIENT). Fallback: test@gmail.com
 *   E2E_TEST_PASSWORD → Contraseña CLIENT. Fallback: Coco1010
 *   E2E_OWNER_EMAIL   → Email de usuario de test (OWNER). Fallback: owner@gmail.com
 *   E2E_OWNER_PASSWORD→ Contraseña OWNER. Fallback: Coco1010
 *   E2E_PROF_EMAIL    → Email de usuario de test (PROFESSIONAL). Fallback: prof@gmail.com
 *   E2E_PROF_PASSWORD → Contraseña PROFESSIONAL. Fallback: Coco1010
 *   E2E_ADMIN_EMAIL   → Admin plataforma (FAQ). Fallback: vindaappteam@gmail.com (seed)
 *   E2E_ADMIN_PASSWORD→ Contraseña admin. Fallback: REDACTED_DEV_ADMIN_PASSWORD
 *
 * Estrategia STAGING-FIRST:
 *   Setear E2E_BASE_URL=https://staging.vinda.app para correr contra staging
 *   sin necesidad de levantar backend/frontend local.
 */
export default defineConfig({
  testDir: './tests',
  outputDir: '../artifacts/e2e/latest/test-results',
  fullyParallel: true,
  forbidOnly: !!process.env.CI,
  retries: process.env.CI ? 2 : 0,
  workers: 1,
  reporter: [
    ['list'],
    ['html', { open: 'never', outputFolder: '../artifacts/e2e/latest/playwright-report' }],
    ['json', { outputFile: '../artifacts/e2e/latest/results.json' }],
    ['./walkthrough-reporter.ts'],
  ],

  // Global test timeout: 90s (default 30s is too short when getFirstAvailableSlot uses 4 strategies)
  // beforeAll hooks also use this timeout. Strategy 3 (generate) + Strategy 4 (create) can take 30-60s.
  timeout: 90_000,

  use: {
    baseURL: process.env.E2E_BASE_URL ?? 'http://localhost:3000',
    trace: 'retain-on-failure',
    screenshot: 'only-on-failure',
    video: 'retain-on-failure',
  },

  projects: [
    {
      name: 'setup',
      testMatch: /auth\.setup\.ts/,
    },
    /**
     * Solo API (`request`); no depende de setup ni de frontend levantado.
     * Uso: `npx playwright test --project=api` con backend en E2E_API_URL.
     *
     * Incluye specs en tests/security/ — API-only security specs that do not
     * require a browser page or frontend. Uses smokeLogin (file-based token cache)
     * so they work standalone without smoke-setup prewarming.
     */
    {
      name: 'api',
      use: { ...devices['Desktop Chrome'] },
      testMatch: [/-api\.spec\.ts$/, /tests\/security\/.*\.spec\.ts$/],
    },
    {
      name: 'chromium',
      use: { ...devices['Desktop Chrome'] },
      dependencies: ['setup'],
      // Exclude dynamic-slots-ui (has its own project) and tests/security/ (covered by api project)
      testIgnore: [/dynamic-slots-ui\.spec\.ts/, /tests\/security\/.*\.spec\.ts$/],
    },
    {
      name: 'chromium-owner',
      use: {
        ...devices['Desktop Chrome'],
        storageState: 'playwright/.auth/owner.json',
      },
      dependencies: ['setup'],
      testMatch: /dynamic-slots-ui\.spec\.ts/,
    },
    /**
     * Smoke test setup — logs in once per user and caches tokens to disk.
     * Runs before all smoke tests to avoid rate limit exhaustion (5 logins/15min per IP).
     */
    {
      name: 'smoke-setup',
      use: {
        ...devices['Desktop Chrome'],
        baseURL: process.env.SMOKE_BASE_URL ?? 'https://vinda.app',
      },
      testMatch: /smoke\.setup\.ts$/,
    },
    /**
     * Production smoke tests — targets vinda.app (or SMOKE_BASE_URL).
     * Depends on smoke-setup for pre-warmed token cache.
     * Usage: npx playwright test --project=smoke
     */
    {
      name: 'smoke',
      use: {
        ...devices['Desktop Chrome'],
        baseURL: process.env.SMOKE_BASE_URL ?? 'https://vinda.app',
      },
      testMatch: /smoke\/.*\.spec\.ts$/,
      testIgnore: /smoke-global-setup\.ts$/,
      dependencies: ['smoke-setup'],
    },
  ],
});

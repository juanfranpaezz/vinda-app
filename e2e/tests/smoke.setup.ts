import { test as setup } from '@playwright/test';
import * as fs from 'fs';
import * as path from 'path';

/**
 * Smoke test setup — Pre-warm token cache.
 *
 * Runs ONCE before all smoke tests. Logs in as each test user and caches
 * the tokens to disk so the 55 smoke spec files can reuse them without
 * hitting the production rate limit (5 logins/15min per IP).
 *
 * Users seeded in production:
 *   - vindaappteam@gmail.com       (AdminSeeder — always runs in all profiles)
 *   - owner@studiopalermo.demo     (DemoDataSeeder — runs when VINDA_DEMO_SEED_ENABLED=true)
 *   - prof@gmail.com               (DemoDataSeeder — runs when VINDA_DEMO_SEED_ENABLED=true)
 *   - sofia.benitez@demo.com       (DemoDataSeeder — fallback client account)
 *
 * Note: DataSeeder (test@gmail.com, owner@gmail.com) is dev-only (@Profile("!prod")).
 * In production, owner@studiopalermo.demo token is aliased to owner@gmail.com key
 * so existing test files that use the gmail.com fallback work transparently.
 */

const CACHE_FILE = path.join(__dirname, '..', 'playwright', '.smoke-token-cache.json');
const CACHE_TTL_MS = 50 * 60 * 1000; // 50 minutes

interface TokenCache {
  timestamp: number;
  tokens: Record<string, string>;
  fullResponses: Record<string, Record<string, unknown>>;
}

// DemoDataSeeder accounts (active when VINDA_DEMO_SEED_ENABLED=true in prod VPS)
const USERS = [
  {
    email: process.env.E2E_TEST_EMAIL ?? 'test@gmail.com',
    password: process.env.E2E_TEST_PASSWORD ?? 'Coco1010',
  },
  // Fallback demo client (DemoDataSeeder) if test@gmail.com doesn't exist in prod
  {
    email: 'sofia.benitez@demo.com',
    password: 'Demo1234!',
  },
  // Production owner — always try studiopalermo first, regardless of env var
  {
    email: 'owner@studiopalermo.demo',
    password: 'StudioDemo2026!',
  },
  {
    email: process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com',
    password: process.env.E2E_OWNER_PASSWORD ?? 'Coco1010',
  },
  {
    email: process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com',
    password: process.env.E2E_ADMIN_PASSWORD ?? 'REDACTED_DEV_ADMIN_PASSWORD',
  },
  // Production professional — DemoDataSeeder creates studiopalermo.demo accounts
  // prof@gmail.com only exists in dev (DataSeeder); in prod use maria.garcia@studiopalermo.demo
  {
    email: 'maria.garcia@studiopalermo.demo',
    password: 'Prof2026!',
  },
  {
    email: process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com',
    password: process.env.E2E_PROF_PASSWORD ?? 'Coco1010',
  },
];

setup('pre-warm smoke token cache', async ({ request }) => {
  // Check if cache is still valid — if so, skip re-login
  if (fs.existsSync(CACHE_FILE)) {
    try {
      const raw = fs.readFileSync(CACHE_FILE, 'utf-8');
      const cache = JSON.parse(raw) as TokenCache;
      if (Date.now() - cache.timestamp < CACHE_TTL_MS) {
        console.log('[smoke-setup] Token cache is valid — skipping re-login');
        return;
      }
    } catch {
      // Cache invalid or corrupt — continue to re-login
    }
  }

  const tokens: Record<string, string> = {};
  const fullResponses: Record<string, Record<string, unknown>> = {};

  const CLIENT_EMAIL = process.env.E2E_TEST_EMAIL ?? 'test@gmail.com';
  const DEMO_CLIENT_EMAIL = 'sofia.benitez@demo.com';
  const OWNER_EMAIL_PROD = 'owner@studiopalermo.demo';
  const PROF_EMAIL_PROD = 'maria.garcia@studiopalermo.demo';
  const PROF_EMAIL_DEV = process.env.E2E_PROF_EMAIL ?? 'prof@gmail.com';

  // Detect if we're targeting production (vinda.app) — skip dev-only users to save
  // login budget. Prod has 5 logins/15min rate limit; test@gmail.com and prof@gmail.com
  // are dev-only (DataSeeder @Profile("!prod")) and will 401 but still burn tokens.
  // FIX 2026-04-12: skip these in prod; rely on alias logic to map them to prod equivalents.
  const baseUrl = (request as unknown as { _request?: { _defaultContextOptions?: { baseURL?: string } } })._request?._defaultContextOptions?.baseURL
    ?? process.env.SMOKE_BASE_URL ?? '';
  const IS_PROD = baseUrl.includes('vinda.app');
  if (IS_PROD) {
    console.log('[smoke-setup] Production target detected — skipping dev-only users (test@gmail.com, prof@gmail.com, owner@gmail.com direct login)');
  }

  const DEV_ONLY_EMAILS = new Set([
    'test@gmail.com',
    'prof@gmail.com',
    'owner@gmail.com',
  ]);

  // Deduplicate users — skip if email already resolved (handles env var == studiopalermo case)
  const resolvedEmails = new Set<string>();

  for (const user of USERS) {
    if (resolvedEmails.has(user.email)) {
      console.log(`[smoke-setup] Skipping duplicate: ${user.email}`);
      continue;
    }

    // In prod, skip dev-only users — alias logic below will map them to prod equivalents
    if (IS_PROD && DEV_ONLY_EMAILS.has(user.email)) {
      console.log(`[smoke-setup] Skipping dev-only user in prod: ${user.email} (will alias)`);
      continue;
    }

    // If this is the env-var owner and we already have studiopalermo token, alias and skip API call
    if (user.email !== OWNER_EMAIL_PROD && tokens[OWNER_EMAIL_PROD]) {
      const ownerEnvEmail = process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com';
      if (user.email === ownerEnvEmail || user.email === 'owner@gmail.com') {
        tokens[user.email] = tokens[OWNER_EMAIL_PROD];
        if (fullResponses[OWNER_EMAIL_PROD]) {
          fullResponses[user.email] = fullResponses[OWNER_EMAIL_PROD];
        }
        console.log(`[smoke-setup] Aliased ${OWNER_EMAIL_PROD} token to ${user.email}`);
        resolvedEmails.add(user.email);
        continue;
      }
    }

    // If this is the dev prof email and we already have prod prof token, alias and skip
    if (user.email !== PROF_EMAIL_PROD && tokens[PROF_EMAIL_PROD]) {
      if (user.email === PROF_EMAIL_DEV || user.email === 'prof@gmail.com') {
        tokens[user.email] = tokens[PROF_EMAIL_PROD];
        if (fullResponses[PROF_EMAIL_PROD]) {
          fullResponses[user.email] = fullResponses[PROF_EMAIL_PROD];
        }
        console.log(`[smoke-setup] Aliased ${PROF_EMAIL_PROD} token to ${user.email}`);
        resolvedEmails.add(user.email);
        continue;
      }
    }

    // Retry with backoff on 429
    let token: string | undefined;
    let fullBody: Record<string, unknown> | undefined;

    for (let attempt = 0; attempt < 4; attempt++) {
      if (attempt > 0) {
        const delayMs = 5000 * Math.pow(2, attempt - 1); // 5s, 10s, 20s
        console.log(`[smoke-setup] Rate limited for ${user.email} — waiting ${delayMs}ms`);
        await new Promise(r => setTimeout(r, delayMs));
      }

      const res = await request.post('/api/auth/login', {
        data: { email: user.email, password: user.password },
      });

      if (res.ok()) {
        const body = await res.json() as Record<string, unknown>;
        token = body.token as string | undefined;
        fullBody = body;
        console.log(`[smoke-setup] Cached token for ${user.email} (role: ${body.role ?? 'unknown'})`);
        break;
      }

      if (res.status() === 429) continue;

      console.warn(`[smoke-setup] Login failed for ${user.email}: ${res.status()} — ${await res.text().catch(() => '')}`);
      break;
    }

    if (token) {
      tokens[user.email] = token;
      if (fullBody) fullResponses[user.email] = fullBody;
      resolvedEmails.add(user.email);
    }

    // Delay between users to avoid rate limiting
    await new Promise(r => setTimeout(r, 2500));
  }

  // Write cache to disk
  const cacheDir = path.dirname(CACHE_FILE);
  if (!fs.existsSync(cacheDir)) {
    fs.mkdirSync(cacheDir, { recursive: true });
  }

  // Client alias: if test@gmail.com failed, use sofia.benitez@demo.com
  if (!tokens[CLIENT_EMAIL] && tokens[DEMO_CLIENT_EMAIL]) {
    tokens[CLIENT_EMAIL] = tokens[DEMO_CLIENT_EMAIL];
    if (fullResponses[DEMO_CLIENT_EMAIL]) {
      fullResponses[CLIENT_EMAIL] = fullResponses[DEMO_CLIENT_EMAIL];
    }
    console.log('[smoke-setup] Using demo client as alias for', CLIENT_EMAIL);
  }

  // Owner alias: ensure owner@gmail.com always has a valid token
  // (test files use owner@gmail.com as fallback — alias to studiopalermo token)
  if (tokens[OWNER_EMAIL_PROD] && !tokens['owner@gmail.com']) {
    tokens['owner@gmail.com'] = tokens[OWNER_EMAIL_PROD];
    if (fullResponses[OWNER_EMAIL_PROD]) {
      fullResponses['owner@gmail.com'] = fullResponses[OWNER_EMAIL_PROD];
    }
    console.log('[smoke-setup] Aliased studiopalermo owner token to owner@gmail.com');
  }

  // Prof alias: if prof@gmail.com failed (dev-only), use prod professional as alias
  if (!tokens[PROF_EMAIL_DEV] && tokens[PROF_EMAIL_PROD]) {
    tokens[PROF_EMAIL_DEV] = tokens[PROF_EMAIL_PROD];
    if (fullResponses[PROF_EMAIL_PROD]) {
      fullResponses[PROF_EMAIL_DEV] = fullResponses[PROF_EMAIL_PROD];
    }
    console.log('[smoke-setup] Aliased prod prof token to', PROF_EMAIL_DEV);
  }

  const cache: TokenCache = { timestamp: Date.now(), tokens, fullResponses };
  fs.writeFileSync(CACHE_FILE, JSON.stringify(cache, null, 2));
  console.log(`[smoke-setup] Token cache written with ${Object.keys(tokens).length} entries: ${Object.keys(tokens).join(', ')}`);

  // ─── Critical-role guard (D.3 hardening — anti-silent-skip) ──────────────
  //
  // Without this check, specs that start with `if (!clientToken) return;` silently
  // pass without verifying anything — the suite reports "PASS" even though 80% of
  // tests were never executed. This was identified as the primary source of false
  // confidence in the smoke suite (.planning/E2E_REALENV_PLAN_2026-04-18.md §D.3).
  //
  // Throwing here causes `smoke-setup` to FAIL, which (per Playwright dependsOn)
  // blocks the entire `smoke` project from running. That is the desired behaviour:
  // a suite that cannot obtain critical tokens should fail loudly, not silently pass.
  //
  // Roles scoped as critical: CLIENT, OWNER, ADMIN. Professional is excluded because
  // several specs degrade gracefully without a prof token (it aliases to owner).
  const CRITICAL_ROLE_KEYS = [
    process.env.E2E_TEST_EMAIL ?? 'test@gmail.com',   // CLIENT (aliased to sofia.benitez@demo.com if needed)
    process.env.E2E_OWNER_EMAIL ?? 'owner@gmail.com', // OWNER (aliased to studiopalermo token)
    process.env.E2E_ADMIN_EMAIL ?? 'vindaappteam@gmail.com', // ADMIN PLATAFORMA
  ];

  const missingCritical = CRITICAL_ROLE_KEYS.filter(key => !tokens[key]);
  if (missingCritical.length > 0) {
    throw new Error(
      `[smoke-setup] FATAL: critical-role tokens missing after setup — suite aborted to prevent silent-skip false-positives.\n` +
      `Missing tokens for: ${missingCritical.join(', ')}\n` +
      `Likely causes: (1) VINDA_DEMO_SEED_ENABLED=false on VPS, (2) rate limit exhausted, ` +
      `(3) backend unreachable, (4) wrong credentials in E2E_* env vars.\n` +
      `Fix: ssh deploy@216.238.120.91 "docker exec vinda-backend env | grep VINDA_DEMO_SEED_ENABLED" ` +
      `and verify seed users exist before re-running the suite.`
    );
  }

  console.log(`[smoke-setup] All critical-role tokens present (${CRITICAL_ROLE_KEYS.length}/3) — suite may proceed.`);
});

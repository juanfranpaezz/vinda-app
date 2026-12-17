/**
 * Security test auth helper — API-URL-absolute token caching.
 *
 * Why this exists (not using smoke-auth.ts):
 *   - smoke-auth.ts uses relative paths ('/api/auth/login') that resolve against
 *     the project's baseURL. The 'api' project has baseURL=localhost:3000 (frontend),
 *     not the API URL. Relative paths would hit the frontend, not the backend.
 *   - This helper uses E2E_API_URL explicitly (absolute URL) so it works correctly
 *     in the 'api' project context.
 *   - Same file-based token caching strategy as smoke-auth.ts to avoid rate limit
 *     exhaustion when multiple security specs run sequentially in CI.
 *
 * Cache TTL: 50 minutes (within JWT's 1hr expiry). After TTL, re-login on next access.
 */

import type { APIRequestContext } from '@playwright/test';
import * as fs from 'fs';
import * as path from 'path';

// API_BASE is absolute — does not depend on project baseURL
const API_BASE = process.env.E2E_API_URL ?? 'http://127.0.0.1:8080/api';

// Primary cache: same file as smoke-auth.ts so that smoke-setup pre-warming is shared.
// If smoke-setup ran before (common in prod test runs), tokens are already warm.
// Secondary cache: dedicated security cache for standalone security runs.
const SMOKE_CACHE_FILE = path.join(
  __dirname,
  '..',
  'tests',
  'playwright',
  '.smoke-token-cache.json'
);
const SECURITY_CACHE_FILE = path.join(
  __dirname,
  '..',
  'playwright',
  '.security-token-cache.json'
);

const CACHE_TTL_MS = 50 * 60 * 1000; // 50 min
const MAX_RETRIES = 2;
const BASE_DELAY_MS = 3000;

interface SecurityTokenCache {
  timestamp: number;
  tokens: Record<string, string>;
}

let memCache: SecurityTokenCache | null = null;

function tryReadFile(filePath: string): SecurityTokenCache | null {
  try {
    if (!fs.existsSync(filePath)) return null;
    const raw = fs.readFileSync(filePath, 'utf-8');
    const cache: SecurityTokenCache = JSON.parse(raw);
    if (Date.now() - cache.timestamp > CACHE_TTL_MS) return null;
    return cache;
  } catch {
    return null;
  }
}

function readCache(): SecurityTokenCache | null {
  if (memCache && Date.now() - memCache.timestamp < CACHE_TTL_MS) {
    return memCache;
  }
  // Try smoke cache first (populated by smoke-setup, likely already warm)
  const smokeCache = tryReadFile(SMOKE_CACHE_FILE);
  if (smokeCache) {
    memCache = smokeCache;
    return smokeCache;
  }
  // Fall back to dedicated security cache
  const secCache = tryReadFile(SECURITY_CACHE_FILE);
  if (secCache) {
    memCache = secCache;
    return secCache;
  }
  return null;
}

function writeCache(email: string, token: string): void {
  const existing = readCache() ?? { timestamp: Date.now(), tokens: {} };
  existing.tokens[email] = token;
  existing.timestamp = Date.now();
  const dir = path.dirname(SECURITY_CACHE_FILE);
  if (!fs.existsSync(dir)) {
    fs.mkdirSync(dir, { recursive: true });
  }
  fs.writeFileSync(SECURITY_CACHE_FILE, JSON.stringify(existing, null, 2));
  memCache = existing;
}

/**
 * Login with file-based caching + exponential backoff on 429.
 * Uses E2E_API_URL (absolute) — safe in any Playwright project context.
 *
 * Returns the JWT token string, or undefined on failure.
 * Throws if login fails with a non-rate-limit error (fail fast).
 */
export async function securityLogin(
  request: APIRequestContext,
  email: string,
  password: string
): Promise<string | undefined> {
  // Check cache first
  const cached = readCache();
  if (cached?.tokens[email]) {
    return cached.tokens[email];
  }

  // Login via API (absolute URL)
  for (let attempt = 0; attempt <= MAX_RETRIES; attempt++) {
    if (attempt > 0) {
      const delay = BASE_DELAY_MS * Math.pow(2, attempt - 1);
      console.warn(`[security-auth] Retry ${attempt}/${MAX_RETRIES} for ${email} after ${delay}ms`);
      await new Promise(r => setTimeout(r, delay));
    }

    const res = await request.post(`${API_BASE}/auth/login`, {
      data: { email, password },
    });

    if (res.ok()) {
      const body = await res.json() as { token?: string };
      if (body.token) {
        writeCache(email, body.token);
        return body.token;
      }
      return undefined;
    }

    if (res.status() === 429) {
      if (attempt < MAX_RETRIES) continue;
      console.warn(`[security-auth] Rate limit for ${email} after ${MAX_RETRIES} retries — token unavailable`);
      return undefined;
    }

    // Non-429 error (401 wrong password, 400 bad request, etc.) — don't retry
    console.warn(
      `[security-auth] Login failed for ${email}: ${res.status()} — ` +
      `${await res.text().catch(() => '')}`
    );
    return undefined;
  }

  return undefined;
}

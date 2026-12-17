import { type APIRequestContext } from '@playwright/test';
import * as fs from 'fs';
import * as path from 'path';

/**
 * Smoke test auth helpers — with file-based token caching.
 *
 * PROBLEM: Production rate limit is 5 login attempts per 15 minutes per IP.
 * With 55 smoke spec files each doing 2-3 logins in beforeAll, exponential
 * backoff alone CANNOT work — we'd need 165 logins but only get 5 per window.
 *
 * SOLUTION: Cache tokens to a temp file on disk. The first spec to run for a
 * given email obtains the token via API; all subsequent specs read it from
 * the cache file. Tokens are cached for 50 minutes (within JWT's 1hr expiry).
 *
 * This reduces total login calls from 165 to just 3 (one per role).
 */

const CACHE_FILE = path.join(__dirname, '..', 'playwright', '.smoke-token-cache.json');
const CACHE_TTL_MS = 50 * 60 * 1000; // 50 minutes
const MAX_RETRIES = 3;
const BASE_DELAY_MS = 5000;

interface TokenCache {
  timestamp: number;
  tokens: Record<string, string>;
  fullResponses?: Record<string, Record<string, unknown>>;
}

// In-memory cache to avoid re-reading file within same process
let memCache: TokenCache | null = null;

function readTokenCache(): TokenCache | null {
  if (memCache && Date.now() - memCache.timestamp < CACHE_TTL_MS) {
    return memCache;
  }
  try {
    if (!fs.existsSync(CACHE_FILE)) return null;
    const raw = fs.readFileSync(CACHE_FILE, 'utf-8');
    const cache: TokenCache = JSON.parse(raw);
    if (Date.now() - cache.timestamp > CACHE_TTL_MS) {
      try { fs.unlinkSync(CACHE_FILE); } catch { /* ignore */ }
      return null;
    }
    memCache = cache;
    return cache;
  } catch {
    return null;
  }
}

function writeTokenCache(email: string, token: string, fullBody?: Record<string, unknown>): void {
  const existing = readTokenCache() ?? { timestamp: Date.now(), tokens: {}, fullResponses: {} };
  existing.tokens[email] = token;
  if (fullBody) {
    if (!existing.fullResponses) existing.fullResponses = {};
    existing.fullResponses[email] = fullBody;
  }
  existing.timestamp = Date.now();
  const dir = path.dirname(CACHE_FILE);
  if (!fs.existsSync(dir)) {
    fs.mkdirSync(dir, { recursive: true });
  }
  fs.writeFileSync(CACHE_FILE, JSON.stringify(existing, null, 2));
  memCache = existing;
}

/**
 * Login with file-based caching + exponential backoff retry on 429.
 * Returns the token string, or undefined if login ultimately fails.
 *
 * On first call for a given email: hits the API, caches the token to disk.
 * On subsequent calls (same or different spec file): returns cached token.
 */
export async function smokeLogin(
  request: APIRequestContext,
  email: string,
  password: string
): Promise<string | undefined> {
  // 1. Check disk cache first
  const cached = readTokenCache();
  if (cached?.tokens[email]) {
    return cached.tokens[email];
  }

  // 2. Need to hit the API
  for (let attempt = 0; attempt <= MAX_RETRIES; attempt++) {
    if (attempt > 0) {
      const delayMs = BASE_DELAY_MS * Math.pow(2, attempt - 1);
      console.warn(`[smoke-auth] Retry ${attempt}/${MAX_RETRIES} for ${email} after ${delayMs}ms`);
      await new Promise(r => setTimeout(r, delayMs));
    }

    const res = await request.post('/api/auth/login', {
      data: { email, password },
    });

    if (res.ok()) {
      const body = await res.json();
      const token = body.token as string | undefined;
      if (token) {
        writeTokenCache(email, token, body as Record<string, unknown>);
      }
      return token;
    }

    if (res.status() === 429) {
      if (attempt < MAX_RETRIES) continue;
      console.warn(`[smoke-auth] Rate limit exceeded for ${email} after ${MAX_RETRIES} retries`);
      return undefined;
    }

    // Non-429 failure (401, 400, etc.) — don't retry
    console.warn(`[smoke-auth] Login failed for ${email}: ${res.status()} — ${await res.text().catch(() => '')}`);
    return undefined;
  }

  return undefined;
}

/**
 * Login with retry and return full response body.
 * Also caches the token for future calls.
 */
export async function smokeLoginFull(
  request: APIRequestContext,
  email: string,
  password: string
): Promise<Record<string, unknown> | undefined> {
  // Check cache — return full response if available, otherwise just token
  const cached = readTokenCache();
  if (cached?.tokens[email]) {
    if (cached.fullResponses?.[email]) {
      return cached.fullResponses[email];
    }
    return { token: cached.tokens[email] } as Record<string, unknown>;
  }

  for (let attempt = 0; attempt <= MAX_RETRIES; attempt++) {
    if (attempt > 0) {
      const delayMs = BASE_DELAY_MS * Math.pow(2, attempt - 1);
      await new Promise(r => setTimeout(r, delayMs));
    }

    const res = await request.post('/api/auth/login', {
      data: { email, password },
    });

    if (res.ok()) {
      const body = await res.json() as Record<string, unknown>;
      if (body.token) {
        writeTokenCache(email, body.token as string, body);
      }
      return body;
    }

    if (res.status() === 429) {
      if (attempt < MAX_RETRIES) continue;
      console.warn(`[smoke-auth] Rate limit exceeded for ${email} after ${MAX_RETRIES} retries`);
      return undefined;
    }

    console.warn(`[smoke-auth] Login failed for ${email}: ${res.status()} — ${await res.text().catch(() => '')}`);
    return undefined;
  }

  return undefined;
}

/** Standard inter-request delay to avoid rate limiting between logins in a beforeAll. */
export const rateLimitDelay = (ms = 2000) => new Promise(r => setTimeout(r, ms));

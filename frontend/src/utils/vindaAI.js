/**
 * VINDA AI Chat — API integration layer.
 *
 * Calls the real backend at /api/ai/chat when available.
 * Falls back to local mock (vindaAIMock.js) when:
 *   - VITE_AI_MOCK=true is set, OR
 *   - the backend call fails with a network error
 *
 * Supports authenticated and unauthenticated users.
 *
 * Security (2026-04-18 — hybrid session-gate hardening):
 *   Step 1: GET /api/session/init — backend sets HttpOnly VSESSID cookie (30 min TTL).
 *   Step 2: POST /api/ai/chat — browser auto-sends cookie; backend gate validates it.
 *
 *   The VSESSID cookie is HttpOnly — JS cannot read or spoof it. An attacker using
 *   curl must explicitly call /init first (one cookie per 30 min), then hit the
 *   10/min rate limit per session. Cost: at least 2 roundtrips to burn any tokens.
 *
 * HMAC layer removed (2026-05-08):
 *   Step 3 (HMAC-signed POST body) removed — Cleanup zombie widget Nivel A, CEO directive
 *   2026-05-06+2026-05-08 (Q2=NO permanent). Remaining defences: SessionCookieGateFilter
 *   (VSESSID) + RateLimitFilter (10/min per VSESSID) + Anthropic spend cap ($10/mo).
 */

import { api } from '../services/httpClient';
import {
  sendMessage as mockSendMessage,
  getGreeting as mockGetGreeting,
  getRegistrationSuccessMessage as mockGetRegistrationSuccessMessage,
} from './vindaAIMock';

// ── Configuration ────────────────────────────────────────────────────────────

const USE_MOCK = import.meta.env.VITE_AI_MOCK === 'true';

// ── Session init (VSESSID cookie gate) ───────────────────────────────────────

/**
 * Whether we've already attempted to init the session in this page load.
 * We only call /init once per mount; idempotent on the backend so retries are safe.
 */
let _sessionInitAttempted = false;

/**
 * Initialise the VSESSID session cookie required by POST /api/ai/chat.
 *
 * Must be called before the first sendMessage. Calling it multiple times is safe
 * (idempotent on backend). Errors are logged but do NOT throw — the chat will
 * fail on the first POST with a 401 and the widget can retry.
 *
 * Uses `credentials: 'include'` so the browser stores the HttpOnly cookie.
 * (axios `withCredentials: true` equivalent for native fetch.)
 */
export async function initWidgetSession() {
  if (USE_MOCK) return; // Mock mode: no backend call needed

  if (_sessionInitAttempted) return; // Already called this page load
  _sessionInitAttempted = true;

  try {
    // Use native fetch with credentials so the browser accepts the Set-Cookie header.
    // httpClient/axios also supports this but fetch makes the intent explicit.
    const baseUrl = import.meta.env.VITE_API_URL || 'http://localhost:8080';
    const res = await fetch(`${baseUrl}/api/session/init`, {
      method: 'GET',
      credentials: 'include', // Required: allows browser to store HttpOnly Set-Cookie
    });
    if (!res.ok) {
      console.warn('[VINDA AI] /session/init returned', res.status, '— chat may fail with 401');
    }
  } catch (e) {
    // Network error: chat will fail gracefully on first POST with 401.
    // Widget should surface a user-friendly "no connection" message at that point.
    console.error('[VINDA AI] Failed to init widget session:', e);
    _sessionInitAttempted = false; // Allow retry on next mount
  }
}

// ── Helpers ──────────────────────────────────────────────────────────────────

/**
 * Build a normalised AI message object from a backend response.
 * The backend may return different shapes; we normalise into the shape
 * the VindaAIChatModal expects.
 */
function normaliseResponse(data) {
  return {
    id: data.id || `ai-${Date.now()}`,
    // Backend AIChatResponseDTO uses "response" field for the AI text.
    // Also support "text" and "message" for forward compatibility / mock layer.
    text: data.response || data.text || data.message || '',
    card: data.card || null,
    actionButtons: data.actionButtons || null,
    registrationCard: data.registrationCard || false,
    contentType: data.contentType || 'text',
    // Backend uses "sessionId", frontend state uses "conversationId"
    conversationId: data.sessionId || data.conversationId || null,
    timestamp: data.timestamp || new Date().toISOString(),
    sender: 'ai',
  };
}

// ── Public API ───────────────────────────────────────────────────────────────

/**
 * Send a message to VINDA AI.
 *
 * @param {string} message - User's message text
 * @param {object} context - { isAuthenticated, screenContext, companyId, ... }
 * @param {string|null} conversationId - Existing conversation ID for multi-turn
 * @returns {Promise<object>} Normalised AI response
 * @throws {Error} If API call fails (caller must handle)
 */
export async function sendMessage(message, context = {}, conversationId = null) {
  if (USE_MOCK) {
    return mockSendMessage(message, context);
  }

  // companyId is required by the backend. Default to 9002 (demo company) if not provided.
  const companyId = context.companyId || context.screenContext?.companyId || 9002;

  const payload = {
    message,
    companyId: Number(companyId),
    // Backend AIChatRequestDTO expects "sessionId" (not "conversationId")
    sessionId: conversationId || null,
  };

  // POST with credentials so browser sends VSESSID cookie (SessionCookieGateFilter).
  // HMAC removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08.
  // Let errors propagate to caller — NO silent mock fallback.
  const response = await api.post('/ai/chat', payload);
  return normaliseResponse(response.data);
}

// handleAction removed — Cleanup zombie widget Nivel A, CEO directive 2026-05-06+2026-05-08.
// /api/ai/action backend endpoint never existed (verified via grep — 0 matches in controller/ai/).
// The actionButtons UI flow was also zombie code (backend never returned actionButtons field).

/**
 * Get a success message after registration completes.
 */
export function getRegistrationSuccessMessage() {
  return mockGetRegistrationSuccessMessage();
}

/**
 * Get the initial greeting message.
 *
 * Uses the mock greeting locally — backend greeting is fetched via sendMessage
 * with an empty/greeting payload if the caller wants a server-side greeting.
 *
 * @param {boolean} isAuthenticated
 * @param {object|null} screenContext
 */
export function getGreeting(isAuthenticated = true, screenContext = null) {
  // Greeting is always local (instant, no network latency on chat open)
  return mockGetGreeting(isAuthenticated, screenContext);
}

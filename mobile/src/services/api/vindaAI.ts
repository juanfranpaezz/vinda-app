/**
 * VINDA AI — mobile API service.
 *
 * Calls real backend at /api/ai/chat when available, falls back to mock.
 *
 * Security: POST /api/ai/chat and /api/ai/action are signed with HMAC-SHA256.
 * Header: X-VINDA-Widget-Signature: sha256=<hex>
 * Secret: EXPO_PUBLIC_WIDGET_HMAC_SECRET (Metro inlines EXPO_PUBLIC_* at build time).
 *
 * Runtime: React Native 0.72+ ships `global.crypto` (via JSI), so
 * `crypto.subtle` is available without additional dependencies.
 * If the crypto global is missing (old Hermes build), signing is skipped
 * and the backend may reject with 403 — the UI falls back to mock.
 *
 * Trade-off (hackathon):
 *   Secret is embedded in the JS bundle. Acceptable because the AI endpoint
 *   is read-mostly and unauthenticated; the only risk is rate-limit bypass.
 *   SECRET TO BE FILLED: read PENTEST_P1_FIX_2026-04-11.md for the value,
 *   then set EXPO_PUBLIC_WIDGET_HMAC_SECRET in mobile/.env / EAS secrets.
 */

import { httpClient } from './httpClient';

// ── Types (inline — mirrors mobile/mobile/mobile/src/types/vindaAI.ts) ───────

export type MessageRole = 'user' | 'assistant';
export type MessageContentType =
  | 'text'
  | 'appointment_card'
  | 'quick_replies'
  | 'typing'
  | 'registration_card'
  | 'error';

export interface ActionButton {
  id: string;
  label: string;
}

export interface AppointmentCardData {
  serviceName: string;
  professionalName: string;
  branchName: string;
  dateTime: string;
  durationMinutes: number;
  price: number;
  currency: string;
}

export interface ChatMessage {
  id: string;
  role: MessageRole;
  contentType: MessageContentType;
  text?: string;
  appointmentCard?: AppointmentCardData;
  quickReplies?: string[];
  actionButtons?: ActionButton[];
  timestamp: number;
}

export interface AIResponse {
  message: ChatMessage;
  quickReplies?: string[];
  conversationId?: string;
}

export interface AIScreenContext {
  screen: string;
  greeting?: boolean;
  appointmentId?: string;
  query?: string;
  companyId?: string;
  companyName?: string;
  filter?: string;
}

export interface AIChatResponseDTO {
  message: string;
  conversationId: string;
  contentType: 'text' | 'appointment_card' | 'registration_card' | 'error';
  data?: Record<string, unknown>;
  quickReplies?: string[];
  actionButtons?: ActionButton[];
  appointmentCard?: AppointmentCardData;
}

// ── HMAC signing ─────────────────────────────────────────────────────────────

/**
 * Widget HMAC secret — set via EXPO_PUBLIC_WIDGET_HMAC_SECRET.
 * Metro inlines process.env.EXPO_PUBLIC_* at bundle time.
 * SOURCE: PENTEST_P1_FIX_2026-04-11.md (backend worker output).
 */
const WIDGET_HMAC_SECRET: string = process.env.EXPO_PUBLIC_WIDGET_HMAC_SECRET ?? '';

/** Cached imported CryptoKey (derived once, reused). */
let _hmacKey: CryptoKey | null = null;

/**
 * Import the HMAC-SHA256 key from the secret.
 * Returns null if:
 *   - Secret is not configured
 *   - global.crypto.subtle is unavailable (old Hermes / test env)
 */
async function getHmacKey(): Promise<CryptoKey | null> {
  if (_hmacKey !== null) return _hmacKey;
  if (!WIDGET_HMAC_SECRET) {
    if (__DEV__) {
      console.warn('[VINDA AI] EXPO_PUBLIC_WIDGET_HMAC_SECRET not set — requests will not be signed.');
    }
    return null;
  }

  // global.crypto.subtle is available in RN 0.72+ (Hermes with JSI)
  const subtleCrypto = global?.crypto?.subtle;
  if (!subtleCrypto) {
    if (__DEV__) {
      console.warn('[VINDA AI] crypto.subtle unavailable — HMAC signing skipped.');
    }
    return null;
  }

  try {
    const enc = new TextEncoder();
    _hmacKey = await subtleCrypto.importKey(
      'raw',
      enc.encode(WIDGET_HMAC_SECRET),
      { name: 'HMAC', hash: 'SHA-256' },
      false,
      ['sign'],
    );
  } catch (e) {
    if (__DEV__) {
      console.error('[VINDA AI] Failed to import HMAC key:', e);
    }
    _hmacKey = null;
  }
  return _hmacKey;
}

/**
 * Compute HMAC-SHA256 over a serialised JSON body.
 * Returns "sha256=<hex>" or null if signing is unavailable.
 */
async function computeWidgetHmac(bodyJson: string): Promise<string | null> {
  const key = await getHmacKey();
  if (!key) return null;

  const subtleCrypto = global?.crypto?.subtle;
  if (!subtleCrypto) return null;

  const enc = new TextEncoder();
  const buf = await subtleCrypto.sign('HMAC', key, enc.encode(bodyJson));
  const hex = Array.from(new Uint8Array(buf))
    .map((b) => b.toString(16).padStart(2, '0'))
    .join('');
  return `sha256=${hex}`;
}

/**
 * POST with HMAC-signed body. Falls through to unsigned if secret is absent.
 */
async function signedPost<T>(path: string, payload: unknown): Promise<T> {
  const bodyJson = JSON.stringify(payload);
  const signature = await computeWidgetHmac(bodyJson);

  const headers: Record<string, string> = {};
  if (signature) {
    headers['X-VINDA-Widget-Signature'] = signature;
  }

  const { data } = await httpClient.post<T>(path, payload, { headers });
  return data;
}

// ── Helpers ───────────────────────────────────────────────────────────────────

let messageCounter = 0;

function makeId(): string {
  return `ai-${Date.now()}-${++messageCounter}`;
}

function delay(ms: number): Promise<void> {
  return new Promise((resolve) => setTimeout(resolve, ms));
}

function mapBackendResponse(dto: AIChatResponseDTO, conversationId?: string): AIResponse {
  return {
    message: {
      id: makeId(),
      role: 'assistant',
      contentType: dto.contentType,
      text: dto.message,
      appointmentCard: dto.appointmentCard,
      actionButtons: dto.actionButtons,
      timestamp: Date.now(),
    },
    quickReplies: dto.quickReplies,
    conversationId: dto.conversationId ?? conversationId,
  };
}

// ── Backend availability probe ────────────────────────────────────────────────

let backendAvailable: boolean | null = null;

async function isBackendAvailable(): Promise<boolean> {
  if (backendAvailable !== null) return backendAvailable;
  try {
    await signedPost('/api/ai/chat', { message: 'ping' });
    backendAvailable = true;
  } catch (err: unknown) {
    const status = (err as { response?: { status?: number } })?.response?.status;
    // 4xx = endpoint exists but rejected input (expected)
    backendAvailable = status !== undefined && status >= 400 && status < 500;
  }
  return backendAvailable;
}

/** Reset probe cache (useful after config changes or tests). */
export function resetBackendProbe(): void {
  backendAvailable = null;
}

// ── Real API calls ────────────────────────────────────────────────────────────

async function sendMessageAPI(
  message: string,
  context?: AIScreenContext & { isAuthenticated?: boolean },
  conversationId?: string,
): Promise<AIResponse> {
  const dto = await signedPost<AIChatResponseDTO>('/api/ai/chat', {
    message,
    conversationId,
    context,
  });
  return mapBackendResponse(dto, conversationId);
}

async function handleActionButtonAPI(
  actionId: string,
  conversationId?: string,
): Promise<AIResponse> {
  const dto = await signedPost<AIChatResponseDTO>('/api/ai/action', {
    actionId,
    conversationId,
  });
  return mapBackendResponse(dto, conversationId);
}

// ── Mock implementation (fallback) ────────────────────────────────────────────

const GREETING_KEYWORDS = ['hola', 'buenas', 'hey', 'hi'];
const BOOKING_KEYWORDS = ['reservar', 'turno', 'agendar', 'sacar turno', 'quiero un turno', 'confirmar'];
const MY_APPOINTMENTS_KEYWORDS = ['mis turnos', 'ver turnos', 'tengo turno', 'proximos turnos'];
const CANCEL_KEYWORDS = ['cancelar', 'anular', 'no puedo ir'];

function detectIntent(text: string): 'greeting' | 'booking' | 'my_appointments' | 'cancel' | 'unknown' {
  const lower = text.toLowerCase().trim();
  if (GREETING_KEYWORDS.some((k) => lower.includes(k))) return 'greeting';
  if (BOOKING_KEYWORDS.some((k) => lower.includes(k))) return 'booking';
  if (MY_APPOINTMENTS_KEYWORDS.some((k) => lower.includes(k))) return 'my_appointments';
  if (CANCEL_KEYWORDS.some((k) => lower.includes(k))) return 'cancel';
  return 'unknown';
}

async function sendMessageMock(
  message: string,
  context?: AIScreenContext & { isAuthenticated?: boolean },
): Promise<AIResponse> {
  await delay(1000 + Math.random() * 1000);
  const intent = detectIntent(message);
  const isAuthenticated = context?.isAuthenticated === true;
  const AUTH_REQUIRED = ['booking', 'my_appointments', 'cancel'];

  if (!isAuthenticated && AUTH_REQUIRED.includes(intent)) {
    return {
      message: {
        id: makeId(),
        role: 'assistant',
        contentType: 'text',
        text: 'Para reservar tu turno necesitas una cuenta VINDA.\n\n✓ Reservar turnos al instante\n✓ Recordatorios automáticos\n✓ Historial de turnos\n\n¿Querés crear tu cuenta ahora?',
        timestamp: Date.now(),
        actionButtons: [
          { id: 'register_yes', label: 'Sí, crear cuenta' },
          { id: 'register_no', label: 'No, gracias' },
        ],
      },
    };
  }

  switch (intent) {
    case 'greeting':
      return {
        message: {
          id: makeId(),
          role: 'assistant',
          contentType: 'text',
          text: 'Hola! Soy VINDA, tu asistente virtual de turnos. ¿En qué te puedo ayudar hoy?',
          timestamp: Date.now(),
          quickReplies: ['Reservar turno', 'Ver mis turnos', 'Cancelar turno'],
        },
      };
    case 'booking':
      return {
        message: {
          id: makeId(),
          role: 'assistant',
          contentType: 'appointment_card',
          text: 'Encontré este turno disponible para vos:',
          appointmentCard: {
            serviceName: 'Corte de pelo',
            professionalName: 'Maria García',
            branchName: 'Sucursal Centro',
            dateTime: new Date(Date.now() + 86400000).toISOString(),
            durationMinutes: 30,
            price: 5500,
            currency: 'ARS',
          },
          timestamp: Date.now(),
        },
      };
    case 'my_appointments':
      return {
        message: {
          id: makeId(),
          role: 'assistant',
          contentType: 'text',
          text: 'Tenés 2 turnos próximos:\n\n1. Corte de pelo - Mañana a las 10:00\n2. Masaje relajante - Viernes a las 15:30\n\n¿Querés cancelar o modificar alguno?',
          timestamp: Date.now(),
          quickReplies: ['Cancelar turno', 'Reservar otro turno'],
        },
      };
    case 'cancel':
      return {
        message: {
          id: makeId(),
          role: 'assistant',
          contentType: 'text',
          text: 'Entendido. ¿Cuál turno querés cancelar? Decime el servicio o la fecha y te lo busco.',
          timestamp: Date.now(),
        },
      };
    default:
      return {
        message: {
          id: makeId(),
          role: 'assistant',
          contentType: 'text',
          text: 'No estoy segura de haber entendido. Puedo ayudarte a reservar turnos, ver tus próximos turnos o cancelar uno existente. ¿Qué necesitás?',
          timestamp: Date.now(),
          quickReplies: ['Reservar turno', 'Ver mis turnos', 'Cancelar turno'],
        },
      };
  }
}

async function handleActionButtonMock(actionId: string): Promise<AIResponse> {
  await delay(400);
  if (actionId === 'register_yes') {
    return {
      message: {
        id: makeId(),
        role: 'assistant',
        contentType: 'registration_card',
        text: 'Perfecto! Completá estos datos para crear tu cuenta:',
        timestamp: Date.now(),
      },
    };
  }
  return {
    message: {
      id: makeId(),
      role: 'assistant',
      contentType: 'text',
      text: 'Sin problema. Cuando quieras reservar, avisame y te ayudo.',
      timestamp: Date.now(),
    },
  };
}

// ── Public API ────────────────────────────────────────────────────────────────

export async function sendMessage(
  message: string,
  context?: AIScreenContext & { isAuthenticated?: boolean },
  conversationId?: string,
): Promise<AIResponse> {
  const useBackend = await isBackendAvailable();
  if (useBackend) {
    try {
      return await sendMessageAPI(message, context, conversationId);
    } catch {
      return sendMessageMock(message, context);
    }
  }
  return sendMessageMock(message, context);
}

export async function handleActionButton(
  actionId: string,
  conversationId?: string,
): Promise<AIResponse> {
  const useBackend = await isBackendAvailable();
  if (useBackend) {
    try {
      return await handleActionButtonAPI(actionId, conversationId);
    } catch {
      return handleActionButtonMock(actionId);
    }
  }
  return handleActionButtonMock(actionId);
}

export function getRegistrationSuccessMessage(): ChatMessage {
  return {
    id: makeId(),
    role: 'assistant',
    contentType: 'text',
    text: '¡Bienvenido/a a VINDA! Tu cuenta fue creada con éxito. Ahora sí, ¡vamos a reservar tu turno!',
    timestamp: Date.now(),
  };
}

export function getGreetingMessage(
  context?: AIScreenContext & { isAuthenticated?: boolean },
): ChatMessage {
  const isAuthenticated = context?.isAuthenticated !== false;
  let text = isAuthenticated
    ? 'Hola! Soy VINDA, tu asistente virtual de turnos. ¿Cómo te puedo ayudar?'
    : 'Hola! Soy VINDA. Podés buscar servicios y horarios. Si querés reservar, te ayudo a crear tu cuenta en segundos.';

  if (isAuthenticated && context?.screen) {
    switch (context.screen) {
      case 'appointment_detail':
        text = 'Veo que estás mirando un turno. ¿Querés reprogramarlo, cancelarlo, o consultar algo?';
        break;
      case 'appointments':
        text = 'Veo tus turnos. ¿Querés reservar uno nuevo, cancelar o reprogramar alguno?';
        break;
      case 'search':
        text = context.query
          ? `Buscaste "${context.query}". ¿Querés que te ayude a encontrar las mejores opciones?`
          : '¿Qué estás buscando? Contame y te encuentro las mejores opciones.';
        break;
      case 'company':
        text = context.companyName
          ? `¿Te interesa ${context.companyName}? Puedo mostrarte horarios disponibles.`
          : '¿Te interesa este lugar? Puedo mostrarte horarios disponibles.';
        break;
      default:
        break;
    }
  }

  return {
    id: makeId(),
    role: 'assistant',
    contentType: 'text',
    text,
    timestamp: Date.now(),
  };
}

/**
 * Servicio para obtener presets del loader desde la API.
 * Cache en memoria + localStorage para evitar peticiones repetidas y proveer fallback offline.
 */
// NEW-03 W-B10b: privacy-mode crash protection — replaces raw localStorage with try-catch wrapper
import { safeGetJSON, safeSetJSON, safeGetItem, safeRemoveItem } from '../utils/safeLocalStorage';

const API_BASE = `${import.meta.env.VITE_API_BASE_URL || 'http://localhost:8080/api'}/loader-presets`;

const memoryCache = new Map();
const LS_KEY_PREFIX = 'vinda_loader_preset_';

function getFromLocalStorage(name) {
  return safeGetJSON(LS_KEY_PREFIX + name, null);
}

function saveToLocalStorage(name, config) {
  // safeSetJSON internally handles JSON.stringify + storage errors (quota, unavailable)
  safeSetJSON(LS_KEY_PREFIX + name, config);
}

/**
 * Obtiene la config de un preset por nombre usando el endpoint dedicado /by-name/{name}.
 * Estrategia de cache: memoria → localStorage → API → fallback null.
 * @param {string} name - Nombre del preset (ej. "VINDA DEFINITIVO")
 * @returns {Promise<Object|null>} config del preset o null si no existe o falla
 */
export async function getPresetConfigByName(name) {
  if (!name || typeof name !== 'string') return null;
  const key = name.trim();

  // 1. Cache en memoria (más rápido, mismo tab)
  if (memoryCache.has(key)) return memoryCache.get(key);

  // 2. Cache en localStorage (persiste entre recargas)
  const cached = getFromLocalStorage(key);
  if (cached) {
    memoryCache.set(key, cached);
    return cached;
  }

  // 3. Fetch desde API — endpoint público, no requiere auth
  try {
    const encodedName = encodeURIComponent(key);
    const response = await fetch(`${API_BASE}/by-name/${encodedName}`);
    if (!response.ok) return null;
    const preset = await response.json();
    const config = preset?.config ?? null;
    if (config) {
      memoryCache.set(key, config);
      saveToLocalStorage(key, config);
    }
    return config;
  } catch {
    return null;
  }
}

/**
 * Obtiene todos los presets (para la demo page y panel admin).
 * Endpoint público — no requiere auth.
 * @returns {Promise<Array>} lista de presets o []
 */
export async function getAllPresets() {
  try {
    const response = await fetch(API_BASE);
    if (!response.ok) return [];
    return await response.json();
  } catch {
    return [];
  }
}

/**
 * Invalida el cache para un preset específico (llamar después de actualizar desde el panel admin).
 * @param {string} name
 */
export function invalidatePresetCache(name) {
  if (!name) return;
  const key = name.trim();
  memoryCache.delete(key);
  safeRemoveItem(LS_KEY_PREFIX + key);
}

/**
 * Invalida todo el cache de presets en memoria y localStorage.
 * Llamar después de cualquier mutación (create/update/delete).
 */
export function invalidateAllPresetCache() {
  memoryCache.clear();
  // Object.keys(localStorage) iteration has no helper equivalent (no listKeys API);
  // remains raw with try-catch — falls back to no-op if storage unavailable (in-memory cache cleared above is sufficient)
  try {
    const keys = Object.keys(localStorage).filter((k) => k.startsWith(LS_KEY_PREFIX));
    keys.forEach((k) => safeRemoveItem(k));
  } catch {
    // Storage unavailable — memory cache already cleared, in-memory fallback handled by safeRemoveItem
  }
}

/**
 * Obtiene el token de auth almacenado.
 * @returns {string|null}
 */
function getAuthToken() {
  return safeGetItem('vinda_token', null);
}

/**
 * Crea un nuevo preset (requiere rol ADMINISTRATOR).
 * @param {string} name
 * @param {Object} config
 * @returns {Promise<Object|null>} preset creado o null si falla
 */
export async function createPreset(name, config) {
  const token = getAuthToken();
  if (!token) return null;
  try {
    const response = await fetch(API_BASE, {
      method: 'POST',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({ name, config }),
    });
    if (!response.ok) return null;
    const preset = await response.json();
    invalidateAllPresetCache();
    return preset;
  } catch {
    return null;
  }
}

/**
 * Actualiza un preset existente (requiere rol ADMINISTRATOR).
 * @param {string} id
 * @param {string} name
 * @param {Object} config
 * @returns {Promise<Object|null>} preset actualizado o null si falla
 */
export async function updatePreset(id, name, config) {
  const token = getAuthToken();
  if (!token) return null;
  try {
    const response = await fetch(`${API_BASE}/${id}`, {
      method: 'PUT',
      headers: {
        'Content-Type': 'application/json',
        Authorization: `Bearer ${token}`,
      },
      body: JSON.stringify({ name, config }),
    });
    if (!response.ok) return null;
    const preset = await response.json();
    invalidateAllPresetCache();
    return preset;
  } catch {
    return null;
  }
}

/**
 * Elimina un preset (requiere rol ADMINISTRATOR).
 * No permite eliminar presets canónicos (el backend devuelve 400).
 * @param {string} id
 * @returns {Promise<{ok: boolean, canonical: boolean}>}
 */
export async function deletePreset(id) {
  const token = getAuthToken();
  if (!token) return { ok: false, canonical: false };
  try {
    const response = await fetch(`${API_BASE}/${id}`, {
      method: 'DELETE',
      headers: { Authorization: `Bearer ${token}` },
    });
    if (response.status === 400) return { ok: false, canonical: true };
    if (!response.ok) return { ok: false, canonical: false };
    invalidateAllPresetCache();
    return { ok: true, canonical: false };
  } catch {
    return { ok: false, canonical: false };
  }
}

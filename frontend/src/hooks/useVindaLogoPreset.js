import { useState, useEffect, useRef } from 'react';
import { getPresetConfigByName } from '../services/loaderPresetService';

const PRESET_NAME = 'VINDA LOGO NUEVO';

/**
 * Config fallback para el logo VINDA cuando la API no responde.
 * IMPORTANTE: debe coincidir con el preset "VINDA LOGO NUEVO" del seeder.
 */
const FALLBACK_CONFIG = {
  speed: 2.4,
  strokeV: 36,
  strokeOrbit: 36,
  vAngle: 60,
  dotRadius: 33,
  dotVisible: false,
  orbitYOffset: -70,
  orbitScale: 0.96,
  easingMode: 'linear',
  outlineEnabled: true,
  outlineVWidth: 18,
  outlineOrbitWidth: 18,
  backgroundColor: 'transparent',
  floatEnabled: false,
};

/** Cache en memoria para el hook (evita refetches entre montajes) */
let logoPresetCache = null;

/**
 * Hook que obtiene el preset "VINDA LOGO NUEVO" desde la API con cache en memoria.
 * Acepta overrides que se mezclan sobre la config del preset.
 *
 * @param {{ size?: number, color?: string, [key: string]: any }} overrides
 * @returns {{ config: Object, loading: boolean }}
 */
export function useVindaLogoPreset(overrides = {}) {
  const [baseConfig, setBaseConfig] = useState(logoPresetCache || FALLBACK_CONFIG);
  const [loading, setLoading] = useState(!logoPresetCache);
  const cancelled = useRef(false);

  useEffect(() => {
    cancelled.current = false;

    // Si ya está en cache de módulo, no volver a fetchar
    if (logoPresetCache) {
      setBaseConfig(logoPresetCache);
      setLoading(false);
      return;
    }

    setLoading(true);
    getPresetConfigByName(PRESET_NAME)
      .then((fetched) => {
        if (cancelled.current) return;
        const resolved = fetched ? { ...FALLBACK_CONFIG, ...fetched } : FALLBACK_CONFIG;
        logoPresetCache = resolved;
        setBaseConfig(resolved);
        setLoading(false);
      })
      .catch(() => {
        if (cancelled.current) return;
        setBaseConfig(FALLBACK_CONFIG);
        setLoading(false);
      });

    return () => {
      cancelled.current = true;
    };
  }, []);

  const config = { ...baseConfig, ...overrides };
  return { config, loading };
}

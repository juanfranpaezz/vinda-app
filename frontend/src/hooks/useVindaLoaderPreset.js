import { useState, useEffect } from 'react';
import { getPresetConfigByName } from '../services/loaderPresetService';

const PRESET_NAME = 'VINDA DEFINITIVO';

/**
 * Config por defecto que replica el preset "VINDA DEFINITIVO" (seeder en LoaderPresetSeeder.java).
 * Se usa si la API falla o el preset no está en BD, garantizando
 * que el loader siempre muestre la apariencia correcta de la marca.
 * IMPORTANTE: estos valores DEBEN coincidir con los del seeder backend.
 */
const DEFAULT_CONFIG = {
  speed: 2.5,
  strokeV: 56,
  strokeOrbit: 8,
  vAngle: 57,
  dotRadius: 12,
  orbitYOffset: 0,
  orbitScale: 1.0,
  easingMode: 'linear',
  easingIntensity: 100,
  outlineEnabled: true,
  outlineVWidth: 2,
  outlineOrbitWidth: 2,
  backgroundColor: '#ffffff',
  color: '#0f3a5a',
  dotVisible: true,
  floatEnabled: false,
  floatIntensity: 'medium',
  floatSpeed: 'normal',
  floatPattern: 'smooth',
};

/**
 * Hook que devuelve la config del loader "VINDA DEFINITIVO" desde la API (con cache).
 * Mientras carga o si falla, devuelve config por defecto para que el loader siempre se pueda mostrar.
 * @returns {{ config: Object, loading: boolean }}
 */
export function useVindaLoaderPreset() {
  const [config, setConfig] = useState(DEFAULT_CONFIG);
  const [loading, setLoading] = useState(true);

  useEffect(() => {
    let cancelled = false;
    setLoading(true);
    getPresetConfigByName(PRESET_NAME).then((fetched) => {
      if (cancelled) return;
      setConfig(fetched ? { ...DEFAULT_CONFIG, ...fetched } : DEFAULT_CONFIG);
      setLoading(false);
    }).catch(() => {
      if (!cancelled) {
        setConfig(DEFAULT_CONFIG);
        setLoading(false);
      }
    });
    return () => { cancelled = true; };
  }, []);

  return { config, loading };
}

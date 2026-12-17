import React, { useState, useEffect } from 'react';
import VindaOrbitLoaderV3 from '../VindaOrbitLoaderV3';
import { getPresetConfigByName } from '../../services/loaderPresetService';
import { getLogoColorFromDOM } from '../../utils/logoColor';

const PRESET_NAME = 'VINDA LOGO';

/** Tamaño del logo en auth pages (login/register) */
const AUTH_LOGO_SIZE = 80;

/** Returns theme-aware logo color: light blue on dark bg, navy on light bg */
function getLogoColor() {
  return getLogoColorFromDOM();
}

/** Fallback con preset "VINDA LOGO" exacto (CEO decision 2026-04-08) */
const FALLBACK_CONFIG_BASE = {
  size: AUTH_LOGO_SIZE,
  speed: 2.4,
  backgroundColor: 'transparent',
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
  floatEnabled: false,
};

/**
 * Logo estático VINDA para login/registro.
 * Usa el preset "VINDA LOGO" desde la API (mismo que en /vinda-loader).
 * Si no está disponible, usa config local.
 * Color adapta al tema activo para visibilidad en dark/light mode.
 */
const AuthLogo = () => {
  const [config, setConfig] = useState(null);
  const [logoColor, setLogoColor] = useState(() => getLogoColor());

  useEffect(() => {
    // Sync color on theme changes
    setLogoColor(getLogoColor());
    const observer = new MutationObserver(() => setLogoColor(getLogoColor()));
    observer.observe(document.documentElement, { attributes: true, attributeFilter: ['data-theme'] });
    return () => observer.disconnect();
  }, []);

  useEffect(() => {
    let cancelled = false;
    getPresetConfigByName(PRESET_NAME).then((fetched) => {
      if (!cancelled && fetched) {
        // Apply "VINDA LOGO" preset overrides: size, dotVisible=false, floatEnabled=false
        setConfig({
          ...fetched,
          size: AUTH_LOGO_SIZE,
          backgroundColor: 'transparent',
          dotVisible: false,
          floatEnabled: false,
        });
      } else if (!cancelled) {
        setConfig(null); // use FALLBACK_CONFIG_BASE + logoColor
      }
    }).catch(() => {
      if (!cancelled) setConfig(null);
    });
    return () => { cancelled = true; };
  }, []);

  const loaderConfig = config
    ? { ...config, color: logoColor }
    : { ...FALLBACK_CONFIG_BASE, color: logoColor };

  return (
    <div className="auth-brand__logo" aria-hidden>
      <VindaOrbitLoaderV3 {...loaderConfig} />
    </div>
  );
};

export default AuthLogo;

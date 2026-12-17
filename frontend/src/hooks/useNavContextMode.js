import { useState, useEffect, useCallback } from 'react';
// NEW-03 W-B10b: privacy-mode crash protection — fixes useState lazy initializer crash on Brave/Safari incognito
import { safeGetItem, safeSetItem } from '../utils/safeLocalStorage';

const STORAGE_KEY = 'vinda_nav_context';

/**
 * Infiere el modo de navegación según la URL (§28 — deep links y coherencia barra/subheader).
 * @returns {'personal' | 'business' | null} null = ruta neutra, no forzar cambio
 */
export function inferNavModeFromPath(pathname) {
  if (!pathname || typeof pathname !== 'string') return null;

  if (
    pathname.startsWith('/owner/register')
    || pathname.startsWith('/owner/company-setup')
    || pathname.startsWith('/owner/setup-complete')
  ) {
    return 'personal';
  }

  if (pathname.startsWith('/dashboard/')) return 'business';
  if (pathname.startsWith('/owner/')) return 'business';
  if (pathname.startsWith('/professional/')) return 'business';

  if (pathname.startsWith('/client/')) return 'personal';
  if (pathname === '/search' || pathname.startsWith('/search/')) return 'personal';
  if (pathname === '/chat') return 'personal';
  if (pathname.startsWith('/invite/')) return 'personal';
  if (pathname.startsWith('/reservar/')) return 'personal';
  if (pathname.startsWith('/companies') || pathname.startsWith('/company/')) return 'personal';
  if (pathname === '/professionals' || pathname.startsWith('/professionals/')) return 'personal';
  if (pathname.startsWith('/notifications')) return 'personal';
  if (pathname.startsWith('/invitations')) return 'personal';
  if (pathname === '/ayuda') return 'personal';
  if (pathname === '/') return 'personal';

  return null;
}

/**
 * Modo de navegación §28 PO: "personal" vs "business".
 * @param {boolean} canUseBusinessMode
 * @param {string} pathname - useLocation().pathname para sincronizar con la ruta
 */
export function useNavContextMode(canUseBusinessMode, pathname = '') {
  const [mode, setModeState] = useState(() => {
    if (typeof window === 'undefined' || !canUseBusinessMode) return 'personal';
    const inferred = inferNavModeFromPath(pathname);
    if (inferred) return inferred;
    const v = safeGetItem(STORAGE_KEY);
    if (v === 'business' || v === 'personal') return v;
    return 'personal';
  });

  useEffect(() => {
    if (!canUseBusinessMode) {
      setModeState('personal');
      return;
    }
    const inferred = inferNavModeFromPath(pathname);
    if (inferred !== null) {
      setModeState((prev) => {
        if (prev === inferred) return prev;
        safeSetItem(STORAGE_KEY, inferred);
        return inferred;
      });
      return;
    }
    const v = safeGetItem(STORAGE_KEY);
    if (v === 'business' || v === 'personal') setModeState(v);
  }, [canUseBusinessMode, pathname]);

  const setNavMode = useCallback(
    (next) => {
      if (!canUseBusinessMode) return;
      const v = next === 'business' ? 'business' : 'personal';
      setModeState(v);
      safeSetItem(STORAGE_KEY, v);
    },
    [canUseBusinessMode],
  );

  const navMode = canUseBusinessMode ? mode : 'personal';
  return { navMode, setNavMode };
}

/** Home del logo en modo negocio según rol activo del subheader */
export function businessHomePath(effectiveRole) {
  if (effectiveRole === 'OWNER' || effectiveRole === 'SUPERVISOR') {
    return '/owner/home';
  }
  if (effectiveRole === 'PROFESSIONAL') {
    return '/professional/schedule';
  }
  return '/dashboard/branches';
}

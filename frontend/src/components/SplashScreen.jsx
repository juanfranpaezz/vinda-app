import React, { useEffect, useRef } from 'react';
import VindaOrbitLoaderV3 from './VindaOrbitLoaderV3';
import styles from './splashScreen.module.css';

/*
  SplashScreen — Variante B "Ultra dark + Glow sky"
  CEO eligió 2026-05-17: fondo #081323 + glow azul pulsante sincronizado 2.5s.

  Uso en App.jsx:
    <SplashScreen onDone={() => setSplashVisible(false)} />

  El componente se autodestruye después de SPLASH_DURATION_MS.
  El prop onDone notifica al padre para unmount (tras el fade-out de 400ms).
*/

/*
  [R-46] Parámetros CEO-locked del splash (loader-splash.html 2026-05-15 + showcase Var B).
  strokeV=36, strokeOrbit=36 → mismo peso visual V y órbita (preset "VINDA DEFINITIVO" splash).
  outlineVWidth=outlineOrbitWidth=13 → outline grueso para separar capas en fondo oscuro.
  dotRadius=41 → dot grande, visible a tamaño splash (234px).
  orbitYOffset=-100 → cy efectivo=430 (órbita cruza la V en la zona correcta).
  orbitScale=0.96 → rx≈434, ry≈111 (proporción CEO-locked).
  backgroundColor='#081323' → outline "tapa" el fondo ultra dark (CRÍTICO para efecto 3D).
  Si backgroundColor no coincide con el fondo del stage, las capas de outline rompen
  la ilusión de profundidad y se ven como bordes oscuros flotando. [UX-LOCK]
*/
const SPLASH_LOGO_CONFIG = {
  size: 234,
  color: '#ffffff',
  speed: 2.3,
  strokeV: 36,
  strokeOrbit: 36,
  vAngle: 57,
  dotRadius: 41,
  orbitYOffset: -100,
  orbitScale: 0.96,
  easingMode: 'linear',
  easingIntensity: 100,
  outlineEnabled: true,
  outlineVWidth: 13,
  outlineOrbitWidth: 13,
  // [R-46] DEBE coincidir con el fondo del container (.splash background: #081323).
  // Si cambia el fondo del splash, actualizar este valor también. [UX-LOCK]
  backgroundColor: '#081323',
  dotVisible: true,
  // [R-46] floatEnabled=false: la flotación la hace el CSS (.logoWrapper animation)
  // para que pueda estar sincronizada con el glow (dos animation en el mismo elemento).
  // Si usáramos floatEnabled=true del componente, el glow y la flotación correrían
  // en rAF independientes con riesgo de desfase de frame entre transform y filter.
  floatEnabled: false,
};

/*
  [R-46] SPLASH_DURATION_MS = 2500ms (= 1 ciclo completo de flotación).
  El splash dura exactamente 1 ciclo completo antes de iniciar el fade-out (400ms).
  Total tiempo visible: 2500 + 400 = 2900ms.
  Por qué 2500ms: coincide con el ciclo de flotación (2.5s) para que el logo esté
  en posición neutral (Y=0) cuando empieza el fade-out — transición más suave.
*/
const SPLASH_DURATION_MS = 2500;
const FADE_OUT_MS = 400;

/**
 * Pantalla de splash full-screen Variante B "Ultra dark + Glow sky".
 * Se muestra durante SPLASH_DURATION_MS y luego hace fade-out antes de notificar onDone.
 *
 * @param {{ onDone: () => void }} props
 */
const SplashScreen = ({ onDone }) => {
  const containerRef = useRef(null);

  useEffect(() => {
    // [R-46] Dos timers en refs para poder cancelar ambos si el componente se
    // unmonta antes de completar la secuencia (evita setState en componente desmontado).
    let unmountTimer = null;

    const fadeTimer = setTimeout(() => {
      const el = containerRef.current;
      if (el) {
        el.classList.add(styles.fadeOut);
      }
      // Después del fade-out, notificar al padre para unmount
      unmountTimer = setTimeout(() => {
        onDone?.();
      }, FADE_OUT_MS);
    }, SPLASH_DURATION_MS);

    return () => {
      clearTimeout(fadeTimer);
      if (unmountTimer) clearTimeout(unmountTimer);
    };
  }, [onDone]);

  return (
    <div
      ref={containerRef}
      className={styles.splash}
      // a11y: informa a screen readers que la app está cargando
      role="status"
      aria-label="Cargando VINDA"
      aria-busy="true"
      aria-live="polite"
    >
      <div className={styles.logoWrapper} aria-hidden="true">
        <VindaOrbitLoaderV3 {...SPLASH_LOGO_CONFIG} />
        <p className={styles.caption}>Cargando VINDA</p>
      </div>
    </div>
  );
};

export default SplashScreen;

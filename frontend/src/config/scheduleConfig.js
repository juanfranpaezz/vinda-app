/**
 * Configuración centralizada para visualización de horarios
 * 
 * Este archivo contiene todas las constantes configurables relacionadas
 * con la visualización del calendario de horarios profesionales.
 * 
 * RESPONSIVE: Los valores base se ajustan según el viewport usando CSS variables.
 */

import { useState, useEffect } from 'react';

export const SCHEDULE_DISPLAY_CONFIG = {
  /**
   * Factor de conversión de minutos a unidades de altura rem
   * 
   * Valores base por viewport:
   * - Mobile (< 768px): 0.04rem/min (más compacto)
   * - Tablet (768-1024px): 0.05rem/min (estándar)
   * - Desktop (> 1024px): 0.06rem/min (más espaciado)
   * 
   * Estos valores se aplican mediante CSS variables y media queries.
   * Ver: scheduleDisplay.css
   */
  REM_PER_MINUTE: {
    mobile: 0.04,    // 60 mins = 2.4rem en mobile
    tablet: 0.05,    // 60 mins = 3rem en tablet
    desktop: 0.06,   // 60 mins = 3.6rem en desktop
  },

  /**
   * Altura mínima para slots (en rem)
   * Garantiza legibilidad incluso para duraciones muy cortas
   */
  MIN_SLOT_HEIGHT_REM: 0.5,

  /**
   * Altura máxima para slots (en rem)
   * Previene slots excesivamente grandes para duraciones largas
   */
  MAX_SLOT_HEIGHT_REM: 8,

  /**
   * Duraciones comunes de turno (en minutos)
   * Para validación y sugerencias en UI
   */
  COMMON_SLOT_DURATIONS: [15, 20, 30, 45, 60, 90, 120],

  /**
   * Duraciones comunes de descanso (en minutos)
   * Para validación y sugerencias en UI
   */
  COMMON_BREAK_DURATIONS: [5, 10, 15, 20, 30],
};

/**
 * Obtiene el factor de conversión según el ancho del viewport actual
 * 
 * @returns {number} Factor rem por minuto apropiado para el viewport
 */
export const getRemPerMinute = () => {
  if (typeof window === 'undefined') {
    return SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.tablet;
  }

  const width = window.innerWidth;

  if (width < 768) {
    return SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.mobile;
  } else if (width < 1024) {
    return SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.tablet;
  } else {
    return SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.desktop;
  }
};

/**
 * Calcula la altura en rem para una duración dada
 * 
 * @param {number} durationMinutes - Duración en minutos
 * @param {number} [remPerMinute] - Factor de conversión (opcional, usa viewport actual si no se especifica)
 * @returns {number} Altura en rem
 */
export const calculateSlotHeight = (durationMinutes, remPerMinute = null) => {
  const factor = remPerMinute || getRemPerMinute();
  const heightRem = durationMinutes * factor;

  // Aplicar límites min/max
  return Math.max(
    SCHEDULE_DISPLAY_CONFIG.MIN_SLOT_HEIGHT_REM,
    Math.min(heightRem, SCHEDULE_DISPLAY_CONFIG.MAX_SLOT_HEIGHT_REM)
  );
};

/**
 * Hook para obtener el factor de conversión reactivo.
 * Se actualiza cuando cambia el tamaño de la ventana.
 * 
 * Características:
 * - Detecta resize events con throttling (max 1 actualización cada 200ms)
 * - Limpia listeners automáticamente en unmount
 * - Retorna valor inicial correcto sin esperar resize
 * 
 * @returns {number} Factor rem por minuto apropiado para el viewport actual
 * 
 * @example
 * const MyComponent = () => {
 *   const remPerMinute = useRemPerMinute();
 *   const slotHeight = calculateSlotHeight(60, remPerMinute);
 *   return <div style={{ height: `${slotHeight}rem` }}>Slot de 60 mins</div>;
 * };
 */
export const useRemPerMinute = () => {
  // Solo importar React hooks si estamos en entorno de navegador
  if (typeof window === 'undefined') {
    return SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.tablet;
  }

  // Estado inicial: calcular según viewport actual
  const [remPerMinute, setRemPerMinute] = useState(() => getRemPerMinute());

  useEffect(() => {
    let timeoutId = null;
    let rafId = null;

    /**
     * Handler de resize con doble optimización:
     * 1. Throttling con setTimeout (max 1 ejecución cada 200ms)
     * 2. RequestAnimationFrame para sincronizar con repaint
     */
    const handleResize = () => {
      // Cancelar timeout pendiente si existe
      if (timeoutId) {
        clearTimeout(timeoutId);
      }

      // Throttle: esperar 200ms de inactividad
      timeoutId = setTimeout(() => {
        // Usar RAF para sincronizar con el siguiente frame
        rafId = requestAnimationFrame(() => {
          const newValue = getRemPerMinute();
          
          // Solo actualizar si el valor cambió (evita re-renders innecesarios)
          setRemPerMinute((prevValue) => {
            if (prevValue !== newValue) {
              console.debug(`[useRemPerMinute] Viewport cambió: ${prevValue} → ${newValue} rem/min`);
              return newValue;
            }
            return prevValue;
          });
        });
      }, 200);
    };

    // Agregar listener
    window.addEventListener('resize', handleResize, { passive: true });

    // Cleanup: remover listener y cancelar timers pendientes
    return () => {
      window.removeEventListener('resize', handleResize);
      if (timeoutId) {
        clearTimeout(timeoutId);
      }
      if (rafId) {
        cancelAnimationFrame(rafId);
      }
    };
  }, []); // Sin dependencias: setup una sola vez

  return remPerMinute;
};

/**
 * @deprecated Usar `useRemPerMinute()` en su lugar.
 * Mantenido para compatibilidad hacia atrás.
 */
export const useRemPerMinuteHook = useRemPerMinute;


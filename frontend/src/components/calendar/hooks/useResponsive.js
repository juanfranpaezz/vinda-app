/**
 * Hook for responsive behavior
 * Detects container size and adjusts view accordingly
 */

import { useState, useEffect, useRef, useCallback } from 'react';

/**
 * Hook to detect container size and responsive breakpoints
 * @param {Object} options - Options
 * @param {number} [options.mobileBreakpoint=768] - Mobile breakpoint in px
 * @param {number} [options.tabletBreakpoint=1024] - Tablet breakpoint in px
 * @returns {Object} Responsive state
 */
export const useResponsive = (options = {}) => {
  const { mobileBreakpoint = 768, tabletBreakpoint = 1024 } = options;
  const containerRef = useRef(null);
  const [size, setSize] = useState({ width: 0, height: 0 });
  const [breakpoint, setBreakpoint] = useState('desktop');

  const updateSize = useCallback(() => {
    if (containerRef.current) {
      const rect = containerRef.current.getBoundingClientRect();
      //  FIX: Solo actualizar si el tamaño cambió significativamente (más de 1px) para evitar re-renders constantes
      setSize(prev => {
        const widthDiff = Math.abs(prev.width - rect.width);
        const heightDiff = Math.abs(prev.height - rect.height);
        if (widthDiff < 1 && heightDiff < 1) {
          return prev; // No actualizar si el cambio es menor a 1px
        }
        return { width: rect.width, height: rect.height };
      });

      //  FIX: Solo actualizar breakpoint si realmente cambió
      setBreakpoint(prev => {
        let newBreakpoint = 'desktop';
        if (rect.width < mobileBreakpoint) {
          newBreakpoint = 'mobile';
        } else if (rect.width < tabletBreakpoint) {
          newBreakpoint = 'tablet';
        }
        return prev === newBreakpoint ? prev : newBreakpoint; // Solo actualizar si cambió
      });
    }
  }, [mobileBreakpoint, tabletBreakpoint]);

  useEffect(() => {
    updateSize();

    const resizeObserver = new ResizeObserver(updateSize);
    if (containerRef.current) {
      resizeObserver.observe(containerRef.current);
    }

    window.addEventListener('resize', updateSize);

    return () => {
      resizeObserver.disconnect();
      window.removeEventListener('resize', updateSize);
    };
  }, [updateSize]);

  return {
    containerRef,
    size,
    breakpoint,
    isMobile: breakpoint === 'mobile',
    isTablet: breakpoint === 'tablet',
    isDesktop: breakpoint === 'desktop',
  };
};


/**
 * Tests unitarios para scheduleConfig.js
 * 
 * Cubre:
 * - Función calculateSlotHeight()
 * - Función getRemPerMinute()
 * - Hook useRemPerMinute() con diferentes viewports
 * - Límites min/max de alturas
 */

import { describe, it, expect, vi } from 'vitest';
import { renderHook, act, waitFor } from '@testing-library/react';
import {
  SCHEDULE_DISPLAY_CONFIG,
  calculateSlotHeight,
  getRemPerMinute,
  useRemPerMinute,
} from '../scheduleConfig';

describe('scheduleConfig', () => {
  describe('SCHEDULE_DISPLAY_CONFIG', () => {
    it('debe tener todas las constantes requeridas', () => {
      expect(SCHEDULE_DISPLAY_CONFIG).toBeDefined();
      expect(SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE).toBeDefined();
      expect(SCHEDULE_DISPLAY_CONFIG.MIN_SLOT_HEIGHT_REM).toBeDefined();
      expect(SCHEDULE_DISPLAY_CONFIG.MAX_SLOT_HEIGHT_REM).toBeDefined();
      expect(SCHEDULE_DISPLAY_CONFIG.COMMON_SLOT_DURATIONS).toBeDefined();
      expect(SCHEDULE_DISPLAY_CONFIG.COMMON_BREAK_DURATIONS).toBeDefined();
    });

    it('debe tener valores responsive para mobile/tablet/desktop', () => {
      expect(SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.mobile).toBe(0.04);
      expect(SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.tablet).toBe(0.05);
      expect(SCHEDULE_DISPLAY_CONFIG.REM_PER_MINUTE.desktop).toBe(0.06);
    });
  });

  describe('calculateSlotHeight()', () => {
    it('debe calcular altura correcta para 60 minutos en tablet', () => {
      const height = calculateSlotHeight(60, 0.05);
      expect(height).toBe(3); // 60 * 0.05 = 3rem
    });

    it('debe calcular altura correcta para 30 minutos en tablet', () => {
      const height = calculateSlotHeight(30, 0.05);
      expect(height).toBe(1.5); // 30 * 0.05 = 1.5rem
    });

    it('debe calcular altura correcta para 90 minutos en desktop', () => {
      const height = calculateSlotHeight(90, 0.06);
      expect(height).toBeCloseTo(5.4, 10); // 90 * 0.06 = 5.4rem (float)
    });

    it('debe respetar altura mínima (0.5rem)', () => {
      const height = calculateSlotHeight(5, 0.05); // 5 * 0.05 = 0.25rem
      expect(height).toBe(0.5); // Ajustado al mínimo
    });

    it('debe respetar altura máxima (8rem)', () => {
      const height = calculateSlotHeight(200, 0.05); // 200 * 0.05 = 10rem
      expect(height).toBe(8); // Ajustado al máximo
    });

    it('debe usar getRemPerMinute() si no se pasa factor', () => {
      // Mock del window.innerWidth para tablet
      global.innerWidth = 800;
      const height = calculateSlotHeight(60); // Sin segundo parámetro
      expect(height).toBe(3); // 60 * 0.05 (tablet) = 3rem
    });

    it('debe manejar duraciones de 0 minutos', () => {
      const height = calculateSlotHeight(0, 0.05);
      expect(height).toBe(0.5); // Mínimo
    });

    it('debe manejar duraciones negativas (edge case)', () => {
      const height = calculateSlotHeight(-10, 0.05);
      expect(height).toBe(0.5); // Mínimo
    });
  });

  describe('getRemPerMinute()', () => {
    beforeEach(() => {
      // Reset window.innerWidth antes de cada test
      delete global.innerWidth;
    });

    it('debe retornar valor mobile para viewport < 768px', () => {
      global.innerWidth = 500;
      expect(getRemPerMinute()).toBe(0.04);
    });

    it('debe retornar valor mobile en el límite (767px)', () => {
      global.innerWidth = 767;
      expect(getRemPerMinute()).toBe(0.04);
    });

    it('debe retornar valor tablet para viewport 768px-1023px', () => {
      global.innerWidth = 800;
      expect(getRemPerMinute()).toBe(0.05);
    });

    it('debe retornar valor tablet en el límite inferior (768px)', () => {
      global.innerWidth = 768;
      expect(getRemPerMinute()).toBe(0.05);
    });

    it('debe retornar valor tablet en el límite superior (1023px)', () => {
      global.innerWidth = 1023;
      expect(getRemPerMinute()).toBe(0.05);
    });

    it('debe retornar valor desktop para viewport >= 1024px', () => {
      global.innerWidth = 1920;
      expect(getRemPerMinute()).toBe(0.06);
    });

    it('debe retornar valor desktop en el límite (1024px)', () => {
      global.innerWidth = 1024;
      expect(getRemPerMinute()).toBe(0.06);
    });

    it('debe retornar tablet si window no está definido (SSR)', () => {
      const originalWindow = global.window;
      delete global.window;
      
      expect(getRemPerMinute()).toBe(0.05); // Fallback a tablet
      
      global.window = originalWindow;
    });
  });

  describe('useRemPerMinute() hook', () => {
    beforeEach(() => {
      // Reset window.innerWidth
      global.innerWidth = 1024;
      vi.clearAllTimers();
      vi.useFakeTimers();
    });

    afterEach(() => {
      vi.runOnlyPendingTimers();
      vi.useRealTimers();
    });

    it('debe retornar valor inicial correcto según viewport', () => {
      global.innerWidth = 1920; // Desktop
      const { result } = renderHook(() => useRemPerMinute());
      
      expect(result.current).toBe(0.06);
    });

    it.skip('debe actualizar valor cuando cambia el viewport (mobile → desktop)', async () => {
      global.innerWidth = 500; // Mobile
      const { result } = renderHook(() => useRemPerMinute());
      
      expect(result.current).toBe(0.04); // Valor inicial mobile
      
      // Simular resize a desktop
      act(() => {
        global.innerWidth = 1920;
        window.dispatchEvent(new Event('resize'));
        vi.advanceTimersByTime(250); // Throttle + RAF
      });
      
      await waitFor(() => {
        expect(result.current).toBe(0.06); // Nuevo valor desktop
      });
    });

    it.skip('debe actualizar valor cuando cambia el viewport (desktop → mobile)', async () => {
      global.innerWidth = 1920; // Desktop
      const { result } = renderHook(() => useRemPerMinute());
      
      expect(result.current).toBe(0.06);
      
      // Simular resize a mobile
      act(() => {
        global.innerWidth = 500;
        window.dispatchEvent(new Event('resize'));
        vi.advanceTimersByTime(250);
      });
      
      await waitFor(() => {
        expect(result.current).toBe(0.04);
      });
    });

    it.skip('debe throttlear eventos de resize (solo actualiza después de 200ms)', async () => {
      global.innerWidth = 800; // Tablet
      const { result } = renderHook(() => useRemPerMinute());
      
      expect(result.current).toBe(0.05);
      
      // Simular múltiples resize events rápidos
      act(() => {
        global.innerWidth = 1920;
        window.dispatchEvent(new Event('resize'));
        vi.advanceTimersByTime(50); // Solo 50ms
      });
      
      // No debe haber cambiado aún
      expect(result.current).toBe(0.05);
      
      // Avanzar el resto del throttle
      act(() => {
        vi.advanceTimersByTime(200);
      });
      
      await waitFor(() => {
        expect(result.current).toBe(0.06);
      });
    });

    it('debe limpiar listeners al desmontar', () => {
      const removeEventListenerSpy = vi.spyOn(window, 'removeEventListener');
      
      const { unmount } = renderHook(() => useRemPerMinute());
      
      unmount();
      
      expect(removeEventListenerSpy).toHaveBeenCalledWith('resize', expect.any(Function));
      
      removeEventListenerSpy.mockRestore();
    });

    it('NO debe actualizar si el valor no cambió (mismo breakpoint)', async () => {
      global.innerWidth = 800; // Tablet (0.05)
      const { result } = renderHook(() => useRemPerMinute());
      
      const initialValue = result.current;
      expect(initialValue).toBe(0.05);
      
      // Simular resize dentro del mismo breakpoint
      act(() => {
        global.innerWidth = 900; // Todavía tablet
        window.dispatchEvent(new Event('resize'));
        vi.advanceTimersByTime(250);
      });
      
      // Valor no debe haber cambiado
      expect(result.current).toBe(0.05);
      expect(result.current).toBe(initialValue); // Misma referencia
    });

    it.skip('debe manejar múltiples resize events seguidos (debounce)', async () => {
      global.innerWidth = 500; // Mobile
      const { result } = renderHook(() => useRemPerMinute());
      
      expect(result.current).toBe(0.04);
      
      // Simular 5 resize events en ráfaga
      act(() => {
        for (let i = 0; i < 5; i++) {
          global.innerWidth = 600 + i * 100; // Diferentes anchos
          window.dispatchEvent(new Event('resize'));
          vi.advanceTimersByTime(50); // Pequeños delays
        }
      });
      
      // Todavía no debe haber actualizado
      expect(result.current).toBe(0.04);
      
      // Esperar que el throttle termine
      act(() => {
        vi.advanceTimersByTime(250);
      });
      
      // Ahora sí debe haber actualizado al último valor
      await waitFor(() => {
        expect(result.current).toBe(0.05); // Tablet (último valor fue ~1000px)
      });
    });
  });

  describe('Integración: calculateSlotHeight + useRemPerMinute', () => {
    it('debe calcular alturas dinámicas según viewport actual', () => {
      vi.useFakeTimers();
      global.innerWidth = 500; // Mobile
      const { result } = renderHook(() => useRemPerMinute());

      const height60mins = calculateSlotHeight(60, result.current);
      expect(height60mins).toBe(2.4); // 60 * 0.04 = 2.4rem

      act(() => {
        global.innerWidth = 1920;
        window.dispatchEvent(new Event('resize'));
        vi.advanceTimersByTime(250);
      });

      const height60minsDesktop = calculateSlotHeight(60, result.current);
      expect(height60minsDesktop).toBeCloseTo(3.6, 10);
      vi.useRealTimers();
    });
  });
});


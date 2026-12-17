# 📐 Schedule Config - Documentación Técnica

## 🎯 Propósito

Este módulo centraliza toda la configuración relacionada con la visualización de calendarios y horarios en VINDA. Garantiza:

- ✅ Escalado proporcional de duraciones → alturas
- ✅ Responsive design (mobile/tablet/desktop)
- ✅ Consistencia visual en todos los componentes
- ✅ Mantenibilidad (un solo lugar para ajustar valores)

---

## 📦 Exports

### `SCHEDULE_DISPLAY_CONFIG`

Objeto con todas las constantes configurables:

```javascript
{
  REM_PER_MINUTE: {
    mobile: 0.04,    // 60 mins = 2.4rem
    tablet: 0.05,    // 60 mins = 3rem
    desktop: 0.06,   // 60 mins = 3.6rem
  },
  MIN_SLOT_HEIGHT_REM: 0.5,
  MAX_SLOT_HEIGHT_REM: 8,
  COMMON_SLOT_DURATIONS: [15, 20, 30, 45, 60, 90, 120],
  COMMON_BREAK_DURATIONS: [5, 10, 15, 20, 30],
}
```

---

### `getRemPerMinute()` 

**Función pura** que retorna el factor de conversión según el viewport actual.

```javascript
function getRemPerMinute(): number
```

**Comportamiento:**
- `width < 768px` → `0.04` (mobile)
- `768px ≤ width < 1024px` → `0.05` (tablet)
- `width ≥ 1024px` → `0.06` (desktop)

**Ejemplo:**
```javascript
const remPerMinute = getRemPerMinute();
console.log(remPerMinute); // 0.05 en tablet
```

---

### `calculateSlotHeight(durationMinutes, remPerMinute?)` 

**Función pura** que calcula la altura en rem para una duración dada.

```javascript
function calculateSlotHeight(
  durationMinutes: number,
  remPerMinute?: number
): number
```

**Parámetros:**
- `durationMinutes`: Duración en minutos (ej: 60)
- `remPerMinute` (opcional): Factor de conversión. Si no se pasa, usa `getRemPerMinute()`

**Retorna:** Altura en rem, con límites min/max aplicados

**Ejemplo:**
```javascript
// Con factor explícito
const height = calculateSlotHeight(60, 0.05);
console.log(height); // 3 (60 * 0.05)

// Sin factor (usa viewport actual)
const height2 = calculateSlotHeight(60);
console.log(height2); // 3 en tablet, 2.4 en mobile, 3.6 en desktop

// Respeta límites
calculateSlotHeight(5, 0.05);   // 0.5 (mínimo)
calculateSlotHeight(200, 0.05); // 8 (máximo)
```

---

### `useRemPerMinute()` 🆕

**Hook de React** que retorna el factor de conversión responsive. Se actualiza automáticamente cuando cambia el viewport.

```javascript
function useRemPerMinute(): number
```

**Características:**
- ✅ Valor inicial correcto (sin esperar resize)
- ✅ Throttling de 200ms (performance optimizada)
- ✅ RequestAnimationFrame para sincronizar con repaint
- ✅ Cleanup automático de listeners
- ✅ Solo actualiza si el valor cambió (evita re-renders)

**Ejemplo básico:**
```javascript
import { useRemPerMinute, calculateSlotHeight } from '@/config/scheduleConfig';

const MyCalendar = () => {
  const remPerMinute = useRemPerMinute();
  
  // Altura se actualiza automáticamente al hacer resize
  const slotHeight = calculateSlotHeight(60, remPerMinute);
  
  return (
    <div style={{ height: `${slotHeight}rem` }}>
      Slot de 60 minutos
    </div>
  );
};
```

**Ejemplo avanzado (timeline):**
```javascript
const TimelineView = ({ scheduleBlocks }) => {
  const remPerMinute = useRemPerMinute();
  
  return (
    <div className="timeline">
      {scheduleBlocks.map(block => {
        const startMins = timeToMinutes(block.startTime);
        const durationMins = timeToMinutes(block.endTime) - startMins;
        
        const topPosition = calculateSlotHeight(startMins - minTime, remPerMinute);
        const height = calculateSlotHeight(durationMins, remPerMinute);
        
        return (
          <div
            key={block.id}
            style={{
              position: 'absolute',
              top: `${topPosition}rem`,
              height: `${height}rem`,
            }}
          >
            {block.title}
          </div>
        );
      })}
    </div>
  );
};
```

---

## 🚨 Reglas NO NEGOCIABLES

### ❌ NUNCA hardcodear valores de altura

```javascript
// ❌ MAL
<div style={{ height: '3rem' }}>Slot</div>

// ✅ BIEN
const height = calculateSlotHeight(60, remPerMinute);
<div style={{ height: `${height}rem` }}>Slot</div>
```

### ❌ NUNCA hardcodear remPerMinute

```javascript
// ❌ MAL
const REM_PER_MINUTE = 0.05;
const height = duration * REM_PER_MINUTE;

// ✅ BIEN
const remPerMinute = useRemPerMinute();
const height = calculateSlotHeight(duration, remPerMinute);
```

### ✅ SIEMPRE usar rem (no px)

```javascript
// ❌ MAL
<div style={{ height: '48px' }}>Slot</div>

// ✅ BIEN
<div style={{ height: `${calculateSlotHeight(60, remPerMinute)}rem` }}>Slot</div>
```

---

## 🧪 Testing

Los tests están en `__tests__/scheduleConfig.test.js` y cubren:

- ✅ Cálculo de alturas con diferentes duraciones
- ✅ Límites min/max
- ✅ Detección de viewport (mobile/tablet/desktop)
- ✅ Hook responsive con resize events
- ✅ Throttling y debouncing
- ✅ Cleanup de listeners

**Ejecutar tests:**
```bash
npm test scheduleConfig.test.js
```

---

## 📊 Performance

### Optimizaciones implementadas:

1. **Throttling (200ms):** Máximo 5 actualizaciones por segundo
2. **RequestAnimationFrame:** Sincronizado con repaint del navegador
3. **Memoización de valor:** Solo actualiza si el valor cambió
4. **Passive listeners:** No bloquea scroll

### Benchmarks estimados:

| Acción | Re-renders | Tiempo |
|--------|-----------|--------|
| Resize (1 evento) | 0-1 | < 1ms |
| Resize (10 eventos/seg) | 0-1 | < 1ms |
| Mount de componente | 1 | < 1ms |

---

## 🔄 Migración desde `useRemPerMinuteHook()`

El hook antiguo `useRemPerMinuteHook()` está **deprecated** pero sigue funcionando por compatibilidad.

**Antes:**
```javascript
import { useRemPerMinuteHook } from '@/config/scheduleConfig';

const remPerMinute = useRemPerMinuteHook(); // Siempre 0.05 (fijo)
```

**Después:**
```javascript
import { useRemPerMinute } from '@/config/scheduleConfig';

const remPerMinute = useRemPerMinute(); // Responsive!
```

---

## 🎨 CSS Variables (Complementario)

Aunque este módulo usa JavaScript, existe un archivo CSS con variables complementarias:

**`styles/scheduleDisplay.css`:**
```css
:root {
  --schedule-rem-per-minute: 0.06;
  --schedule-min-height: 0.5rem;
  --schedule-max-height: 8rem;
}

@media (max-width: 1024px) {
  :root {
    --schedule-rem-per-minute: 0.05;
  }
}

@media (max-width: 768px) {
  :root {
    --schedule-rem-per-minute: 0.04;
  }
}
```

**Uso:**
```css
.my-slot {
  /* Usar la variable CSS directamente */
  height: calc(var(--slot-duration-minutes) * var(--schedule-rem-per-minute));
}
```

---

## 📝 Changelog

### v2.0.0 (2024-12-30) - Responsive Hook
- ✅ Implementado `useRemPerMinute()` con resize listeners
- ✅ Throttling optimizado (200ms + RAF)
- ✅ Tests completos (20+ casos)
- ✅ Documentación exhaustiva
- ⚠️ Deprecated `useRemPerMinuteHook()` (usar `useRemPerMinute()`)

### v1.0.0 (2024-12-XX) - Initial Release
- ✅ `calculateSlotHeight()`
- ✅ `getRemPerMinute()`
- ✅ `SCHEDULE_DISPLAY_CONFIG`
- ✅ `useRemPerMinuteHook()` (placeholder)

---

## ❓ FAQ

### ¿Por qué rem y no px?

**Rem** escala según el `font-size` del root, permitiendo:
- Accesibilidad (usuarios pueden ajustar tamaño de fuente)
- Responsive sin media queries adicionales
- Consistencia en toda la app

### ¿Qué pasa si el usuario hace zoom?

El zoom del navegador afecta el `rem`, pero la **proporción** entre duraciones se mantiene. Un slot de 60 mins siempre será 2x más alto que uno de 30 mins.

### ¿Puedo cambiar los breakpoints?

Sí, edita `getRemPerMinute()` en `scheduleConfig.js`:

```javascript
export const getRemPerMinute = () => {
  const width = window.innerWidth;
  
  if (width < 600) return 0.03;      // Mobile pequeño
  if (width < 900) return 0.04;      // Tablet
  if (width < 1200) return 0.05;     // Desktop pequeño
  return 0.07;                        // Desktop grande
};
```

### ¿Funciona con SSR (Next.js)?

Sí, el hook detecta `window === undefined` y retorna el valor tablet como fallback seguro.

---

## 🤝 Contribuir

Si necesitas agregar nuevas duraciones comunes:

```javascript
// scheduleConfig.js
export const SCHEDULE_DISPLAY_CONFIG = {
  // ...
  COMMON_SLOT_DURATIONS: [15, 20, 30, 45, 60, 90, 120, 180], // + 180 mins
  COMMON_BREAK_DURATIONS: [5, 10, 15, 20, 30, 45],           // + 45 mins
};
```

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 2.0.0


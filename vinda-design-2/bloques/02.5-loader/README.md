# Bloque 2.5 — Logo Orbital · Estados de Carga

**Posición en el chasis:** entre Bloque 02 (Chasis) y Bloque 03 (Auth/Login).
Todos los bloques 04–10 heredan estos loaders sin necesidad de retrofitar.

---

## Los 3 tamaños y cuándo usar cada uno

### 1. Splash full-screen (112px)
**Archivo:** `loader-splash.html`

**Cuándo:** pantalla completa de carga de la app, wizard que llama a IA, transición entre secciones pesadas.

**Comportamiento:** flotación vertical suave (`translateY(-5px)`) `2.4s ease-in-out infinite`.
La pantalla está vacía — el logo es el único elemento visual. El glow puede ser más intenso (20px sky).

**Texto:** "Cargando VINDA…" en `text-muted` con `opacity:0.6` y `letter-spacing:0.06em`. No más texto.

### 2. Bloque de card (48px, con variantes 32px / 64px)
**Archivo:** `loader-block.html`

**Cuándo:** card que hace fetch async (`useEffect` + llamada a API). Reemplaza al blank screen de 1-3 segundos.

**Comportamiento:** flotación `2.4s ease-in-out` + glow pulsante sincronizado `2.4s ease-in-out`.
El sync es intencional: el logo "brilla más" en el punto más alto de la flotación.

**Tamaños:**
- 32px → cards pequeñas, datos secundarios
- 48px → card estándar (el canónico)
- 64px → paneles grandes, datos críticos (historial de pagos, calendario)

### 3. Botón inline (16px / 18px / 20px)
**Archivo:** `loader-button.html`

**Cuándo:** botón en estado `is-loading` (submit de formulario, action que espera respuesta del servidor).

**Comportamiento:** rotación orbital `1.8s linear infinite` del logo completo.
`linear` (no ease): la rotación debe ser constante para indicar "procesando activamente".

**Tamaños:**
- 16px → botones ghost, secundarios
- 18px → botones de formulario (submit)
- 20px → botones primarios (CTA)

---

## Parámetros CEO-locked

Estos valores NO se pueden cambiar sin aprobación CEO explícita.
Mapeados directamente del componente React canónico `VindaOrbitLoaderV3.jsx`.

| Parámetro | Valor | Por qué |
|-----------|-------|---------|
| `strokeV` | 36 | V elegante, no dominante. Con 56 (v1) aplastaba la órbita. |
| `strokeOrbit` | 8 | Ring fino. El dot hace el peso visual, no el ring. |
| `vAngle` | 60° | spread=311.8 → leftX=188.2, rightX=811.8 |
| `orbitYOffset` | -70 | cy efectivo=460. Órbita cruza la V en zona de apertura (3D correcto). |
| `outlineEnabled` | true | outline V=40, orbit=12. Separa capas en tema dark. |
| `dotRadius` | 12 | Visible a todos los tamaños, no se agranda con el logo. |
| `viewBox` | `-114 -114 1228 1228` | Calculado: padding=114 = max(strokeV,strokeOrbit) + outline*2 + dotRadius*2 + 50 |
| `clip y` | 460 | = cy (530 + orbitYOffset -70). Semicírculo inferior = efecto 3D. |

---

## Componente React de producción

En el frontend real (React 18), estos loaders se implementan con:

```jsx
import LoadingSpinner, { LoadingSpinnerBlock } from '@/components/ui/LoadingSpinner';
import VindaOrbitLoaderV3 from '@/components/VindaOrbitLoaderV3';
```

**Rutas:**
- `frontend/src/components/ui/LoadingSpinner.jsx` — wrapper que usa preset de BD
- `frontend/src/components/VindaOrbitLoaderV3.jsx` — componente core con animación JS (dot con depth real)
- `frontend/src/hooks/useVindaLoaderPreset.js` — hook que fetchea el preset "VINDA DEFINITIVO" de la API

**El componente React hace cosas que el HTML puro no puede:**
1. Animación del dot con depth real (detrás/adelante de la V según posición orbital)
2. `prefers-reduced-motion` respetado automáticamente
3. Preset configurable desde la BD sin redeployar

Los HTMLs de este bloque son la referencia visual del CEO y el punto de diseño. El comportamiento de prod está en el JSX.

---

## Animaciones — referencia técnica

```css
/* Flotación (splash + block) */
@keyframes vinda-float {
  0%, 100% { transform: translateY(0); }
  50%       { transform: translateY(-5px); }
}
/* Timing: 2.4s ease-in-out infinite */
/* Por qué 2.4s: sweet spot entre 2.2s (nervioso) y 2.6s (lento). */
/* Por qué ease-in-out: la deceleración en extremos se siente orgánica. */

/* Glow pulsante (block — sincronizado con float) */
@keyframes vinda-glow-pulse {
  0%, 100% { filter: drop-shadow(0 0 10px rgba(14, 165, 233, 0.35)); }
  50%       { filter: drop-shadow(0 0 20px rgba(14, 165, 233, 0.60)); }
}
/* Timing: 2.4s ease-in-out infinite (mismo timing que float = sync) */

/* Rotación orbital (botón) */
@keyframes vinda-orbit-spin {
  0%   { transform: rotate(0deg); }
  100% { transform: rotate(360deg); }
}
/* Timing: 1.8s linear infinite */
/* Por qué 1.8s: suficientemente rápido para "procesando", sin ser frenético. */
/* Por qué linear: rotación constante = procesando activamente. */
/* Por qué NO ease: aceleración/deceleración en rotación circular se siente mecánica. */
```

---

## Snippet SVG reutilizable

Ver `../../anexos/logo-orbital.svg.html` — snippet con las 4 variantes de clase CSS
(`.vinda-orbit--static`, `--splash`, `--block`, `--btn`) y los 3 tipos de uso
(auth card 56px, public header 30px, sidebar inline 24px).

**Regla:** cada `clipPath` id debe ser único por página.
Convención: `clipFront` + contexto. Ej: `clipFrontLogin`, `clipFrontSidebar`, `clipFrontBlock1`.

---

## Qué estaba "mal en forma" en el SVG v1

CEO feedback 2026-05-15: "el logo de vinda está mal diseñado en forma".

Los 5 problemas identificados comparando el SVG del escritorio contra el JSX canónico:

1. `strokeV=56` → V gruesa/pesada que aplastaba el anillo orbital
2. `strokeOrbit=36` → anillo igual de grueso que la V; sin distinción de capas
3. `orbitYOffset=0` → órbita cortaba la V en el torso medio (cruce torpe)
4. `vAngle≈57°` → apertura ligeramente estrecha
5. Sin outline, sin dot → pérdida de dimensionalidad 3D

El SVG v2 corrige los 5. Canónico del JSX `VindaOrbitLoaderV3.jsx`.

---

*Bloque 2.5 — creado 2026-05-15 — @code agent.*
*CEO-locked: parámetros del componente React. No modificar sin aprobación CEO.*

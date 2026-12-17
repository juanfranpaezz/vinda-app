# VINDA Design 2 — Sistema de Diseño Paralelo

**Creado:** 2026-05-15
**Razón de existencia:** `vinda-design/` (primera iteración) usó tokens empobrecidos, no linkeo los CSS originales del escritorio literal, y falló en reproducir los elementos visuales críticos (logo orbital, bg-illum, inner-highlight). Este directorio arranca desde cero con la base CORRECTA.

---

## Estructura

```
vinda-design-2/
├── README.md                           ← este archivo
├── anexos/
│   ├── tokens.css                      ← COPIA LITERAL de VINDA DESIGN/tokens.css (sin modificar)
│   ├── auth.css                        ← COPIA LITERAL de VINDA DESIGN/auth.css
│   ├── public-header.css               ← COPIA LITERAL de VINDA DESIGN/public-header.css
│   └── logo-orbital.svg.html           ← Snippet HTML reutilizable del SVG orbital
└── bloques/
    └── 01-fundamentos/
        ├── design-system.html          ← Showcase exhaustivo del design system
        └── hello-world.html            ← Demostración funcional con chasis real
```

---

## Régimen de trabajo — agentes Sonnet

Todos los agentes que dibujen en este directorio siguen las reglas:

1. **CERO valores hardcoded en componentes.** Si en tu diff aparece `#xxxxxx` literal fuera de un SVG `fill` → violation.
2. **`body::before` con `--bg-illum` SIEMPRE.** Sin esto el dark es plano.
3. **Logo orbital SVG REAL.** El `<svg viewBox="-134 -134 1268 1268">` con V + elipse + clip arco frontal. No `brand-mark::after` como sustituto.
4. **`--inner-highlight` en TODAS las cards y controles.** El reflejo de luz superior es lo que da vida al sistema.
5. **`backdrop-filter: blur(24px) saturate(140%)` en modales y auth.** El glassmorphism es intencional.
6. **LINKEAR `../../anexos/tokens.css`** en cada HTML. No copiar vars inline.
7. **Inter 13px base**, escala compacta Notion/Linear. No 16px base.
8. **Scope de escritura: SOLO dentro de vinda-design-2/.** El resto del repo es read-only.

---

## ¿Qué estaba mal en vinda-design/ (primera iteración)?

| Problema | vinda-design/ (mal) | vinda-design-2/ (correcto) |
|----------|---------------------|---------------------------|
| Tokens | `tokens-vinda.css` — renombrado, subset empobrecido, sin gold vars, sin bg-illum | `tokens.css` — copia literal del escritorio, todos los tokens |
| Logo | Placeholder `brand-mark::after` (dot champagne sin V) o borde punteado | SVG orbital `<svg viewBox="-134 -134 1268 1268">` extraído literal del login.html |
| Fondo | `background: var(--color-bg)` plano — sin `body::before` | `body::before` con `var(--bg-illum)` + `body::after` viñeta |
| Inner highlight | Ausente en varias cards | `--inner-highlight` en TODOS los controles y cards |
| Glassmorphism | Cards con fondo sólido `--color-bg-card` | `backdrop-filter: blur(24px) saturate(140%)` en modales/auth |
| Gold vars | `--gold-dark/mid/light/deep/glow-rgb` ausentes | Declaradas explícitamente en tokens.css |

---

## Relación con vinda-design/ (primera iteración)

`vinda-design/` **no se elimina** — queda como referencia comparativa de qué NO hacer. Este directorio es el trabajo forward.

---

*Sentinel: VINDA_DESIGN_2_README_2026_05_15_FUNDAMENTOS_BLOQUE_01*

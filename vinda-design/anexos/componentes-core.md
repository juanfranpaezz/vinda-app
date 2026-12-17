# Componentes core de VINDA — nomenclatura para el externo

**Propósito:** este anexo lista los componentes UI que YA EXISTEN en VINDA (`frontend/src/components/ui/` y `frontend/src/components/`). Cuando el externo dibuje pantallas, debe **respetar estos componentes y sus nombres** en lugar de inventar variantes duplicadas. Cada componente del externo usa la clase CSS sugerida (`.vinda-*`) para que la traducción a React sea casi literal.

**Regla de oro para el externo:** antes de crear un nuevo botón / modal / input / loader / etc., chequear esta lista. Si existe → usar la clase `.vinda-*`. Si no existe → crear, marcarlo en el comentario `<!-- ENTREGA -->` final del HTML.

---

## 1. Componentes UI base (`frontend/src/components/ui/`)

### `Button.jsx` → clase `.vinda-btn`

Variantes:
- `.vinda-btn--primary` — gradient sky→navy, color marca
- `.vinda-btn--secondary` — borde con texto, sin fondo
- `.vinda-btn--ghost` — solo texto, sin borde
- `.vinda-btn--danger` — rojo, acciones destructivas
- `.vinda-btn--sm` — tamaño pequeño
- `.vinda-btn--md` — tamaño default
- `.vinda-btn--lg` — tamaño grande (hero)

Estados: hover (más claro), active (feedback visual), disabled (opacity 0.5 + cursor not-allowed).

Iconografía: Lucide opcional al inicio del botón.

### `LoadingButton.jsx` → clase `.vinda-btn--loading`

Modificador de Button que muestra spinner inline + texto "Cargando..." cuando `disabled`. Usar para submit en formularios async.

### `Card.jsx` → clase `.vinda-card`

Contenedor genérico con `var(--shadow-md)`, `var(--radius-lg)`, padding interno, fondo `var(--color-surface)`. Sub-elementos: `.vinda-card__header`, `.vinda-card__body`, `.vinda-card__footer`.

### `Modal.jsx` → clase `.vinda-modal`

Backdrop + container modal. Sub-elementos: `.vinda-modal__header` (con título + close button), `.vinda-modal__body`, `.vinda-modal__footer` (botones acción). Trap focus + ESC cierra + click backdrop cierra.

### `ConfirmDialog.jsx` → clase `.vinda-confirm`

Modal especializado para confirmar acciones destructivas. Body con icono warning + título + descripción + 2 botones (Cancelar secundario + Confirmar danger). Recibe props `title`, `message`, `confirmLabel`, `cancelLabel`, `onConfirm`.

### `Input.jsx` → clase `.vinda-input`

Input genérico con label encima + helper text debajo + error state (borde rojo + mensaje en `.vinda-input__error`). Modificadores: `.vinda-input--success`, `.vinda-input--error`, `.vinda-input--disabled`. Tipos: text, email, password, tel, url, number.

### `Select.jsx` → clase `.vinda-select`

Select dropdown nativo HTML estilizado. Para selects con BÚSQUEDA usar el patrón A02Select (ver §3 abajo).

### `Skeleton.jsx` → clase `.vinda-skeleton`

Loader shimmer animado. Variantes:
- `.vinda-skeleton--text` — línea de texto
- `.vinda-skeleton--avatar` — círculo (alias `SkeletonAvatar`)
- `.vinda-skeleton--card` — tarjeta completa (alias `SkeletonCard`)
- `.vinda-skeleton--image` — placeholder rectangular

### `LoadingSpinner.jsx` → componente reservado `VindaOrbitLoaderV3` (NO inventar spinner nuevo)

**ATENCIÓN — componente de identidad de marca, NO genérico.** VINDA YA TIENE un loader propio: **el logo de VINDA con un orbital animado alrededor + efecto de flotación vertical sutil**. Es marca. NO es reemplazable por un spinner circular genérico tipo Material o Bootstrap.

**Para el externo (Claude Design): NO dibujar un spinner circular nuevo.** Cuando una pantalla necesite mostrar loading:
- Dejar un placeholder visible con texto `[VindaOrbitLoaderV3 — logo orbital + flotación]` centrado y del tamaño aproximado que correspondería al spinner (chico para inline, grande para full-screen).
- NO crear `.vinda-spinner` ni variantes circulares.
- El componente real ya existe en el frontend (`frontend/src/components/ui/LoadingSpinner.jsx`) y se integra al traducir el HTML del externo a React.

Categorías de tamaño del VindaOrbitLoaderV3 (para que el placeholder ocupe el espacio correcto):
- **Inline** (dentro de botón, input, card pequeña): tamaño chico
- **Bloque** (centro de página, post-fetch async): tamaño mediano
- **Full-screen** (login, splash): tamaño grande con texto descriptivo abajo opcional

Anti-pattern explícito: cualquier spinner circular tipo "ring" o "dots" o "pulse" SIN el logo VINDA es decisión estética nueva que NO está autorizada. Es marca cerrada.

### `ErrorMessage.jsx` → clase `.vinda-error`

Bloque user-friendly con ícono error + mensaje + botón retry opcional. Props: `message`, `onRetry`. Mensaje en criollo (ej: "No pudimos cargar los turnos. Intentá de nuevo.").

### `EmptyState.jsx` → clase `.vinda-empty-state`

Estado vacío con ícono o ilustración + título + descripción + CTA opcional. Props: `icon`, `title`, `description`, `actionLabel`, `onAction`. Copy en criollo (ej: "No hay turnos todavía. Cuando un cliente reserve, aparecerá acá").

### `Toast.jsx` + `ToastContainer.jsx` → clase `.vinda-toast`

Notificaciones flotantes. Tipos:
- `.vinda-toast--success` (verde)
- `.vinda-toast--error` (rojo)
- `.vinda-toast--info` (azul)
- `.vinda-toast--warning` (amarillo)

Auto-dismiss configurable. z-index: usa `var(--z-toast)` del design system (NO hardcodear valor numérico). Posicionamiento y duración exacta son decisión del externo.

### `OptimizedImage.jsx` → clase `.vinda-img`

Imagen con lazy loading + skeleton mientras carga + fallback si falla. Para avatares y fotos de profesionales. Soporta `alt`, `aspectRatio`, `fallbackText` (iniciales).

### `FavoriteStar.jsx` → clase `.vinda-favorite`

Estrella favorito click-toggle. Estado on/off. Color dorado on, gris off.

### `VirtualSessionBadge.jsx` → clase `.vinda-badge--virtual`

**Nota:** en el código real existe como `VirtualSessionCard` (no solo badge). Tiene **2 estados**:

- **Estado con URL presente:** muestra badge azul "Sala Virtual" + botón "Unirse a la sesión" que abre el meetingUrl en nueva pestaña. Ícono Lucide `video`.
- **Estado sin URL (url ausente / pendiente):** muestra badge gris o estado "Link pendiente" — el owner aún no configuró el link de la sala.

Comportamiento adicional: si el usuario intenta copiar el link y el portapapeles falla, muestra toast de fallback con el link visible.

Usado en: cards de sucursales virtuales, tarjetas de turnos, confirmación de reserva.

### `WhatsAppShareButton.jsx` → clase `.vinda-share--wa`

Botón compartir por WhatsApp. Verde marca WA + ícono. Click abre `wa.me/?text=...` con copy templizado.

**IDENTIDAD DE MARCA — Color bloqueado:** el verde de WhatsApp es **exactamente `#25D366`** — color oficial de marca de WhatsApp licenciado. **NO modificar bajo ningún concepto.** El externo usa ese hex literal o el placeholder `[WhatsApp green — #25D366]` sin variación. Cambiar la tonalidad o usar un verde genérico viola la guía de marca de WhatsApp.

---

## 2. Componentes feature (`frontend/src/components/`, no ui/)

Estos NO son del design system base pero son piezas reutilizables que el externo va a necesitar referenciar:

### `Navbar.jsx` → clase `.vinda-navbar`

Header global del producto (el que definimos en el audit: logo + nombre VINDA + "Nuevo turno" + íconos perfil/notificaciones/chats).

**IDENTIDAD DE MARCA — VindaOrbitLoaderV3 en navbar:** el Navbar contiene el logo de VINDA implementado con VindaOrbitLoaderV3 con parámetros CEO-locked (preset "VINDA LOGO"): `size=40, strokeV=36, vAngle=60, orbitYOffset=-70, outlineEnabled=true`. **El externo NO debe dibujar el logo** — en la posición del logo del header debe dejar el placeholder: `[VindaOrbitLoaderV3 — preset VINDA LOGO, 40px]`. Los parámetros están fijados por CEO y no son diseñables por el externo.

**ThemeSlider ya existe DENTRO del Navbar:** el toggle dark/light (sun/moon icon, Lucide) ya está integrado como parte del Navbar (no es un componente independiente a crear). El externo puede estilizar el elemento dentro del Navbar pero **NO diseñar un componente ThemeSlider independiente** — ver §7 abajo donde ThemeSlider ha sido eliminado de la lista de componentes nuevos.

### `Footer.jsx` → clase `.vinda-footer`

Footer público con links Privacy/Terms/Cookies (placeholders) + datos fiscales + redes.

**DATOS FISCALES — PLACEHOLDER OBLIGATORIO:** el externo NO inventa CUIT, razón social ni domicilio. Usar los del `guion-ficticio.md` (datos ficticios con checksum erróneo intencionalmente). En el footer del HTML, los datos van con las etiquetas literales del guión: `[CUIT: 30-71456789-3] [Razón social: Espacio Mente Plena DEMO S.A.S.] [Domicilio: Av. Santa Fe 9999, 5° Piso, CABA]`. Al integrar a vinda.app real, @code reemplaza por los datos reales del CEO.

### `NotificationBell.jsx` → clase `.vinda-notification-bell`

Campanita con badge contador rojo + dropdown panel al click. Lista de notificaciones (`appointment_confirmed`, `payment_received`, `chat_message`, `plan_reminder`, `invitation_accepted`, etc.).

### `CompanyCard.jsx` → clase `.vinda-card--company`

Tarjeta de empresa para listado público (búsqueda pública). Logo + nombre + rubro + ubicación + rating + botón "Reservar".

### `ProfessionalCard.jsx` → clase `.vinda-card--professional`

Tarjeta de profesional individual. Avatar + nombre + verified badge + tagline + rating + botón "Reservar".

### `AppointmentFormModal.jsx` → clase `.vinda-modal--appointment`

Modal para crear/editar turnos. Selectors de servicio + profesional + horario + cliente + notas.

### `ChatSystem.jsx` → clase `.vinda-chat`

Sistema de chat completo: lista de conversaciones a la izquierda + ventana de mensajes a la derecha. Scoped por sucursal (cliente↔sucursal, no empresa).

---

## 3. Patrón A02Select (selectores con búsqueda)

**Patrón obligatorio para selectores multi-opción con búsqueda inline EXCEPTO horarios.**

Aplica a: servicio, profesional, sucursal, familiar (4 casos cerrados).

Estructura:
```html
<div class="vinda-a02select">
  <label class="vinda-a02select__label">Servicio *</label>
  <div class="vinda-a02select__field">
    <input type="text" class="vinda-a02select__search" placeholder="Buscar servicio...">
    <svg class="vinda-a02select__icon"><!-- Lucide chevron-down --></svg>
  </div>
  <div class="vinda-a02select__dropdown" role="listbox">
    <button class="vinda-a02select__option" role="option">
      <span class="vinda-a02select__option-label">Sesión individual</span>
      <span class="vinda-a02select__option-meta">50 min · $35.000</span>
    </button>
    <!-- ... más opciones -->
  </div>
</div>
```

Comportamiento:
- Al escribir filtra opciones por nombre
- Click sobre opción → selecciona + cierra dropdown
- Tab/Esc cierra
- Si no hay matches: empty state "Sin resultados" + ícono

**NO usar A02Select para horarios.** Horarios mantienen el patrón actual: agenda visual + slot card (otro componente, no A02Select).

---

## 4. Iconografía

Lucide React (`lucide-react` package en VINDA). El externo usa Lucide CDN (mismo set, traduce 1:1). El externo elige los íconos concretos para cada caso — la lista a continuación es orientativa de casos de uso, no prescriptiva del ícono exacto:

Casos de uso esperados: crear/agregar, editar, eliminar, más acciones (kebab), buscar, filtrar, notificaciones, chat, perfil, configuración, cerrar sesión, sala virtual, sala física, calendario, reloj, estado confirmado, estado cancelado, estado pendiente, pago, estrella favorito, verificado.

El externo tiene autonomía para elegir el ícono Lucide más apropiado para cada caso en su entrega. Si inventa una convención nueva (ej: usa `zap` para algo urgente), la documenta en el `<!-- ENTREGA -->`.

---

## 5. Tipografía

Inter Variable (Google Fonts CDN OK para el externo).

Escala **real** de `tokens.css` (valores verificados contra `frontend/src/styles/tokens.css` 2026-05-15):
- `--text-xs: 0.75rem` (12px)
- `--text-sm: 0.875rem` (14px)
- `--text-base: 1rem` (16px — mínimo body, evita zoom iOS)
- `--text-lg: 1.125rem` (18px)
- `--text-xl: 1.25rem` (20px)
- `--text-2xl: 1.5rem` (24px)
- `--text-3xl: 1.875rem` (30px)

**Nota:** `--text-md` NO existe en tokens.css. El externo usa `--text-base` (1rem) como equivalente de "tamaño base". El externo asigna la escala jerárquica libremente según su criterio visual (no hay mapeo forzado "3xl = heading 1").

Pesos: 400 (regular), 500 (medium), 600 (semibold), 700 (bold).

Letter-spacing del logo VINDA: `0.06em` + uppercase + efecto shimmer en hover (gradient text con animación).

---

## 6. Qué NO hacer (anti-patterns)

- **NO crear `OrbitSpinner` o `LoadingDot` u otros loaders custom** → ya hay `LoadingSpinner` con variantes (VindaOrbitLoaderV3). El logo orbital es identidad de marca cerrada.
- **NO crear `RoundedCard` o `Tile`** → ya hay `Card` con clases modificadoras.
- **NO crear `DropdownButton` custom** → ya hay patrón Modal o ConfirmDialog para acciones, kebab dropdown para más acciones inline.
- **NO usar fuentes externas distintas a Inter** (excepción: `--font-mono` para code blocks que ya está definido como SF Mono/Monaco/Consolas).
- **NO inventar colores fuera de la paleta navy + sky + gold-rating + status (success/warning/error).** Si se necesita un color nuevo, registrarlo en el comentario `<!-- ENTREGA -->` para review del CEO.
- **NO crear `ThemeSlider` como componente independiente** → el toggle dark/light (sun/moon) ya existe dentro del Navbar.

**Excepción documentada — tokens gold para rating:**
Los tokens `--gold-dark`, `--gold-mid`, `--gold-light`, `--gold-deep` (ver `guion-ficticio.md` §9) están fuera de `tokens.css` actual pero son APROBADOS para uso en el externo (para el rating dorado en muros). El externo los puede usar para la clase `.muro-tagline-rating`. Cuando integremos a vinda.app, se suman a `tokens.css`.

---

## 7. Componentes que el externo va a necesitar crear (no existen en VINDA actual)

Estos NO están en VINDA y el externo los va a diseñar como NUEVOS. Cuando los entregue, los integramos al `tokens.css` + nuevo componente React:

- **MuroHero** — hero del muro empresa/profesional con avatar grande + verified badge + stats pills (ver `referencia-muro-profesional.html`)
- **MuroTabs** — tabs scrollables sticky bajo topbar (Información/Servicios/Reseñas/Disponibilidad)
- **StatPill** — pills horizontales pequeñas con número + label (ej. "1.847 turnos atendidos")
- **TopbarFlow** — segunda banda debajo del header con toggle PERSONAL/MI NEGOCIO + breadcrumb del flujo actual
- **OnboardingWizardStep** — wizard de **5 pasos** con progress bar arriba: WelcomeStep (nombre negocio) → CapacityStep (capacidad: sucursales/salas/profesionales) → PlanResultStep (plan deducido) → CardOptionalStep (tarjeta MP opcional) → SuccessStep. NO incluir paso "Datos fiscales" ni "Servicios" — esos NO son pasos del wizard real en V1.0.
- **MultiCurrencyDisplay** — visualizador de precio con ARS + USD juntos. Formato ilustrativo: "$35.000 ARS / $35 USD". **Nota:** el formato final lo define el CEO — el externo dibuja con ese formato de ejemplo pero agrega en el bloque `<!-- ENTREGA -->` la nota: "formato de precio multi-currency: confirmar con CEO antes de integrar".

**Componentes eliminados de esta lista:**
- ~~ThemeSlider~~ → ya existe DENTRO del Navbar (sun/moon toggle Lucide). NO crear componente independiente.

Cuando el externo entregue estos componentes, agregar al design system en `frontend/src/components/ui/` con la misma convención `.vinda-*`.

---

*Sentinel: COMPONENTES_CORE_VINDA_2026_05_14_INIT*

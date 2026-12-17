# VINDA DESIGN — Frontend paralelo (versión visual, sin backend)

**Estado:** en construcción (CEO 2026-05-15).
**Owner:** CEO (Francisco Paez) + orchestrator + subagentes Sonnet siguiendo protocolos VINDA.

---

## ¿Qué es esta carpeta?

Es la **versión visual paralela** del frontend de VINDA. Se construye **independiente del `frontend/` activo** (que es vinda.app). Cuando esté al 100% terminada y aprobada por el CEO, se integra al `frontend/` real en una fase posterior con todos los gates de validación.

**Reglas duras de esta carpeta:**
- HTML + CSS + JavaScript **standalone**. Sin React reactivo. Sin imports de paquetes npm.
- **SIN conexión al backend**. Sin fetch a APIs. Sin WebSockets. Los datos son ficticios estáticos (del `anexos/guion-ficticio.md`).
- Cada bloque se entrega como archivos HTML autosuficientes que abren en cualquier navegador con doble-click.
- Sin build pipeline. Sin compile. Sin npm install.

**Por qué standalone**: el objetivo es la estética/UX visual. La conexión backend la hago yo (orchestrator + @code) cuando integremos a vinda.app real.

---

## Cambio de approach (CEO 2026-05-15)

Originalmente este frontend paralelo lo iba a dibujar **Claude Design** (chat web claude.ai con artifacts ricos). Después de auditar el plan con 12 agentes adversariales se descubrieron 135+ hallazgos en el plan que armó el orchestrator. CEO se quedó sin tokens semanales de Claude Design por un error del orchestrator. **Decisión nueva**: lo dibujan **subagentes Sonnet del orchestrator** siguiendo a rajatabla los protocolos VINDA (CLAUDE.md, MI-1..MI-6, agent-brief-format, IAPI REC, visual-complete-impl, mistakes/INDEX, todas las memorias).

NO se usa Claude Design ni claude.ai genérico. Todo el trabajo visual se hace acá con subagentes míos.

---

## Estructura de carpetas

```
vinda-design/
├── README.md                          # este archivo
├── PLAN_MAESTRO_DESIGN.md             # plan corregido post-auditoría 12 agentes adversariales
├── META_ANALISIS_AUDITORIAS_12_2026-05-15.md  # resumen de los 12 audits
├── anexos/                            # spec/inputs para los subagentes
│   ├── tokens-vinda.css               # copia íntegra de frontend/src/styles/tokens.css
│   ├── componentes-core.md            # listado de componentes UI existentes + identidad de marca
│   ├── guion-ficticio.md              # datos ficticios congruentes para mocks
│   ├── flujos-criticos.md             # flujos load-bearing V1.0
│   └── referencia-muro-profesional.html  # referencia visual previa (base para muros)
├── prompts/                           # legacy (vacío) — antes era para prompts al externo
└── bloques/                           # OUTPUT — acá los subagentes dejan los HTMLs
    ├── 01-fundamentos/
    │   ├── design-system.html         # showcase de tokens + componentes con sus estados
    │   └── hello-world.html           # pantalla "hola mundo" usando el design system
    ├── 02-chasis/
    ├── 03-paginas-publicas/
    ├── 04-auth-onboarding/
    ├── 05-panel-dueno/
    ├── 06-pagos/
    ├── 07-panel-cliente/
    ├── 08-panel-profesional/
    ├── 09-comunicacion/
    └── 10-auxiliares/
```

---

## Régimen de trabajo para subagentes

Cuando se dispatcha un subagente para un bloque:

1. **Carga obligatoria de protocolos VINDA** (auto-loaded al iniciar):
   - `CLAUDE.md` (raíz del repo)
   - `.claude/rules/meta-invariants.md` (MI-1..MI-6)
   - `.claude/rules/agent-brief-format.md`
   - `.claude/rules/iapi-rec.md`
   - `.claude/rules/visual-complete-impl.md`
   - `.claude/rules/mistakes/INDEX.md`
   - Todas las memorias activas

2. **Inputs obligatorios a leer ANTES de dibujar**:
   - `vinda-design/PLAN_MAESTRO_DESIGN.md`
   - `vinda-design/anexos/tokens-vinda.css`
   - `vinda-design/anexos/componentes-core.md`
   - `vinda-design/anexos/guion-ficticio.md`
   - `vinda-design/anexos/flujos-criticos.md`
   - `vinda-design/anexos/referencia-muro-profesional.html` (cuando dibuje muros)

3. **Reglas de dibujo (no negociables)**:
   - HTML + CSS + JS standalone. **Cero React. Cero fetch. Cero npm.**
   - Tokens VINDA: pegar el contenido de `tokens-vinda.css` al inicio de cada HTML (o linkearlo con `<link rel="stylesheet" href="../../anexos/tokens-vinda.css">`).
   - Identidad de marca: componentes como `VindaOrbitLoaderV3`, logo Navbar CEO-locked, datos fiscales reales, color WhatsApp `#25D366` → **NO inventar**, usar placeholder textual `[NombreComponente — descripción visual]`.
   - Datos ficticios: usar SOLO los del `guion-ficticio.md` (Espacio Mente Plena DEMO S.A.S., Sofía Robles, Diego Ruiz, etc.).
   - UX-LOCKs reales del código respetados (tagline landing, CTA "Registrate gratis", stats no-numéricas).
   - Mobile postponed TOTAL — desktop-first, no romper en 375px pero sin optimizar mobile.
   - Dark mode default activo (`<html data-theme="dark">`).
   - Tipografía Inter Variable (Google Fonts CDN OK).
   - Iconografía Lucide (CDN OK).

4. **Régimen IAPI REC obligatorio**: Investigación → Análisis → Planificación → Implementación → Revisión adversarial → Evaluación honesta → Corrección. Si encuentra ambigüedad arquitectónica que no puede resolver con buena fe + lectura → **FRENA y escala al orchestrator antes de dibujar**.

5. **Output por bloque**:
   - HTMLs del bloque en `vinda-design/bloques/NN-nombre-bloque/`
   - Comentario `<!-- ENTREGA -->` al final de cada HTML con: decisiones estéticas tomadas, datos ficticios usados, asunciones, componentes nuevos creados.
   - Reporte IAPI REC al orchestrator con cada fase explícita.

---

## Orden de bloques (votado por CEO post-meta-análisis)

`1 → 2 → 4 → 3 → 5 → 6 → 7 → 8 → 9 → 10`

1. **Fundamentos**: design system showcase + hello world.
2. **Chasis general**: header global + topbar fija + sidebar especializada por modo.
3. **Páginas públicas**: landing + muros (empresa + profesional independiente) + búsqueda pública + flujo reserva end-to-end.
4. **Auth & Onboarding**: register (consumer-only) + login + verificación email + recupero + wizard 5 pasos + OnboardingAI.
5. **Panel dueño**: dashboard + Mi equipo + Servicios + Sucursales + Clientes + Configuración empresa.
6. **Pagos**: Cobros/Caja + Billing + Conexión MP + PayPal + selector medio pago + multi-currency.
7. **Panel cliente**: dashboard + Mis turnos + Mi perfil + Mis pagos + Calificar turno.
8. **Panel profesional**: dashboard + Mis turnos asignados + Mi perfil profesional editable + Disponibilidad.
9. **Comunicación**: Chats cliente↔sucursal + Notificaciones + Sesiones virtuales.
10. **Auxiliares**: 404 + páginas de error + footer + placeholders Privacy/Terms/Cookies.

---

## Cross-references

- `.claude/rules/external-design-handoff.md` — protocolo HTML→React (cuando se integre).
- `.planning/STATE.md` — bitácora del proyecto.
- `frontend/src/styles/tokens.css` — tokens canónicos (los del anexo deben ser copia exacta).
- `frontend/src/components/ui/` — componentes activos existentes (referencia para identidad de marca).

---

*Sentinel: VINDA_DESIGN_README_2026_05_15_INIT*

# Plan Maestro — Frontend Paralelo Claude Design (VINDA V1.0)

**Estado:** en construcción (CEO 2026-05-14 noche, post audit unificado).
**Owner:** orchestrator + CEO (Francisco Paez).
**Externo:** Claude Design en chat web claude.ai (Opus 4.7), sin contexto del repo, todo lo que necesite saber se le pega en el chat.

**Naturaleza del documento:** este archivo es **interno** (referencia mía + del CEO para coordinar las entregas al externo). NO se pega tal cual al externo. Los archivos en `prompts/` son los que se copy-pastean al chat web del externo, uno por bloque, conforme avancemos.

---

## 1. Contexto general de VINDA

VINDA es un SaaS B2B de agendamiento de turnos para profesionales y empresas (psicólogos, peluquerías, estudios estéticos, salud, deportes, consultoría).

**V1.0 alpha-Laura:** primera cliente real es **Laura, psicóloga internacional** (50K seguidores Instagram, sesiones virtuales en español/inglés/portugués, cobros multi-currency ARS+USD, PayPal obligatorio). Laura NO es profesional independiente — usa la arquitectura empresa-con-profesional (crea empresa "Consultorio Laura García" + se auto-promociona como profesional dentro de su propia empresa).

**Stack técnico** (el externo no toca código, solo HTML+CSS para visualizar):
- React 18 + Vite 5 + Tailwind 4
- Tipografía: Inter Variable
- Iconografía: lucide-react (el externo puede usar Lucide CDN, traduce 1:1)
- Tema: `data-theme="dark|light"` (infraestructura ya existe en VINDA actual — **dark mode es el default activo**. El slider dark/light ya está integrado en el Navbar; dark mode no es "futuro", ya está activo.)
- Multi-tenant filtrado por `companyId`
- Backend Spring Boot 3.4 + MySQL 8 (no es problema del externo, pero los DTOs reflejan dominio)

**Roles de usuario**:
- **Usuario base** — todos los usuarios registrados (AccountRole.USER sin UserRoleAssignment empresarial). Funcionalmente actúa como cliente: puede agendar turnos, ver sus turnos, pagar. NO hay un enum UserRole llamado "CLIENTE" en el backend — el rol cliente es el estado default de cualquier cuenta sin asignación empresarial.
- **PROFESIONAL** — atiende turnos (dentro de empresa O independiente con muro propio). Tiene UserRoleAssignment con role=PROFESSIONAL.
- **DUEÑO** — gestiona empresa (servicios, sucursales, equipo, cobros). Tiene UserRoleAssignment con role=OWNER.
- **SUPERVISOR** — gestiona empresa PERO no toca finanzas (no ve módulo cobros/billing). Tiene UserRoleAssignment con role=SUPERVISOR.

**Modos de usuario** (toggle PERSONAL/MI NEGOCIO):
- **PERSONAL** = modo cliente de uno mismo (mis turnos, mis pagos, agendar para mí)
- **MI NEGOCIO** = modo dueño/profesional/supervisor según el rol asociado a la empresa

**2 muros públicos** (no confundir):
- **Muro empresa** — empresa con N profesionales asociados. Caso Laura: empresa con 1 profesional (ella).
- **Muro profesional independiente** — profesional sin empresa (profesor de inglés solo, fisio a domicilio). Tiene su propio muro, no aparece dentro de muro de empresa.

---

## 2. Régimen de trabajo del externo

### Qué entregar por bloque

- **Un archivo HTML standalone por pantalla principal del bloque** (con CSS embebido y JS mínimo donde haga falta para comportamiento). Si una pantalla tiene variantes (modal, estados loading/empty/error), variantes en el mismo HTML usando `<div data-state="...">` o similar.
- **Tokens al inicio del HTML**: pegar el contenido de `anexos/tokens-vinda.css` literal. Usar `var(--color-*)`, `var(--radius-*)`, etc., NUNCA hardcodear hex/px (excepto donde el token no existe, ej. tonos gold para rating).
- **Nomenclatura de componentes**: usar las clases listadas en `anexos/componentes-core.md` (`.vinda-btn`, `.vinda-card`, `.vinda-input`, etc.) cuando el componente exista en VINDA actual. Si necesita uno nuevo, prefijo `.vinda-` + nombre descriptivo + reportar en el comentario final.
- **Tipografía**: Inter Variable (Google Fonts CDN OK).
- **Iconografía**: Lucide (CDN OK).
- **Dark + Light theme**: ambos via `[data-theme="dark|light"]`. Toggle visible en el topbar de las pantallas que tengan topbar (theme slider canónico).
- **Mobile**: el DESIGN es desktop-first. Mobile postpuesto TOTAL (Q2_META=A, CEO 2026-05-15). El HTML debe usar `flex-wrap` y evitar anchos fijos que provoquen overflow en mobile, pero NO es requerido que sea funcional ni optimizado a 375px en esta fase.
- **Accesibilidad WCAG AA básico**: `alt` en `<img>`, `aria-label` en buttons sin texto visible, contraste 4.5:1 mínimo (los tokens VINDA ya lo respetan), focus visible (los tokens ya lo definen via `--transition-*`).

### Comentario final obligatorio por archivo

Al final de cada HTML, antes de cerrar `</body>`, un bloque `<!-- ENTREGA -->` con:

```html
<!-- ENTREGA
[DECISIONES ESTÉTICAS FUERA DE TOKENS VINDA]
- <descripción de cualquier color/spacing/radius nuevo que tomé y por qué>

[DATOS FICTICIOS USADOS]
- Empresa: <nombre, ej. "Consultorio Laura García">
- Profesionales: <nombres>
- Clientes ficticios: <si aparecen>
- Otros datos: <métricas, reseñas, etc.>

[ASUNCIONES QUE TOMÉ]
- <copy genérico, comportamiento, navegación que no estaba especificado>

[COMPONENTES NUEVOS CREADOS]
- .vinda-<nombre> — descripción de uso
-->
```

Este comentario es el "audit trail" que me permite a mí, al integrar a React, saber qué reemplazar (datos ficticios → reales), qué proponer al CEO (decisiones estéticas nuevas), y qué agregar a `tokens.css` (nuevos tokens).

### NO hacer

- Inventar datos legales reales (CUIT, razón social, domicilio) — usar el `anexos/guion-ficticio.md`.
- Inventar nombres reales de personas / fotos reales sin permiso — usar placeholders genéricos del guion ficticio.
- Copiar logos / nombres de competidores (Doctoralia, Booksy, Vagaro, Calendly).
- Prometer integraciones que VINDA no tiene (ej: "integrado con WhatsApp" si no está).
- Usar lorem ipsum / texto debug ("test", "asdf").
- Hardcodear `#hexcolors` o `12px` cuando hay token disponible.
- Crear componentes nuevos sin reportarlos en el comentario `<!-- ENTREGA -->`.

---

## 3. Reglas duras (UX-LOCK)

Aplican distinto en vinda.app (producción) vs DESIGN (referencia visual):

### En vinda.app (cuando integremos)
- Datos fiscales reales (CUIT, razón social, domicilio).
- Sin testimoniales sin permiso firmado.
- Sin métricas inventadas sin caption "datos de ejemplo".
- Sin claims sin sustento (certificaciones, garantías).

### En VINDA DESIGN (versión paralela del externo)
- Datos ficticios **congruentes entre sí** (no necesariamente iguales a vinda.app).
- Testimoniales ficticios OK (placeholders del guion).
- Métricas ficticias OK (sin necesidad de caption).
- Lo importante: congruencia interna entre bloques del externo.

---

## 4. Decisiones cerradas en el audit 2026-05-14

### Estructura visual general

- **Chasis**: variante B — chasis externo en pantallas públicas (landing, registro, login, muros), Chasis C de VINDA actual en panel logueado.
- **Header principal** (global, igual en todos los modos cliente/profesional/dueño/supervisor):
  - Izquierda: logo VINDA + nombre VINDA (uppercase + letterspacing 0.06em + efecto shimmer existente).
  - Centro/centro-derecha: botón "Nuevo turno" primario.
  - Derecha: 3 íconos universales (perfil, notificaciones, chats).
- **Topbar** (debajo del header, siempre fija):
  - Toggle PERSONAL/MI NEGOCIO fijo siempre (no se mueve según sidebar).
  - Breadcrumb del flujo actual.
- **Sidebar**: especializada por modo de usuario (cliente / profesional / dueño / supervisor). El contenido del sidebar cambia con el modo.

### Flujos y features

- **Nuevo turno**: botón en header navega a `/turnos/nuevo` pantalla completa (NO desplegable inline). Buscador grande arriba filtra empresas + profesionales + sucursales. Selectors de servicio, horario, sucursal, notas debajo.
- **Búsqueda pública**: incluida en DESIGN con flujo de reserva **end-to-end** (descubrir profesional → detalle → seleccionar servicio → elegir horario → confirmar → pago).
- **Mi equipo**: spec completa (ver `anexos/spec-mi-equipo.md`). Resumen: Supervisor + cartelitos textuales sin colores per Eje A1 + kebab dropdown + invite modal con selector rol Profesional/Supervisor + auto-promoción dueño→profesional + bloqueo "Costo en créditos".
- **Muros públicos**: 2 variantes con **base coherente + hero distintivo** (variante C votada):
  - **Muro empresa**: logo cuadrado/rectangular + nombre empresa + stats empresa (cantidad profesionales, sucursales, servicios, antigüedad) + tabs (Equipo / Servicios / Sucursales / Reseñas).
  - **Muro profesional independiente**: avatar circular grande + nombre persona + verified badge + tagline + rating dorado + stats profesional + tabs (Información / Servicios / Reseñas / Disponibilidad). Base visual: `anexos/referencia-muro-profesional.html` (el HTML que el externo ya entregó previamente).
- **Toggle Personal/Mi Negocio**: fijo siempre en topbar, sin importar estado de sidebar.
- **Mobile**: postpuesto TOTAL para v2 del paralelo (Q2=A, CEO 2026-05-15 — sin excepciones, sin flexibilización para flujos Laura). Roadmap secuencial CEO: "frontend web PC → web responsive → V1.0 → app mobile". DESIGN sale desktop-first únicamente.
- **Mi red ("Amigos" / "Familiares")**: NO incluir. Es V2/V3.
- **Idioma**: solo español. NO selector de idioma en el header.
- **Footer**: links a Privacy/Terms/Cookies pero NO dibujar las páginas (placeholder a "#", las hago yo al integrar).

### Modelo técnico

Opción B votada: **HTML+CSS+JS standalone con tokens VINDA + nomenclatura de componentes compartida**. Confirmado sin conflictos:
- Inter Variable ya es la tipografía actual de VINDA — sin cambio.
- lucide-react ya está en VINDA — el externo puede usar Lucide CDN, traduce 1:1.
- `data-theme="dark|light"` ya tiene infraestructura en VINDA actual.

---

## 5. Anexos

Archivos a crear en `.planning/frontend-paralelo-claude-design/anexos/` (orden de creación: antes de armar cada bloque que los necesite):

- **`tokens-vinda.css`** — copia íntegra de `frontend/src/styles/tokens.css` para pegar al externo en Bloque 1 (Fundamentos).
- **`componentes-core.md`** — listado de componentes existentes en VINDA con clases CSS sugeridas para el externo (`.vinda-btn-primary`, `.vinda-card`, `.vinda-input`, `.vinda-a02select`, `.vinda-modal`, `.vinda-skeleton`, etc.).
- **`spec-mi-equipo.md`** — spec funcional completa Mi equipo (Supervisor, kebab, invite modal, auto-promoción, bloqueo costo en créditos, cartelitos textuales).
- **`referencia-muro-profesional.html`** — copia del HTML del externo (`profesional muro.html`) como base visual del muro profesional independiente.
- **`flujos-criticos.md`** — diagramas simples (ASCII o lista numerada) de flujos load-bearing: reserva turno end-to-end, conexión PayPal, conexión MP, onboarding dueño, etc.
- **`guion-ficticio.md`** — guion ficticio congruente: 1 empresa (con datos fiscales ficticios, 3 sucursales ficticias, 4 profesionales ficticios), 1 profesional independiente, 5 clientes ficticios, métricas ficticias. Para que todos los bloques del externo usen los mismos nombres y números (congruencia interna).

---

## 6. Bloques — orden de entrega al externo

**Orden actualizado (Q1=B, meta-análisis 2026-05-15):** 1 → 2 → 4 → 3 → 5 → 6 → 7 → 8 → 9 → 10

Razón: Auth & Onboarding (bloque 04) se adelanta a Páginas públicas (bloque 03) porque el externo necesita entender el flujo de registro + onboarding wizard antes de dibujar la landing y los muros (que referencian CTAs y rutas de registro).

| Orden | # | Bloque | Contenido principal | Anexos requeridos | Estado |
|-------|---|--------|---------------------|-------------------|--------|
| 1° | 01 | **Fundamentos** | Tokens + componentes core + reglas duras + régimen + theme dark/light + guion ficticio | tokens-vinda.css, componentes-core.md, guion-ficticio.md | Pendiente |
| 2° | 02 | **Chasis general** | Header global + topbar + sidebar por modo + layout | (los de 01) | Pendiente |
| 3° | 04 | **Auth & Onboarding** | Login + Register + Verificación email + Recuperar contraseña + Onboarding wizard dueño | flujos-criticos.md | Pendiente |
| 4° | 03 | **Páginas públicas (muros + landing + búsqueda pública)** | Landing + muro empresa + muro profesional independiente + búsqueda pública con reserva end-to-end | referencia-muro-profesional.html, flujos-criticos.md | Pendiente |
| 5° | 05 | **Panel dueño** | Dashboard + Mi equipo + Servicios + Sucursales + Clientes + Configuración empresa | spec-mi-equipo.md, flujos-criticos.md | Pendiente |
| 6° | 06 | **Pagos** | Cobros/Caja + Billing/Plan VINDA + Conexión PayPal + MP + Multi-currency + Selector medio pago | flujos-criticos.md | Pendiente |
| 7° | 07 | **Panel cliente (Personal)** | Dashboard cliente + Mis turnos + Mi perfil + Mis pagos + Calificar turno | flujos-criticos.md | Pendiente |
| 8° | 08 | **Panel profesional** | Dashboard profesional + Mis turnos asignados + Mi perfil profesional editable + Disponibilidad | flujos-criticos.md | Pendiente |
| 9° | 09 | **Comunicación** | Chats cliente↔sucursal + Notificaciones (panel desplegable) + Sesiones virtuales (link Zoom/Meet en turno) | flujos-criticos.md | Pendiente |
| 10° | 10 | **Auxiliares** | 404 + Errores + Footer + Páginas placeholder (Privacy/Terms/Cookies con texto mínimo) | (ninguno) | Pendiente |

### Entregas al externo

(Aún ninguna. Empezamos por Bloque 01 cuando estén cerradas las 3 preguntas pendientes de alcance — ver §7.)

---

## 7. Decisiones cerradas

### Decisiones del audit 2026-05-14 (cerradas, no reabrir)

**Q1 — Dark/Light theme: A (ambos temas)**
CEO 2026-05-14: ambos temas en V1.0 para DESIGN. Dark default en VINDA DESIGN (el externo arranca cada HTML con `<html data-theme="dark">`). Dark mode ya es el default activo en vinda.app (UX-LOCK CEO 2026-04-08, `frontend/src/utils/theme.js:31`). El externo soporta toggle dark↔light en el topbar.

**Q2 — Profundidad: C (híbrido)**
Páginas completas para load-bearing (landing, muros, búsqueda pública con reserva end-to-end, dashboard dueño, Mi equipo, Nuevo turno, Cobros), esqueletos para auxiliares (404, errores, recuperar contraseña, settings menores, páginas placeholder Privacy/Terms). El criterio "load-bearing" se marca explícito en cada prompt de bloque.

**Q3 — Variantes: A (1 versión final por pantalla)**
El externo entrega UNA versión final por pantalla (decisión cerrada del externo, sin variantes alternativas). Si una versión no convence, ronda extra de iteración. El externo es responsable de su decisión visual cerrada.

---

### Decisiones del meta-análisis 2026-05-15 (CEO votos explícitos)

**Q1_META — Orden bloques: B** → nuevo orden 1→2→4→3→5→6→7→8→9→10 (Auth/Onboarding antes de Páginas públicas). Ver §6.

**Q2_META — Mobile: A** → mobile postponed TOTAL (sin excepciones para flujos Laura ni para ningún otro caso). Roadmap secuencial CEO: "frontend web PC → web responsive → V1.0 → app mobile". El HTML del externo puede usar flex-wrap básico para no romper a 375px, pero ningún bloque prioriza mobile.

**Q3_META — Guion ficticio: A** → guion respeta UX-LOCKs reales. Tagline hero = UX-LOCK real, stats hero = no numéricas (UX-LOCK real), CTA primario = "Registrate gratis" (UX-LOCK real). Ver `anexos/guion-ficticio.md`.

**Q4_META — componentes-core: A** → aplicar las 6 correcciones de identidad de marca. Ver `anexos/componentes-core.md`.

**Q5_META — A02Select antes de Bloque 01: A** → A02Select spec se despacha en paralelo a la corrección de documentos.

**Q6_META — Button.jsx canónico: A** → Button.jsx es el canónico, migración accent en paralelo.

---

## 8. Bitácora

| Fecha | Evento |
|-------|--------|
| 2026-05-14 noche | Documento maestro creado. Audit unificado de 4 agentes Sonnet completado. Decisiones cerradas: chasis B + header global + topbar fijo + muros variante C + modelo técnico B + 10 bloques orden Q2=B. |
| 2026-05-14 noche | Deploy `37304b81` (PayPal connect 3 fixes + Mi equipo kebab dueño) — exit 0 en VPS, todos containers healthy. CEO testeando vinda.app. |
| 2026-05-15 | Meta-análisis adversarial completado. Votos CEO Q1_META..Q6_META aplicados. Correcciones A (PLAN_MAESTRO), B (componentes-core), C (guion-ficticio), D (flujos-criticos). Ver §7 "Decisiones meta-análisis 2026-05-15". |

---

*Sentinel: PLAN_MAESTRO_DESIGN_2026_05_14_INIT*

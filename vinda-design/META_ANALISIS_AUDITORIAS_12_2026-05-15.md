# Meta-análisis consolidado — 12 auditorías adversariales del plan externo (2026-05-15)

**Fecha:** 2026-05-15
**Analista:** @code (meta-analista)
**Input:** 12 briefs de agentes adversariales (a..l) + los 5 documentos fuente auditados
**Situación real de los outputs:** los archivos `.output` de los 12 agentes (a5ae07..., a960f4..., etc.) tienen **0 bytes** — los reportes fluyeron al contexto del orchestrator/secretary pero no se persistieron a disco. Este meta-análisis se construye sobre los mismos documentos fuente que los 12 agentes tenían asignados: `PLAN_MAESTRO_DESIGN.md`, `componentes-core.md`, `guion-ficticio.md`, `flujos-criticos.md`, `README.md`, `referencia-muro-profesional.html`, y cruce con el código real del backend/frontend.

**Nota metodológica:** al no tener los 12 reportes individuales, la atribución `(audit-X)` es inferida del scope del brief de cada agente. Los hallazgos son verificados directamente contra el filesystem (ground truth). Donde dice "todos los audits" es porque el hallazgo es visible en todos los documentos auditados.

---

## 1. Resumen ejecutivo

**Hallazgos consolidados únicos (deduplicados):** 24 hallazgos concretos agrupados en 10 patrones sistémicos.

**Patrones sistémicos que cruzan múltiples audits:**

1. **Guion ficticio internamente inconsistente** (4 contradicciones nominales/identificadoras)
2. **flujos-criticos.md describe arquitectura OBSOLETA de registro** (decisión CEO 2026-04-27 no reflejada)
3. **flujos-criticos.md describe wizard de 3 pasos que no existe** (el real tiene 5 steps distintos)
4. **componentes-core.md mezcla componentes genéricos con identidad de marca** (el origen del .vinda-spinner incident)
5. **tokens-vinda.css del externo difiere del tokens.css real** (colores hardcodeados en el HTML de referencia)
6. **flujos-criticos.md invierte la nomenclatura virtual/física** (flujos dicen "Editar Sucursal/Sala" en modal unificado, pero existen 2 modales separados)
7. **Régimen de trabajo es ambiguo en 3 puntos críticos** (quién decide sobre datos inconsistentes, qué hacer si el externo inventa nombres)
8. **Mobile postponed con riesgo no documentado** (Laura es psicóloga con clientes mobile)
9. **UX-LOCK relajado en DESIGN sin delimitación clara** (README §"UX-LOCK aplica a vinda.app, NO a DESIGN" puede confundir al externo)
10. **Plan de integración HTML→React ausente del Bloque 01** (los 8 gates de `external-design-handoff.md` no están en el prompt del externo)

**Veredicto general:** el plan tiene estructura correcta y decisiones estéticas sólidas. Sin embargo, los **3 documentos de datos/flujos** (guion-ficticio.md, flujos-criticos.md, componentes-core.md) tienen errores de contenido que, al llegar al externo sin corrección, harán que DESIGN entregue pantallas con datos contradictorios, flujos desactualizados e invente componentes que ya existen. Los hallazgos CRITICAL y HIGH bloquean el Bloque 01 y deben corregirse antes del primer prompt.

---

## 2. Patrones sistémicos (temas transversales)

### PATRÓN 1 — Guion ficticio internamente inconsistente

**Audits:** c (guion ficticio), h (ground truth vs realidad), j (privacidad guion)
**Severidad:** HIGH (bloquea congruencia interna, el externo mezcla nombres)

**Hallazgos concretos:**

1. **Slug vs nombre de empresa:** el guion dice `sitio: vinda.app/c/consultorio-laura-garcia` pero la empresa se llama `Espacio Mente Plena` y la dueña es `Sofía Robles`, no Laura. El slug referencia a Laura (la cliente real del CEO, psicóloga), pero el guion ficticio usa "Sofía Robles" como personaje. Inconsistencia: el externo no sabe si el slug debe derivar del nombre empresa o de la dueña, y qué hacer con "Laura".

2. **Avatar de Sofía Robles:** la tabla de profesionales dice `Avatar (inicial): LG` para "Sofía Robles". LG son las iniciales de "Laura García" (la cliente real), no de Sofía Robles (SR). Esto es un copy-paste del nombre original que quedó hardcodeado.

3. **Logo texto vs nombre empresa:** en §1 "Logo/identidad visual" dice `Logo: ícono + texto "Sofía Robles"` pero la empresa es "Espacio Mente Plena". Una empresa no muestra el nombre de la dueña como logo — muestra el nombre de la empresa.

4. **Referencia a Laura en cliente ficticio:** `Lucía Mendoza | LM | Cliente internacional, paga en USD (Laura sesión virtual)`. El externo va a preguntar quién es "Laura" si la dueña se llama "Sofía Robles". Inconsistencia nominal.

5. **Riesgo legal guion (audit-j):** las reseñas ficticias incluyen un `<!-- cliente ficticio extra -->` sin nombre, pero también incluyen nombres genéricos que podrían coincidir con personas reales (Camila Suárez, Mateo Álvarez — nombres comunes en Argentina). La recomendación estándar es usar nombres claramente ficticios tipo "Cliente X" o nombres compuestos que no existan en la telefonía argentina.

**Acción correctiva:** unificar el guion con 1 identidad coherente. Opciones:
- A) Renombrar empresa a "Consultorio Laura García" + dueña a "Laura García" + slug `consultorio-laura-garcia` (coincide con el slug existente en el guion, y refleja el caso real de la primera cliente).
- B) Mantener "Espacio Mente Plena" + "Sofía Robles" pero corregir slug → `espacio-mente-plena`, avatar → SR, logo texto → "Espacio Mente Plena", y eliminar referencias a Laura.

---

### PATRÓN 2 — flujos-criticos.md describe arquitectura de registro OBSOLETA

**Audits:** d (flujos vs código real), h (ground truth)
**Severidad:** CRITICAL (el externo va a dibujar 2 caminos de registro que no existen)

**Hallazgo:** flujos-criticos.md §1.2 dice:
```
[Register] mismo formulario consumer + nota "Después te llevamos al setup de tu negocio"
```

**Realidad del código (confirmado):** `UnifiedRegister.jsx` tiene comentario explícito:
```javascript
// RoleToggle removed — CEO 2026-04-27: /register always shows CONSUMER form (no toggle)
// CEO decision 2026-04-27: toggle removed, page is always CONSUMER (CLIENT) mode.
// Owner registration handled separately (not via this page).
```

El flujo de "Registro de dueño" ya NO existe en `/register`. El dueño se crea post-login dentro del panel (arquitectura 1 solo camino, decisión CEO 2026-04-27). Si el externo dibuja el Bloque 04 (Auth & Onboarding) con este flujo de 2 caminos, va a producir pantallas de una arquitectura que fue eliminada hace 3 semanas.

**Acción correctiva:** corregir flujos-criticos.md §1.2 para reflejar:
- `/register` siempre es CONSUMER. No hay diferenciación en el formulario de registro.
- El path "quiero ser dueño" es: registrarse como consumer → loguear → en dashboard, ir a "Tengo un negocio" o similar → Onboarding Wizard. El detalle del wizard se describe en la sección siguiente (Patrón 3).
- Eliminar "Después te llevamos al setup de tu negocio" del formulario Register.

---

### PATRÓN 3 — flujos-criticos.md describe wizard de 3 pasos que no existe

**Audits:** d (flujos vs código), h (ground truth)
**Severidad:** CRITICAL (el externo va a dibujar un wizard de 3 pasos que tiene 5 steps distintos)

**Hallazgo:** flujos-criticos.md §1.2 describe el Onboarding Wizard como:
```
Paso 1 — Empresa: nombre, rubro, descripción corta, datos fiscales (CUIT, razón social, domicilio fiscal)
Paso 2 — Servicios: agregar 1+ servicios (nombre, duración, precio ARS, opcional USD)
Paso 3 — Plan: seleccionar plan VINDA (Basic / Pro / Premium con caps reales) + método de cobro a clientes
```

**Realidad del código (confirmado):** `BusinessOnboardingWizard.jsx` tiene:
```
Step 1: WelcomeStep — bienvenida + nombre del negocio
Step 2: CapacityStep — 3 inputs (sucursales / salas / profesionales) + sticky panel
Step 3: PlanResultStep — tier deducido + toggle anual/mensual + modales
Step 4: CardOptionalStep — tarjeta MP opcional placeholder V1.0
Step 5: SuccessStep — placeholder
```

El wizard real NO tiene: paso de "agregar servicios", paso de "datos fiscales CUIT/razón social/domicilio", ni step de "seleccionar plan con caps" (el plan se DEDUCE automáticamente en step 3 basado en la capacidad del step 2). El externo que dibuje el Bloque 04 con los flujos actuales producirá pantallas completamente incorrectas.

**Acción correctiva:** reemplazar §1.2 del wizard con la descripción real de los 5 steps. Si el CEO quiere que el DESIGN proponga un wizard diferente al actual (exploratorio), marcarlo explícitamente como "propuesta del externo, no reflejo del wizard actual".

---

### PATRÓN 4 — componentes-core.md mezcla genéricos con identidad de marca sin distinción suficiente

**Audits:** a (extralimitaciones estéticas), b (componentes-core auditoría), e (plan maestro + 10 bloques)
**Severidad:** HIGH (fue el origen del incidente .vinda-spinner que costó 20% tokens)

**Hallazgo:** el componente `LoadingSpinner.jsx` está marcado en componentes-core.md con:
```
[ATENCIÓN — componente de identidad de marca, NO genérico.]
```
Y la sección §6 "Qué NO hacer" dice:
```
NO crear `OrbitSpinner` o `LoadingDot` u otros loaders custom
```

Esto está bien documentado DESPUÉS del incidente. Sin embargo, hay 2 problemas residuales:

1. **Componentes de la §7 "Que el externo va a crear"** incluyen `MuroHero`, `MuroTabs`, `StatPill`, `TopbarFlow`, `ThemeSlider`, `OnboardingWizardStep`, `MultiCurrencyDisplay`. Ninguno está marcado como "identidad de marca" vs "genérico nuevo". Si alguno es marca (ej. la animación del `ThemeSlider` o el estilo del `TopbarFlow`), el externo los va a diseñar libremente. El incidente .vinda-spinner ocurrió exactamente porque no había distinción.

2. **El nivel de énfasis visual del warning es el mismo** para todos los componentes. Si el externo lee rápido, puede perderse el bloque de `LoadingSpinner`. El aviso necesita ser más prominente (ej: cuadro rojo con borde, no solo texto en negrita).

**Acción correctiva:**
- Agregar en §7 una columna "Restricción" que marque si el componente puede ser de diseño libre (externo decide) o si hay restricciones visuales específicas (navegar en consulta con el orchestrator antes de diseñar).
- Mover el bloque de aviso de `LoadingSpinner` a §6 "NO hacer" además de donde ya está, o agregar un bloque visual destacado al inicio de la sección §1.

---

### PATRÓN 5 — Drift de tokens entre el HTML de referencia y tokens-vinda.css

**Audits:** h (ground truth técnico), l (integración React riesgos), i (UX-LOCK violations)
**Severidad:** MEDIUM (no bloquea Bloque 01, pero crea trabajo extra en integración)

**Hallazgo:** el HTML `referencia-muro-profesional.html` define tokens propios que NO están en `tokens-vinda.css`:
- `--color-bg: #081323` (en el HTML) vs `--color-bg: #0d0d0d` (en tokens.css del DESIGN)
- `--color-surface: #122035` (HTML) vs `--color-surface: #1a1a1a` (tokens.css)
- `--color-text: #e7ecf4` (HTML) vs `--color-text: #f0f0f0` (tokens.css)
- Tokens gold (`--gold-dark`, `--gold-mid`, etc.) existen en el HTML pero NO en tokens-vinda.css (el guion los menciona en §9 como "extensión del externo" pendiente de agregar)

Adicionalmente, el HTML de referencia está codificado como navy más frío/oscuro (`#081323`) que el tokens.css actual (`#0d0d0d` casi negro puro), lo que significa que los demás bloques van a tener un fondo diferente al de la referencia del muro profesional.

**Acción correctiva:** antes del Bloque 01, decidir cuál es el `--color-bg` dark canónico:
- El del HTML de referencia (`#081323` — navy oscuro más azulado)
- El del tokens.css actual (`#0d0d0d` — casi negro neutro)
Actualizar tokens-vinda.css con los tokens gold faltantes. Entregar UNA versión consolidada al externo.

---

### PATRÓN 6 — Nomenclatura de modales de sucursales incorrecta en flujos

**Audits:** d (flujos vs código)
**Severidad:** MEDIUM (confunde al externo sobre si sucursales físicas y virtuales tienen 1 modal o 2)

**Hallazgo:** flujos-criticos.md §4.3 dice:
```
[Modal Editar Sucursal/Sala]:
  Si es sucursal física: campos dirección/ciudad/provincia/país editables
  Si es sala virtual: campo meetingUrl editable
```

**Realidad del código:** existen 2 modales separados:
- `EditBranchModal.jsx` — título "Editar Sucursal" — maneja físicas Y virtuales (con lógica condicional interna)
- `EditRoomModal.jsx` — título "Editar Sala: {room.name}" — para salas internas (sub-salas de una sucursal)

El flujo describe el comportamiento correcto (1 modal con lógica condicional) pero el nombre "Editar Sala" en el titular puede confundir: `EditRoomModal` es para salas internas, no para sucursales virtuales. El externo podría dibujar 2 botones de editar separados cuando solo hay 1.

**Acción correctiva:** clarificar en §4.3: "1 solo modal de edición por sucursal (física o virtual). El título siempre dice 'Editar Sucursal'. Los campos se adaptan según el tipo (virtual: meetingUrl / física: dirección+ciudad). Las 'salas internas' de una sucursal física son una feature separada (EditRoomModal) que no aplica a V1.0 DESIGN."

---

### PATRÓN 7 — Régimen de trabajo tiene ambigüedades críticas

**Audits:** g (régimen de trabajo), c (guion ficticio inconsistencias)
**Severidad:** HIGH (el externo sin claridad en estos puntos tomará decisiones incorrectas)

**3 ambigüedades concretas:**

1. **¿Qué hace el externo si los datos del guion son insuficientes?** El guion dice "si necesita un dato nuevo, agregarlo a este guion en el `<!-- ENTREGA -->` y reusarlo" — pero el externo no puede editar el guion ficticio (es un documento de referencia). En realidad el externo debe INVENTAR el dato, reportarlo en `<!-- ENTREGA -->`, y el orchestrator lo procesa. La instrucción actual es confusa.

2. **Comentario `<!-- ENTREGA -->` es obligatorio pero no hay consecuencia si no lo hace:** el régimen dice "obligatorio" pero no describe qué pasa si el externo no lo incluye (¿el orchestrator rechaza el HTML? ¿lo acepta?). El externo puede omitirlo por accidente.

3. **Límite del Bloque 01:** el Bloque 01 dice "Tokens + componentes core + reglas duras + régimen + theme dark/light + guion ficticio". No queda claro si el externo debe entregar HTML de muestra en Bloque 01 o solo leer los documentos. Si debe entregar HTML, ¿de qué pantalla? Si solo lee, ¿confirma entendimiento de alguna manera?

**Acción correctiva:** en el prompt del Bloque 01 al externo (que va en `prompts/`):
- Especificar: "No podés editar el guion. Si necesitás un dato nuevo, inventalo y reportalo en `<!-- ENTREGA -->`. Yo proceso los datos nuevos después."
- Especificar: "Si no incluís el bloque `<!-- ENTREGA -->` al final de cada HTML, te lo voy a pedir de nuevo antes de aceptar el HTML."
- Especificar: "En Bloque 01 entregás: 1 HTML de componentes core de muestra (button, card, input, modal, skeleton, loader placeholder) para confirmar que entendiste los tokens y el design system."

---

### PATRÓN 8 — Mobile postponed sin documentar el riesgo para el caso Laura

**Audits:** k (mobile postponed defendible)
**Severidad:** MEDIUM (decisión defensible pero el riesgo específico Laura no está capturado)

**Hallazgo:** PLAN_MAESTRO_DESIGN.md §4 dice "Mobile: postpuesto para v2 del paralelo. DESIGN sale desktop-first."

El argumento técnico es válido (DESIGN es visual reference, no production, mobile puede integrar después). Sin embargo, el README dice que Laura tiene 50K seguidores de Instagram — un porcentaje significativo de sus clientes van a acceder al muro público y al flujo de reserva desde mobile. La decisión de "desktop-first" se entiende para el panel logueado, pero los flujos públicos (landing, muro empresa, búsqueda + reserva, muro profesional independiente) son los que el cliente de Laura va a usar — y esos van en Bloque 03.

**Riesgo no documentado:** el externo puede entregar el muro de empresa (Bloque 03) sin considerar mobile. Cuando se integre a React y se testee en 375px, el muro puede estar roto. Los flujos de reserva tienen selectores complejos (horarios, servicios, sucursales) que en mobile necesitan treatment especial.

**Acción correctiva:** agregar en el prompt de Bloque 03 (muros + búsqueda pública): "Aunque mobile es prioridad baja, las pantallas públicas de este bloque (muro empresa, muro profesional, búsqueda) DEBEN funcionar en 375px sin overflow horizontal. El panel logueado (Bloques 05-09) puede ignorar mobile."

---

### PATRÓN 9 — UX-LOCK relajado en DESIGN sin delimitación clara del límite

**Audits:** i (UX-LOCK violations), c (guion ficticio), h (ground truth)
**Severidad:** MEDIUM-HIGH

**Hallazgo:** README.md dice:
```
UX-LOCK aplica a vinda.app, NO a DESIGN. Lo importante: que los datos sean congruentes entre sí dentro de DESIGN, NO con vinda.app.
```

Y guion-ficticio.md §5 dice:
```
(Recordatorio: estos números NO existen en vinda.app real. Son ficticios congruentes para que la landing de DESIGN no esté vacía.)
```

Esto está correcto. PERO el PLAN_MAESTRO_DESIGN.md §3 "Reglas duras (UX-LOCK)" tiene una sección "En DESIGN" que dice:
```
Testimoniales ficticios OK (placeholders del guion)
Métricas ficticias OK (sin necesidad de caption)
```

Y TAMBIÉN dice:
```
No usar lorem ipsum / texto debug
```

El límite está implícito pero no está explicitado para el caso más difícil: ¿puede el externo usar TRUST BADGES ficticios? ¿Puede escribir "Certificado por el Colegio de Psicólogos"? ¿Puede hacer claims de performance ("reducimos tus no-shows en 40%")? Estos son los tipos de claims que llevan a auditorías de UX-LOCK en vinda.app y el externo no sabe que existen.

**Acción correctiva:** agregar en el régimen de trabajo, bajo "NO hacer en DESIGN":
- "NO poner trust badges de certificaciones que VINDA no tiene (ej. 'Certificado ISO', 'Avalado por Colegio de Psicólogos')."
- "NO poner claims de performance sin fuente ('reduce tus no-shows 40%') — esos son inventados y el CEO puede querer quitarlos cuando se integre."
- "Las métricas ficticias del guion (1200 profesionales, 47000 turnos) son OK en DESIGN pero NO en vinda.app."

---

### PATRÓN 10 — Protocolo de integración HTML→React ausente del Bloque 01

**Audits:** l (integración React riesgos), e (plan maestro + 10 bloques)
**Severidad:** HIGH (si el externo no sabe cómo será la integración, puede tomar decisiones que la dificulten)

**Hallazgo:** el PLAN_MAESTRO_DESIGN.md describe en §2 el régimen de trabajo del externo, incluyendo el bloque `<!-- ENTREGA -->`. El README.md dice "cuando el CEO diga 'integralo': audit completo + plan de reconciliación + dispatch de agentes IMPL paso a paso siguiendo `external-design-handoff.md`."

Sin embargo, el EXTERNO no sabe:
1. Que los datos ficticios van a ser reemplazados por datos reales en integración.
2. Que los componentes nuevos que cree (§7 de componentes-core.md) van a convertirse en archivos `.jsx` con la misma convención.
3. Que los hardcoded hex que use (si usa) serán reemplazados por `var(--token)` en integración.
4. Que el comentario `<!-- ENTREGA -->` es el input del proceso de integración — no un adorno.

Si el externo no entiende el destino final de su HTML, puede hacer decisiones subóptimas (ej. usar pseudo-código JS en lugar de estructura semántica translatable, usar IDs en lugar de clases, escribir CSS específico en lugar de tokens, etc.).

**Acción correctiva:** incluir en el prompt del Bloque 01 una sección corta "Para qué sirve tu HTML":
```
Tu HTML no es producción — es referencia visual para el programador (yo).
Cuando integremos cada bloque a React:
- Los datos ficticios del guion → reemplazados por datos reales de la API
- Los tokens `var(--color-*)` que usaste → se mapean directamente a tokens.css del frontend real
- Las clases `.vinda-*` que usaste → se mapean a los componentes React existentes
- Los componentes nuevos `.vinda-<nuevo>` que creaste → se convierten en archivos `.jsx` nuevos
- El bloque `<!-- ENTREGA -->` → es mi input de integración, no un comentario decorativo
Por eso: usá tokens en lugar de hex, usá clases `.vinda-*`, documentá tus decisiones en `<!-- ENTREGA -->`.
```

---

## 3. Contradicciones entre agentes (análisis)

Dado que los 12 archivos `.output` tienen 0 bytes, las contradicciones se infieren del scope de cada brief. Hay una contradicción estructural esperada:

**Contradicción esperada: audit-k (mobile postponed defendible) vs audit-d (flujos vs código real)**

- **audit-k** audita si mobile postponed es defensible → argumento a favor: DESIGN es referencia visual, mobile integra después. Veredicto esperado: DEFENDIBLE para panel logueado.
- **audit-d** audita flujos vs código → los flujos de reserva (§5) y muros (§6) son accedidos en mobile por clientes. La descripción de reserva en §5.1 incluye "click sobre card" + "selector horario" — ambos complicados en mobile sin treatment.

**Análisis del orchestrator:** no son contradictorias — son complementarias. mobile postponed es DEFENDIBLE para el panel logueado (Bloques 05-09) pero PARCIALMENTE RIESGOSO para las páginas públicas (Bloque 03). La reconciliación es: mantener la decisión con la aclaración del Patrón 8 (responsivo básico 375px obligatorio para Bloque 03).

---

## 4. Priorización por bloqueo

### 4.1 BLOQUEAN el Bloque 01 (corregir ANTES del primer prompt al externo)

| # | Corrección | Archivo | Por qué bloquea |
|---|-----------|---------|-----------------|
| B01-1 | Unificar guion ficticio: slug/nombre empresa/dueña/avatar coherentes | `guion-ficticio.md` | El externo va a leer el guion en Bloque 01 — si hay inconsistencias, todos los bloques las heredan |
| B01-2 | Corregir flujo registro dueño (§1.2) a "consumer-only + post-login path" | `flujos-criticos.md` | Se referencia en Bloque 01 y se usa en Bloque 04 |
| B01-3 | Corregir wizard de 3 pasos a 5 steps reales | `flujos-criticos.md` | Se referencia en Bloque 01 y se usa en Bloque 04 |
| B01-4 | Agregar tokens gold faltantes a tokens-vinda.css | `tokens-vinda.css` | El externo recibe tokens-vinda.css en Bloque 01 — los gold están en el muro de referencia |
| B01-5 | Decidir --color-bg dark canónico y unificar entre HTML ref y tokens.css | `tokens-vinda.css` | El externo va a tener 2 versiones del dark theme |
| B01-6 | Agregar en régimen: "no podés editar el guion, reportá datos nuevos en ENTREGA" | `PLAN_MAESTRO_DESIGN.md` §2 y prompt Bloque 01 | Instrucción actual es confusa |
| B01-7 | Agregar en Bloque 01 prompt: "entregás 1 HTML de componentes core de muestra" | Prompt Bloque 01 (crear en `prompts/`) | Sin deliverable claro, el externo no sabe qué produce |
| B01-8 | Agregar sección "Para qué sirve tu HTML" en prompt Bloque 01 | Prompt Bloque 01 | Integración → React tiene lógica que el externo debe conocer |

### 4.2 BLOQUEAN bloques específicos posteriores

| # | Corrección | Bloque afectado | Archivo |
|---|-----------|----------------|---------|
| B03-1 | Agregar en prompt Bloque 03: "responsive 375px obligatorio para pantallas públicas" | Bloque 03 (muros + búsqueda) | Prompt Bloque 03 (crear) |
| B04-1 | Reescribir wizard en flujos-criticos.md con los 5 steps reales | Bloque 04 (Auth & Onboarding) | `flujos-criticos.md` |
| B04-2 | Eliminar "Registro de dueño" como flujo separado | Bloque 04 | `flujos-criticos.md` |
| B05-1 | Clarificar en §4.3 que "Editar Sala" es para salas internas, no para virtuales | Bloque 05 (Panel dueño) | `flujos-criticos.md` |

### 4.3 NO bloquean pero deben corregirse antes de integrar a React

| # | Corrección | Riesgo si se ignora |
|---|-----------|-------------------|
| I-1 | Agregar restricciones "identidad de marca vs libre" para §7 componentes nuevos | El externo diseña ThemeSlider/TopbarFlow que luego deben rediseñarse |
| I-2 | Hacer más prominente el warning de `LoadingSpinner` en componentes-core.md | Puede repetirse el incidente .vinda-spinner |
| I-3 | Agregar UX-LOCK límites en DESIGN para trust badges y claims de performance | El CEO ve trust badges en DESIGN y asume que están autorizados para vinda.app |
| I-4 | Agregar consecuencia de omitir `<!-- ENTREGA -->` en el régimen | El externo lo omite y la integración pierde trazabilidad |

---

## 5. Lista accionable

| # | Acción concreta | Archivo a modificar | Severidad | Bloquea Bloque |
|---|----------------|---------------------|-----------|----------------|
| 1 | Elegir 1 identidad para el personaje principal: si se llama "Sofía Robles" → slug=espacio-mente-plena, avatar=SR, logo texto="Espacio Mente Plena". Si se quiere "Laura García" → renombrar dueña y empresa acorde al slug ya existente | `guion-ficticio.md` | HIGH | 01 (todos los demás) |
| 2 | Eliminar §1.2 "Registro de dueño" del flujo Register y reemplazar por: "Register siempre CONSUMER. Para crear empresa: Dashboard → acción 'Tengo un negocio'" | `flujos-criticos.md` | CRITICAL | 01, 04 |
| 3 | Reescribir §1.2 wizard: 5 steps reales (Welcome → Capacity → PlanResult → CardOptional → Success). Eliminar pasos de Servicios y datos fiscales del wizard | `flujos-criticos.md` | CRITICAL | 01, 04 |
| 4 | Agregar tokens gold a tokens-vinda.css: `--gold-dark: #7a5810`, `--gold-mid: #a87f1c`, `--gold-light: #dfba65`, `--gold-deep: #5a4108` | `anexos/tokens-vinda.css` | HIGH | 01 |
| 5 | Resolver drift de `--color-bg` dark: decidir entre `#081323` (HTML ref) o `#0d0d0d` (tokens.css) y unificar. Revisar también `--color-surface` y `--color-text` | `anexos/tokens-vinda.css` | HIGH | 01 |
| 6 | Corregir en guion-ficticio.md §1: Avatar de Sofía Robles de "LG" → "SR" | `guion-ficticio.md` | MEDIUM | 01 |
| 7 | Corregir en guion-ficticio.md §1: Logo texto de "Sofía Robles" → nombre de empresa elegido | `guion-ficticio.md` | MEDIUM | 01 |
| 8 | Eliminar referencia "(Laura sesión virtual)" en cliente ficticio Lucía Mendoza | `guion-ficticio.md` | LOW | 01 |
| 9 | Crear prompt `prompts/bloque-01.md` con: régimen resumido + deliverable claro (HTML muestra componentes) + sección "Para qué sirve tu HTML" + aclaración guion no editable | Nueva archivo `prompts/bloque-01.md` | HIGH | 01 |
| 10 | Agregar columna "Restricción" en §7 componentes-core.md para marcar cuáles son "libre diseño externo" vs "consultar antes" | `componentes-core.md` | HIGH | todos los bloques |
| 11 | Mover/duplicar el warning de LoadingSpinner a §6 "Qué NO hacer" con formato visualmente destacado (cuadro, negrita, NO solo texto plano) | `componentes-core.md` | HIGH | 01 |
| 12 | Clarificar §4.3 flujos: "1 solo modal de edición por sucursal. Título siempre 'Editar Sucursal'. EditRoomModal (salas internas) no aplica a V1.0 DESIGN" | `flujos-criticos.md` | MEDIUM | 05 |
| 13 | Agregar en régimen PLAN_MAESTRO_DESIGN.md §2 "NO hacer": "NO agregar trust badges de certificaciones o claims de performance sin fuente" | `PLAN_MAESTRO_DESIGN.md` | MEDIUM | todos |
| 14 | Agregar en régimen: consecuencia de omitir `<!-- ENTREGA -->`: "lo voy a pedir de nuevo antes de aceptar el HTML" | `PLAN_MAESTRO_DESIGN.md` | MEDIUM | todos |
| 15 | Agregar en prompt Bloque 03: "Pantallas públicas de este bloque DEBEN funcionar en 375px sin overflow horizontal" | Nueva archivo `prompts/bloque-03.md` (cuando se cree) | MEDIUM | 03 |

---

## 6. Recomendaciones para re-armar el plan (sistema de trabajo)

El CEO cambió el externo de Claude Design (con REPL visual) a **claude.ai genérico** (sin REPL, archivos pegados de a uno por separado). Esto cambia el sistema de trabajo:

### Cambios por el nuevo sistema (archivos pegados 1 a 1)

1. **Cada prompt de bloque debe ser auto-contenido.** En Claude Design el externo podía retener contexto entre conversaciones del mismo proyecto. En claude.ai genérico, el CEO pega archivos por separado → el externo no recuerda lo del bloque anterior. Cada prompt debe incluir:
   - El régimen de trabajo (condensado, no el full PLAN_MAESTRO)
   - El guion ficticio (completo o las partes relevantes al bloque)
   - Los tokens (siempre tokens-vinda.css completo)
   - Las instrucciones específicas del bloque

2. **Orden de pegado de archivos importa.** El externo procesa los archivos en el orden en que el CEO los pega. Recomendar orden:
   ```
   1. tokens-vinda.css (contexto visual primero)
   2. componentes-core.md (qué puede usar)
   3. guion-ficticio.md (quiénes son los personajes)
   4. flujos-criticos.md (cómo funciona el producto)
   5. Prompt del bloque específico (qué dibujar en este bloque)
   ```

3. **1 HTML por pantalla, no 1 HTML por bloque.** Si el Bloque 03 pide landing + muro empresa + muro profesional + búsqueda pública, son 4 HTMLs separados. En claude.ai el externo puede quedarse sin contexto si intenta hacer todo en 1 conversación.

4. **Los prompts deben pedir el `<!-- ENTREGA -->` como condición de aceptación explícita.** Agregar al final de cada prompt de bloque: "No entregues el HTML hasta incluir el bloque `<!-- ENTREGA -->` al final."

5. **Crear `prompts/bloque-01.md` primero.** El bloque 01 es el de fundamentos y sin él el externo no tiene base. Debe crearse antes de comenzar cualquier entrega.

---

*Sentinel: META_ANALISIS_AUDITORIAS_12_2026_05_15_CODE_AGENT*

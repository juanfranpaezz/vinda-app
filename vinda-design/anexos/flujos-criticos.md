# Flujos críticos de VINDA V1.0 — guía para el externo

**Propósito:** documentar los flujos load-bearing del producto que el externo va a tener que dibujar en los 10 bloques. Cada flujo lista los pasos en orden + pantallas involucradas + decisiones clave. NO es spec exhaustiva de cada feature (eso va en cada prompt modular), sino el panorama general para que el externo entienda el producto antes de dibujar.

**Lectura recomendada:** este anexo se pega al Bloque 01 (Fundamentos) y se referencia desde los demás bloques.

---

## 1. Registro & Onboarding

### 1.1 Registro de cliente (consumer)

```
[Landing] → click "Registrate gratis" (CTA único — UX-LOCK)
  ↓
[Register /register] formulario: nombre + apellido + email + password + confirmar password + checkbox terms
  SIEMPRE modo CONSUMER (no hay toggle cliente/dueño en la pantalla — UX-LOCK CEO 2026-04-27)
  ↓ submit
[Verificación email] (en producción)
  pantalla "Te enviamos un mail a {email}. Revisalo y hacé clic en el link"
  + botón "Reenviar mail" (cooldown 60s)
  + botón "Cambié de mail" → volver a Register
  ↓ usuario hace clic en el link del mail
[Dashboard cliente] estado default del consumer sin UserRoleAssignment empresarial
  (no hay toggle "PERSONAL/MI NEGOCIO" explícito hasta que el usuario crea o se une a una empresa)
```

Casos borde:
- Email ya existe → mensaje "Ya hay una cuenta con ese email" + link a Login
- Password débil → indicador de fortaleza + criterios visibles
- Email no verificado intenta loguear → modal "Verificá tu mail antes de continuar"

### 1.2 Cómo un dueño crea su empresa (post-registro consumer)

**ARQUITECTURA REAL (UX-LOCK CEO 2026-04-27):** NO existe un registro separado de "dueño". `/register` es SIEMPRE consumer. El dueño crea su empresa POST-registro desde su panel, de dos formas posibles:
- Desde el menú de usuario: "Crear mi empresa"
- Desde el panel (si ya tiene UserRoleAssignment OWNER pero sin empresa configurada): wizard se activa automáticamente

```
[Panel cliente] → CTA "Crear mi empresa" o auto-redirect al wizard
  ↓
[Onboarding Wizard — BusinessOnboardingWizard.jsx] 5 pasos reales:
  Paso 1 — WelcomeStep: nombre del negocio (campo único)
  Paso 2 — CapacityStep: cantidad de sucursales / salas virtuales / profesionales (inputs numéricos)
             → sistema deduce el plan adecuado según capacidad
  Paso 3 — PlanResultStep: plan deducido (Basic / Pro / Premium) + toggle anual/mensual
             + dropdown "También podés elegir:" con caps de cada plan (usuario puede cambiar)
  Paso 4 — CardOptionalStep: tarjeta MP opcional (Trial = 30 días SIN tarjeta obligatoria)
             → POST al backend: /api/owner/business-onboarding/wizard crea la Company
  Paso 5 — SuccessStep: confirmación + onboarding AI (OnboardingAIPage inline)
  ↓ completado
[Dashboard dueño] modo MI NEGOCIO, KPIs vacíos + CTAs ("Invitar profesionales", "Conectar MP", "Conectar PayPal")
```

Casos borde:
- Trial 30 días sin tarjeta (BusinessOnboardingServiceImpl.java:90 — TRIAL_DAYS=30)
- Wizard cerrado a mitad: estado persiste en sessionStorage — el usuario vuelve al mismo paso donde lo dejó
- Sin servicios + cliente intenta reservar = empresa no disponible en búsqueda pública

### 1.3 Recuperar contraseña

```
[Login] → click "Olvidé mi contraseña"
  ↓
[Forgot password] input email + submit
  ↓
Pantalla "Te enviamos un mail si hay cuenta con ese email" (mensaje neutro por seguridad — no confirmar existencia)
  ↓ usuario hace clic en mail
[Reset password] input password nuevo + confirmar + submit
  ↓
[Login] con mensaje "Contraseña actualizada"
```

---

## 2. Conexión medios de pago (Plan A self-serve)

### 2.1 Conectar Mercado Pago (MP)

```
[Panel dueño → Configuración → "Cómo cobro"] o [Dashboard dueño → banner "Conectar MP"]
  ↓
[Modal MP Connect] explicación + botón "Conectar con Mercado Pago"
  ↓ redirect a OAuth MP
Usuario autoriza en MP
  ↓ callback a /api/integrations/mercadopago/callback (URL real — verificada en MercadoPagoIntegrationController.java)
[Panel dueño → /owner/company-settings?tab=integrations] muestra: "Conectado a MP — {email_mp}" + botón "Desconectar"
  (la tab se llama "Cómo cobro" — id interno es "integrations" para que el callback OAuth funcione)
```

Casos borde:
- OAuth state inválido → 400 + mensaje criollo "El link expiró, intentá de nuevo"
- Webhook MP no llega → cobros quedan en estado PENDING + reintentar manual
- Usuario desconecta → cobros previos quedan, pero no se aceptan nuevos hasta reconectar

### 2.2 Conectar PayPal

```
[Panel dueño → Configuración → "Cómo cobro"] click "Conectar PayPal"
  ↓
[Modal PayPal Connect] explicación + link a developer.paypal.com con instrucciones paso-a-paso
  ↓ usuario copia 3 valores de PayPal y los pega en el modal:
    - Client ID (~60 chars)
    - Client Secret (~60 chars)
    - Webhook ID (UUID-like)
  Botón "Conectar PayPal" deshabilitado hasta los 3 campos válidos + aviso "Completá los 3 campos para habilitar"
  ↓ submit
[Panel dueño → /owner/company-settings?tab=integrations] muestra: "Conectado a PayPal" + opción "Desconectar"
```

**Selector LIVE/SANDBOX — UX-LOCK CEO 2026-05-10:** el modal de PayPal muestra un selector de entorno LIVE/SANDBOX **visible permanente**. SANDBOX es el default (para que Laura grabe video en modo seguro antes de cambiar a LIVE). Este selector existe en `PaypalConnect.jsx:8-10`. El externo debe dibujarlo en el modal.

Casos borde:
- Primera conexión cold start TLS handshake → ya resuelto con readTimeout=15s en `paypalRestTemplate` bean
- Credenciales inválidas → backend rechaza con 400 + mensaje criollo
- Webhook no configurado bien en PayPal Developer → cobros llegan pero no se confirman → owner llama soporte

---

## 3. Mi equipo (gestión profesionales/supervisores)

### 3.1 Invitar miembro al equipo

```
[Mi equipo] → botón "+ Invitar"
  ↓
[Modal Invitar] formulario (labels verificados contra InviteProfessionalModal.jsx — 2026-05-15):
  Título: "Invitar miembro al equipo" (si OWNER) / "Invitar Profesional" (si SUPERVISOR)
  - Email del profesional (placeholder: "profesional@ejemplo.com")
  - Mensaje personalizado (placeholder: "Escribe un mensaje personalizado para el profesional...")
  - ¿Qué rol tendrá esta persona? (solo visible para OWNER — supervisores no ven selector)
    Hint: "Podés seleccionar uno o ambos."
    □ Profesional — "Puede recibir turnos de clientes y gestionar su agenda."
    □ Supervisor — "Ayuda a gestionar el negocio sin atender clientes de forma obligatoria. Solo el dueño puede crear supervisores."
  - Botón "Enviar Invitación" deshabilitado hasta al menos 1 rol tildado
  - Mensaje si ninguno tildado: "Seleccioná al menos un rol."
  ↓ submit
Backend bifurca:
  Caso A (invitado YA tiene cuenta VINDA):
    Crear ProfessionalInvitation PENDING con targetRoles=['PROFESSIONAL','SUPERVISOR'] (o el subset elegido) → enviar notif in-app al invitado + email "Tenés una invitación"
    Invitado abre /invitaciones → ve la card → click "Aceptar" o "Rechazar"
    Si acepta: loop sobre targetRoles, crear UserRoleAssignment por cada uno, asociar a empresa
  Caso B (invitado NO tiene cuenta):
    Crear ProfessionalInvitation PENDING igual + enviar mail con CTA "Crear cuenta en VINDA" (link a /register?invitationToken=…)
    Invitado completa Register con ese email → post-registro, sistema detecta invitaciones pendientes y muestra notif inline "Tenés una invitación pendiente de {empresa}"
    Mismo flow accept/reject que Caso A
```

### 3.2 Auto-promoción dueño → profesional

```
[Mi equipo] → tarjeta del propio dueño → kebab (3 puntos)
  ↓
Menú: 
  Si dueño SIN perfil profesional: "Crear mi perfil profesional" + "Editar datos de la empresa"
  Si dueño CON perfil profesional: "Ver mi perfil profesional" + "Editar datos de la empresa" + "Dejar de ser profesional"
  Cero acciones destructivas sobre uno mismo (no aparece "Quitar rol Dueño" ni "Eliminar")
  ↓ click "Crear mi perfil profesional"
[Modal/Confirmación] "Esto te asigna el rol PROFESSIONAL en tu empresa. Podés recibir turnos y aparecer en el muro como profesional."
  ↓ confirmar
Backend agrega UserRoleAssignment(role=PROFESSIONAL, isIndependent=false) + crea ProfessionalProfile
[Mi equipo] tarjeta actualizada: dueño ahora con cartelitos textuales [Dueño] + [Profesional] (sin colores — decisión Eje A1)
+ Toast "Cerrá sesión y volvé a entrar para activar tus permisos profesionales"
```

### 3.3 Quitar rol Profesional/Supervisor a un miembro

```
[Mi equipo] → tarjeta de otro miembro → kebab
  ↓
Menú: "Ver perfil profesional" + "Quitar rol Profesional" + "Quitar rol Supervisor" + (separador) + "Quitar del equipo"
  ↓ click "Quitar rol Profesional"
[ConfirmDialog] "¿Quitar el rol Profesional a {nombre}? Sus turnos asignados pasan a estado UNASSIGNED y necesitás re-asignarlos."
  ↓ confirmar
Backend remueve UserRoleAssignment + reasigna turnos
[Mi equipo] tarjeta actualizada
```

---

## 4. Sucursales y Salas Virtuales

### 4.1 Crear sucursal física

```
[Mis Sucursales] → botón "+ Agregar Sucursal"
  ↓
[Modal Agregar Nueva Sucursal] formulario:
  - Nombre (obligatorio) — ej. "Sucursal Centro"
  - Dirección (obligatoria) — ej. "Av. Corrientes 1234"
  - Ciudad — ej. "CABA"
  - Provincia — ej. "Buenos Aires"
  - País — ej. "Argentina"
  - SIN checkbox "Sucursal Virtual" (eliminado — las virtuales se crean por separado)
  ↓ submit
[Mis Sucursales] tarjeta nueva en grid, expandible (mostrar/ocultar "salas internas" — consultorios, boxes)
```

### 4.2 Crear sala virtual

```
[Mis Sucursales] → botón separado "+ Crear Sala Virtual"
  ↓
[Modal Crear Sala Virtual] formulario:
  - Nombre (obligatorio) — ej. "Sala Online Laura"
  - Link de la sala * (Zoom, Meet, Teams) — OBLIGATORIO con asterisco rojo
    pattern: https://...
    helper: "Pegá el link de tu sala virtual"
  - SIN campos Dirección/Ciudad/Provincia/País (eliminados — virtuales no tienen ubicación física)
  ↓ submit
[Mis Sucursales] tarjeta nueva top-level (al mismo nivel que sucursales físicas) con badge "Sala Virtual" + link clicable
  NO expandible (sala virtual es la sala en sí, no contiene sub-salas)
```

### 4.3 Editar sucursal/sala existente

```
[Mis Sucursales] → tarjeta → botón "Editar"
  ↓
[Modal Editar Sucursal/Sala]:
  Si es sucursal física: campos dirección/ciudad/provincia/país editables
  Si es sala virtual: campo meetingUrl editable (para cambiar link de Zoom a Meet, por ejemplo)
  ↓ submit
Tarjeta actualizada
```

---

## 5. Reservar turno (cliente)

### 5.1 Reservar desde búsqueda pública

**Nota auth:** VINDA **NO permite guest checkout** — el usuario DEBE estar logueado para completar una reserva (`BookingLandingPage.jsx:24 — requiere login; si no hay sesión redirige con returnUrl`). Los muros y la búsqueda pública son accesibles sin login, pero al intentar reservar se muestra hint de auth y se redirige a `/login?returnUrl=...` o `/register?returnUrl=...`.

```
[Landing] → click "Buscar profesional"
  ↓
[Búsqueda pública] grid de empresas/profesionales con filtros (rubro, ubicación, precio, modalidad online/presencial)
  ↓ click sobre card profesional o empresa
[Muro empresa] o [Muro profesional independiente] — ver §6 abajo
  ↓ click sobre servicio
  Si usuario NO está logueado:
    → hint visible + redirige a /login?returnUrl=... o /register?returnUrl=...
    → post-login, vuelve al muro con el flujo preservado
  Si usuario SÍ está logueado:
[Selector horario] calendario + slots disponibles agrupados por sucursal
  ↓ click sobre slot
[Confirmar reserva]:
  Resumen: profesional + servicio + horario + sucursal + precio
  Selector método pago (si la empresa tiene MP + PayPal conectados, mostrar ambos)
  Botón "Pagar y reservar"
  ↓ submit
Redirect a MP / PayPal para pagar
  ↓ callback exitoso
[Confirmación] "Turno confirmado para {fecha} a las {hora}"
  + link Zoom/Meet si es sala virtual + Add to Calendar + WhatsApp share
[Email confirmación] con link sala virtual si aplica + link cancelar
```

### 5.2 Reservar desde panel cliente (Nuevo turno)

```
[Header global → botón "Nuevo turno"]
  ↓
[Pantalla /turnos/nuevo] (NO desplegable inline, pantalla completa):
  Buscador grande arriba: input "Buscar profesional, empresa o servicio…"
  Al escribir, filtra y muestra resultados como cards
  ↓ click sobre resultado
Mismo flow que §5.1 desde [Selector horario]
```

---

## 6. Muros públicos (perfil empresa / profesional independiente)

### 6.1 Muro empresa

```
[Página /companies/:id]  ← URL real (IDs numéricos, no slugs de texto)
  Estructura:
  - Topbar global (logo VINDA + login si no está logueado)
  - Hero ilustrado 240px (background SVG corporativo + gradient overlay)
  - Header empresa: logo cuadrado + nombre empresa + tagline + rating dorado + botones (Reservar primario + íconos secundarios: compartir WA, ver mapa)
  - Stat pills horizontales: cantidad profesionales, sucursales, servicios, antigüedad, rating
  - Tabs sticky bajo topbar: Equipo / Servicios / Sucursales / Reseñas
    Tab Equipo: cards de profesionales (ProfessionalWallDTO — avatar + nombre primer nombre + bio snippet + servicios que brinda)
    Tab Servicios: lista de servicios con precio (multi-currency si aplica)
    Tab Sucursales: cards de sucursales físicas + sala virtual
    Tab Reseñas: lista de reseñas reales (con permiso) o placeholders en DESIGN
  - Footer: datos fiscales + Privacy/Terms/Cookies links
```

### 6.2 Muro profesional independiente (Diego Ruiz en el guión)

```
[Página /professionals/:id]  ← URL real (IDs numéricos, no slugs de texto)
  Estructura (variante C del audit — base coherente con muro empresa + hero distintivo):
  - Topbar global igual
  - Hero ilustrado 240px (similar al empresa)
  - Header profesional: avatar CIRCULAR grande 132px (solapa el hero con margin-top negativo) + nombre persona + verified badge + tagline + rating dorado + botones (Reservar + share)
  - Stat pills: clases dictadas, alumnos activos, antigüedad, rating
  - Tabs scrollables sticky bajo topbar: Información / Servicios / Reseñas / Disponibilidad
    Tab Información: bio larga + idiomas + especialización
    Tab Servicios: lista propia (sin sub-grupo por sucursal)
    Tab Reseñas: similar a empresa
    Tab Disponibilidad: agenda visual o lista de slots próximos
  - Footer igual que empresa
```

**Diferencia clave entre los 2 muros:** logo cuadrado vs avatar circular grande + presencia/ausencia de tab "Equipo" y "Sucursales".

---

## 7. Sesiones virtuales

Cuando un turno se agenda en una sala virtual:
```
Backend genera Appointment con branch.isVirtual=true + meetingUrl heredado de Branch
Email confirmación contiene el link Zoom/Meet/Teams/Jitsi/Whereby
Tarjeta del turno (cliente + profesional + dueño) muestra botón "Unirse a sesión virtual" que abre meetingUrl en nueva pestaña
Si el dueño/profesional cambia el meetingUrl de la sala (edit):
  → turnos FUTUROS heredan el nuevo link
  → turnos PASADOS conservan el link viejo (guardado en Appointment)
```

NO se integra con Zoom API en V1.0 — el owner pega el link manualmente.

**Lista blanca de proveedores aceptados por MeetingUrlValidator.java:**
- `zoom.us` + subdominios `*.zoom.us`
- `meet.google.com`
- `teams.microsoft.com` + subdominios `*.teams.microsoft.com`
- `meet.jit.si`
- `whereby.com` + subdominios `*.whereby.com`

El externo usa solo estos proveedores en sus ejemplos. Links de Google Meet en el guión ficticio: OK. Otros dominios (Discord, Skype, etc.) son rechazados por el backend.

---

## 8. Chat cliente↔sucursal

```
[Panel cliente → ícono "Chats" en header global]
o
[Panel dueño/profesional/supervisor → ícono "Chats" en header global]
  ↓
[ChatSystem] lista de salas a la izquierda + ventana de mensajes a la derecha
  Cliente: ve UN chat por cada sucursal con la que interactúa (similar a WhatsApp Business por local)
  Dueño/Supervisor: ve chats agrupados por sucursal — solo accede a chats de la sucursal en la que está parado contextualmente
  ↓ click sobre conversación
[Ventana mensajes] threading simple con timestamps + unread badges
```

Notificación nuevo mensaje: campanita header + toast in-app + email opcional (configurable).

---

## 9. Notificaciones in-app

```
[Header global → campanita] click
  ↓
[Panel desplegable] lista de notificaciones recientes:
  - "Camila S. confirmó su turno del Viernes 15/05 a las 14:30" (appointment_confirmed)
  - "Recibiste $35.000 ARS de Mateo Á." (payment_received)
  - "Nuevo mensaje de Joaquín F. en Recoleta" (chat_message)
  - "Tu plan VINDA Pro se renueva en 5 días" (plan_reminder)
  - "Camila Ruiz aceptó tu invitación como Profesional" (invitation_accepted)
  - "Tenés una invitación pendiente de Espacio Mente Plena para ser Supervisor" (invitation_received)
  Cada item: avatar + texto + timestamp relativo + acción CTA
  Botón "Ver todas" → página completa
```

Estados: no leído (negrita + indicador), leído (gris). Click marca como leído.

---

## 10. Cobros / Caja del dueño

```
[Panel dueño → Cobros / Caja]
  Vista resumen:
  - KPI grande: "Cobrado hoy: $42.000 ARS + $50 USD"
  - KPI: "Pendientes: 3 turnos sin cobrar"
  - Filtro por sucursal / profesional / fecha
  Lista de cobros:
    Card por cobro: cliente + servicio + horario + método (MP/PayPal/efectivo) + estado (pagado/pendiente/cancelado) + monto
  ↓ click sobre cobro
[Detalle cobro] info completa + acciones (descargar comprobante, reembolsar si aplica)
```

---

## 11. Billing / Plan VINDA (suscripción del dueño)

```
[Panel dueño → Billing]
  Card grande: "Plan actual: Pro · $X por mes · Próximo cobro: 15/06"
  CTAs: "Cambiar plan" + "Ver historial de pagos" + "Cancelar suscripción"
  Lista de pagos VINDA: fecha + monto + estado
  Banner aclaratorio: "Tu suscripción VINDA es independiente de los cobros que hacés a tus clientes (MP/PayPal). Para conectar medios de pago a tus clientes, andá a [Configuración → Pagos](/owner/billing#metodo-de-pago)"
```

---

## 12. Calificar turno (post-atención)

```
[Email post-turno] "¿Cómo fue tu sesión con {profesional}?"
  ↓ click sobre estrellas (1-5)
[Página /calificar/{appointment-id}] formulario rating + textarea opcional + submit
  ↓
[Confirmación] "Gracias por tu opinión"
Backend asocia la review al ProfessionalProfile y al CompanyProfile (si aplica)
```

Review aparece en muro empresa/profesional. Solo se permite calificar 1 vez por turno. Reviews moderadas (filtro insultos, marcar inapropiadas).

---

## 13. JWT stale post-cambio de rol

Cuando el dueño se auto-promociona como profesional (o acepta una invitación con nuevo rol), el JWT actual del cliente ya no incluye el nuevo rol. El backend emite un nuevo JWT pero el cliente puede tener el viejo en memoria.

```
[Mi equipo] → dueño hace click "Crear mi perfil profesional" → confirma
Backend agrega UserRoleAssignment(PROFESSIONAL) + crea ProfessionalProfile
Frontend recibe respuesta OK
Toast visible: "¡Listo! Ya sos parte del equipo como profesional. Cerrá sesión y volvé a entrar para acceder a tu agenda."
(copy real de OwnerSelfEnrollButton.jsx:49)
```

El externo dibuja el toast de re-login con ese copy exacto. El panel profesional NO está disponible hasta que el usuario cierre y vuelva a entrar.

---

## 14. Suspensión por vencimiento de trial (TrialExpiryScheduler)

```
[Día 31 del trial, 02:00 AM] TrialExpiryScheduler corre automáticamente
  Si la empresa no tiene pago registrado: Company.subscriptionStatus → SUSPENDED
  ↓
[Próximo intento de acceso del owner a /api/owner/**]
  Backend: SuspensionGate filter detecta SUSPENDED → 403
  Frontend: redirige a pantalla de suspensión "Tu período de prueba venció"
  + CTA "Suscribirte a VINDA" → /owner/billing
  + CTA "Contactar soporte"
```

El externo dibuja la pantalla de suspensión como estado explícito del dashboard dueño (no un modal — pantalla completa reemplazando el dashboard). Desde Billing el owner puede reactivar eligiendo un plan y completando el pago.

---

## 15. Onboarding AI conversacional (OnboardingAIPage)

Existe `pages/owner/OnboardingAIPage.jsx` — una pantalla de onboarding guiado por IA conversacional para configurar la empresa paso a paso vía chat.

```
[Step 5 del wizard (SuccessStep)] → CTA "Configurar con AI" O auto-redirect
  ↓
[OnboardingAIPage] chat UI conversacional
  Asistente pregunta: tipo de negocio, servicios principales, horarios habituales, profesionales
  El owner responde en lenguaje natural
  El asistente configura: crea servicios, sugiere disponibilidades, configura slots
  ↓ completado o skip
[Dashboard dueño] con configuración básica cargada
```

El externo dibuja OnboardingAIPage como una pantalla de chat (similar a ChatSystem pero sin historial previo, contexto onboarding). Es load-bearing para el bloque 04 del DESIGN.

---

## 16. Manejo de errores de pago (cliente reservando)

```
Escenario A — usuario cancela en MP/PayPal:
  ↓ callback con status=cancelled
  [Pantalla] "No completaste el pago. Tu reserva quedó pendiente." + CTA "Intentar de nuevo" + CTA "Cancelar reserva"

Escenario B — error de red:
  ↓ timeout / no response del gateway
  [Pantalla] "Hubo un problema con el pago. Intentá de nuevo en unos minutos." + CTA retry + CTA soporte

Escenario C — pago rechazado (fondos insuficientes, tarjeta rechazada):
  ↓ callback con status=rejected
  [Pantalla] "El pago fue rechazado. Verificá los datos de tu método de pago." + CTA "Cambiar método" + CTA "Reintentar"

En todos los casos: el turno NO queda confirmado hasta cobro exitoso.
```

El externo dibuja estos 3 estados de error como variantes de la pantalla de confirmación de reserva.

---

## 17. Flujo profesional independiente (isIndependent=true)

```
[Landing] → click "Registrate gratis" → [Register] → consumer
  ↓ (opcional: usuario elige ser profesional independiente desde su panel)
[Panel usuario] → menú "Crear mi perfil profesional independiente"
  ↓
Backend crea ProfessionalProfile con isIndependent=true (sin empresa asociada)
[Mi perfil profesional] editable: bio, especialidades, servicios, disponibilidad, foto
  ↓ activar muro público
[Muro público /professionals/:id] visible para búsqueda pública
  → cliente puede reservar directamente con el profesional
  → el profesional gestiona su agenda desde el panel profesional (sin panel dueño)
```

Medio de pago del profesional independiente: conecta PayPal O MP igual que un dueño, pero desde su configuración personal (no de empresa). Los cobros van directamente a su cuenta.

El externo dibuja el muro del profesional independiente según el caso Diego Ruiz del guión.

---

*Sentinel: FLUJOS_CRITICOS_VINDA_2026_05_14_INIT*
*Actualizado: 2026-05-15 — correcciones meta-análisis adversarial + votos CEO Q1_META..Q4_META*

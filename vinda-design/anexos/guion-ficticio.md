# Guión ficticio congruente — VINDA DESIGN

**Propósito:** que todos los bloques del externo usen los **mismos nombres, números y datos**, así VINDA DESIGN se siente como un producto vivo (no como 10 mocks desconectados). Los datos son **100% ficticios** — congruencia INTERNA de DESIGN, no con vinda.app real. Cuando integremos a vinda.app, los reemplazamos por reales.

**Reglas para el externo:**
- Usar exclusivamente los datos de este guion para todos los HTML.
- Si necesita un dato nuevo (ej. un cliente más), agregarlo a este guion en el `<!-- ENTREGA -->` y reusarlo.
- NUNCA mezclar nombres del guion con inventados ad-hoc.

---

## 1. Empresa principal (caso muro empresa + panel dueño)

**Nombre:** Espacio Mente Plena
**Razón social:** Espacio Mente Plena DEMO S.A.S. _(sufijo "DEMO" para identificación inequívoca como ficticia)_
**CUIT ficticio:** 30-71456789-3 _(checksum intencionalmente erróneo — verificado 2026-05-15, no corresponde a contribuyente real. NO "corregir".)_
**Domicilio:** Av. Santa Fe 9999, 5° Piso, CABA, Argentina
**Régimen fiscal:** Responsable Inscripto
**Sitio:** vinda.app/companies/espacio-mente-plena _(rutas reales del producto: /companies/:id, no slugs)_
**Antigüedad ficticia:** desde Marzo 2024 (2 años en VINDA)
**Rating ficticio:** 4.9 (327 reseñas)
**Rubro:** Salud Mental / Psicología

### Logo / identidad visual
- Color primario: navy `#0f3a5a` (VINDA token, sin custom)
- Logo: ícono lucide `brain-circuit` o `sparkles` + texto "Espacio Mente Plena" (nombre empresa, NO el nombre personal de la dueña)
- Tagline público: "Psicología consciente · Online & Presencial"

### Sucursales ficticias (3)

| Nombre | Dirección | Modalidad |
|--------|-----------|-----------|
| Online | (virtual, sin dirección) | 100% sesiones virtuales Zoom/Meet |
| Recoleta | Av. Santa Fe 9999, 5° Piso, CABA | Presencial |
| Belgrano | Av. Cabildo 9876, 2° A, CABA | Presencial 2 días/sem |

### Profesionales ficticios (4 — la dueña es uno de ellos)

| Nombre | Rol | Avatar (inicial) | Bio corta |
|--------|-----|------------------|-----------|
| Sofía Robles | Dueño + Profesional | SR | Psicóloga clínica · 12 años de experiencia · Habla ES/EN/PT |
| Martín Sosa | Supervisor | MS | Coordinador clínico · 8 años · Ex hospital Italiano |
| Camila Ruiz | Profesional | CR | Psicóloga clínica · 5 años · TCC |
| Tomás Bermúdez | Profesional | TB | Psicólogo clínico · 3 años · Especializado en ansiedad |

(Para Mi equipo: Sofía Robles aparece marcada `[Dueño]`, Martín `[Supervisor]`, Camila y Tomás `[Profesional]`. Cartelitos textuales sin colores, per Eje A1.)

### Servicios ficticios (6)

| Nombre | Duración | Precio ARS | Precio USD | Modalidad |
|--------|----------|-----------|-----------|-----------|
| Sesión individual | 50 min | $35.000 | $35 | Online + Presencial |
| Sesión de pareja | 75 min | $55.000 | $55 | Online + Presencial |
| Sesión familiar | 90 min | $70.000 | $70 | Presencial |
| Terapia infantil | 45 min | $30.000 | $30 | Presencial |
| Primera consulta | 60 min | $25.000 | $25 | Online + Presencial |
| Workshop grupal | 120 min | $20.000 / persona | $20 / persona | Online |

Notas para el externo:
- Multi-currency: cuando hay precio en USD, mostrar AMBAS monedas (ej. "$35.000 ARS / $35 USD") en panel cobro.
- Algunos servicios solo presencial — el selector debe filtrar por modalidad.

### Métricas ficticias (para landing / dashboard / muro empresa)

- Turnos atendidos en total: 1.847
- Clientes activos: 423
- Tasa de re-agendamiento: 78%
- Rating: 4.9 / 327 reseñas
- Ingresos último mes (panel dueño dashboard): $5.420.000 ARS + $2.150 USD
- Próximos 7 días: 38 turnos agendados

---

## 2. Profesional independiente (caso muro profesional independiente)

**Nombre:** Diego Ruiz
**Tipo:** Profesional independiente sin empresa registrada
**Avatar (inicial):** DR
**Rubro:** Educación / Idiomas (profesor de inglés)
**Bio:** Profesor de inglés · Certificado Cambridge CPE · 7 años enseñando online
**Sitio:** vinda.app/professionals/diego-ruiz _(rutas reales del producto: /professionals/:id, no slugs)_
**Modalidad:** 100% online (Zoom)
**Idiomas que enseña:** Inglés (todos los niveles), francés básico
**Antigüedad ficticia:** desde Septiembre 2024 (1 año + 8 meses en VINDA)
**Rating ficticio:** 4.8 (94 reseñas)

### Servicios ficticios (3)

| Nombre | Duración | Precio | Modalidad |
|--------|----------|--------|-----------|
| Clase individual | 60 min | $18.000 ARS | Online |
| Pack 4 clases | 4 × 60 min | $65.000 ARS | Online |
| Preparación examen Cambridge | 90 min | $28.000 ARS | Online |

### Métricas ficticias

- Clases dictadas en total: 612
- Alumnos activos: 38
- Rating: 4.8 / 94 reseñas
- Próximos 7 días: 14 clases agendadas

**Nota de nombre:** "Marenghini" (apellido anterior) fue reemplazado por "Ruiz" — nombre más genérico, menor riesgo de impersonation.

---

## 3. Clientes ficticios (5, para vista cliente + reseñas + chats)

| Nombre | Email ficticio | Avatar (inicial) | Caso de uso |
|--------|---------------|------------------|-------------|
| Camila Suárez | camila.suarez@example.com | CS | Cliente recurrente Espacio Mente Plena (sesión individual) |
| Mateo Álvarez | mateo.alvarez@example.com | MA | Cliente nuevo Espacio Mente Plena (primera consulta) |
| Valentina Pérez | vale.perez@example.com | VP | Cliente Diego Ruiz (pack 4 clases inglés) |
| Joaquín Ferrari | joaquin.ferrari@example.com | JF | Cliente Espacio Mente Plena (terapia de pareja con Camila) |
| Lucía Mendoza | lucia.mendoza@example.com | LM | Cliente internacional, paga en USD (Sofía Robles, sesión virtual) |

---

## 4. Reseñas ficticias (para muro empresa + muro profesional + perfil profesional)

### Muro Espacio Mente Plena

> "Sofía es excelente, me ayudó muchísimo a manejar mi ansiedad. Recomendado 100%." — Camila S. · 5★ · Hace 2 semanas

> "Las sesiones online son muy cómodas, Camila es muy profesional y empática." — Joaquín F. · 5★ · Hace 1 mes

> "Vine para una consulta inicial y la atención fue impecable desde la recepción hasta la sesión." — Mateo Á. · 5★ · Hace 3 días

### Muro Diego Ruiz

> "Diego es muy paciente y las clases son dinámicas. Aprobé el FCE en 8 meses." — Valentina P. · 5★ · Hace 1 semana

> "Profesor flexible con horarios, ideal para gente que trabaja. Recomendado." — (cliente ficticio extra) · 5★

---

## 5. Datos para landing / hero

**Hero copy — UX-LOCK REAL (Q3_META=A, CEO 2026-05-15). El externo usa estos valores exactos:**
- **Tagline:** `"La plataforma que facilita la gestión de tu agenda"` _(UX-LOCK CEO 2026-04-08, `LandingPage.jsx:445-446`. No modificar sin aprobación CEO.)_
- **CTA primario:** `"Registrate gratis"` _(UX-LOCK CEO, `LandingPage.jsx:429/465`. Single unified CTA — NO agregar CTA secundario "Ver cómo funciona" en el hero. El UX-LOCK dice CTA unificado.)_
- **CTA secundario en hero:** NO incluir. Si el externo quiere un segundo CTA en otra sección de la landing (no el hero), es decisión suya pero debe marcarlo en `<!-- ENTREGA -->`.

**Stats hero — NO numéricas (UX-LOCK CEO 2026-04-09). El externo usa claims honestos sin números fabricados:**
- `"Recepcionista AI por WhatsApp (Claude)"` _(tipo MessageCircle icon)_
- `"Reservas online las 24 hs"` _(tipo Globe icon)_
- `"Configurá tu agenda en minutos"` _(tipo Clock icon)_

_(UX-LOCK: stats verificadas en `LandingPage.jsx:315-319`. CEO aprobó que sean no-numéricas — no "1.200 profesionales", no "47.000 turnos". Si el externo quiere agregar stats numéricas en otra sección de la landing (testimonios, social proof), las marca en `<!-- ENTREGA -->` con caption "(datos de ejemplo)" visible.)_

**Instrucción al externo sobre datos de ejemplo:** si el externo incluye métricas numéricas en CUALQUIER sección (no solo el hero), debe agregar caption visible `(datos de ejemplo)` según UX-LOCK CEO. Ejemplo: si pone "1.200 profesionales usan VINDA", agregar nota "(datos de ejemplo)" debajo.

---

## 6. Notificaciones ficticias (panel desplegable)

_Nota de fechas: 15/05/2026 = VIERNES. 16/05/2026 = SÁBADO. Verificado 2026-05-15._

- "Camila S. confirmó su turno del Viernes 15/05 a las 14:30" (hace 5 min) — tipo `appointment_confirmed`
- "Recibiste $35.000 ARS de Mateo Á." (hace 1 hora) — tipo `payment_received`
- "Nuevo mensaje de Joaquín F. en Recoleta" (hace 2 horas) — tipo `chat_message`
- "Tu plan VINDA Pro se renueva en 5 días" (hace 1 día) — tipo `plan_reminder`
- "Camila Ruiz aceptó tu invitación como Profesional" (hace 2 días) — tipo `invitation_accepted`

---

## 7. Chat ficticio (caso muestra Recoleta)

**Conversación entre Joaquín Ferrari (cliente) y Recoleta (sucursal Espacio Mente Plena):**

```
Joaquín · 13:42
Hola, ¿está disponible para mover mi turno del jueves al viernes?

Sofía Robles · 13:48
Hola Joaquín, sí, te paso a las 15:00 del sábado 16/05. ¿Te queda bien?

Joaquín · 13:50
Perfecto, gracias!

Sofía Robles · 13:51
Listo, ya está cambiado. Te llega la confirmación al mail.
```

---

## 8. Datos fiscales ficticios (para footer + factura)

- Razón social: Espacio Mente Plena DEMO S.A.S.
- CUIT: 30-71456789-3 _(checksum intencionalmente erróneo — no corresponde a contribuyente real. NO "corregir".)_
- Domicilio fiscal: Av. Santa Fe 9999, 5° Piso, CABA
- IVA: Responsable Inscripto
- Ingresos Brutos: 901-456789-3
- Inicio actividades: 03/2024

**Nota para el externo:** estos datos van en el footer del muro empresa Y al final del comprobante de pago ficticio. NO inventar otros. Todos los datos son intencionalmente ficticios — el sufijo "DEMO" y el CUIT erróneo son para evitar que cualquier dato coincida con una entidad real.

---

## 9. Tokens "gold" para rating (extensión del externo, no en VINDA actual)

El HTML `profesional muro.html` del externo agregó tokens para el rating dorado:
- `--gold-dark: #7a5810`
- `--gold-mid: #a87f1c`
- `--gold-light: #dfba65`
- `--gold-deep: #5a4108`

Se usan en `.muro-tagline-rating` (rating "4.9 ★"). Cuando integremos a vinda.app, se suman a `frontend/src/styles/tokens.css`. Mientras tanto, el externo los puede seguir usando.

---

*Sentinel: GUION_FICTICIO_DESIGN_2026_05_14_INIT*

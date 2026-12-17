# Smoke Test — VINDA Mobile

Checklist para verificar que la app funciona en Android (emulador/físico) e iOS (físico/cloud).
Ejecutar después de cada cambio significativo.

**Prerequisitos:**
- Backend corriendo en `localhost:8080` (o IP accesible)
- `mobile/.env` con `EXPO_PUBLIC_API_URL=http://TU_IP:8080`
- Expo dev server: `npm start` en `mobile/`

---

## 1. Auth

| # | Test | Android | iOS | Notas |
|---|------|---------|-----|-------|
| 1.1 | App abre sin crash, muestra pantalla de login | [ ] | [ ] | Splash → login |
| 1.2 | Login con email/contraseña válidos funciona | [ ] | [ ] | Debe redirigir a Home |
| 1.3 | Login con credenciales inválidas muestra error | [ ] | [ ] | Alert "No se pudo iniciar sesión" |
| 1.4 | Registro de cliente nuevo funciona | [ ] | [ ] | Redirige a Home |
| 1.5 | Teclado no tapa inputs en login | [ ] | [ ] | KeyboardAvoidingView |
| 1.6 | Teclado no tapa inputs en registro | [ ] | [ ] | Especialmente en iPhone con notch |
| 1.7 | Cerrar sesión funciona y vuelve a login | [ ] | [ ] | Desde Home > "Cerrar sesión" |
| 1.8 | Session persist: cerrar app y reabrir mantiene login | [ ] | [ ] | SecureStore |

## 2. Home (Cliente)

| # | Test | Android | iOS | Notas |
|---|------|---------|-----|-------|
| 2.1 | Muestra "Hola, [nombre]" con nombre correcto | [ ] | [ ] | |
| 2.2 | Si tiene turnos: muestra "Próximo turno" card | [ ] | [ ] | |
| 2.3 | Si no tiene turnos: muestra empty state con "Sacar turno" | [ ] | [ ] | |
| 2.4 | Pull-to-refresh funciona | [ ] | [ ] | |
| 2.5 | Campana de notificaciones visible | [ ] | [ ] | Con badge si hay no leídas |
| 2.6 | Tap en campana → abre notificaciones | [ ] | [ ] | |
| 2.7 | Tap en card de turno → abre detalle | [ ] | [ ] | |

## 3. Turnos (Cliente)

| # | Test | Android | iOS | Notas |
|---|------|---------|-----|-------|
| 3.1 | Tab "Turnos" muestra lista | [ ] | [ ] | Con turnos del usuario |
| 3.2 | Tap en turno → detalle con info completa | [ ] | [ ] | Profesional, empresa, fecha, hora |
| 3.3 | Cancelar turno funciona | [ ] | [ ] | Confirmación + actualización |
| 3.4 | Pull-to-refresh en lista de turnos | [ ] | [ ] | |

## 4. Búsqueda y Reserva

| # | Test | Android | iOS | Notas |
|---|------|---------|-----|-------|
| 4.1 | Tab "Buscar" abre pantalla de búsqueda | [ ] | [ ] | |
| 4.2 | Buscar con texto devuelve resultados | [ ] | [ ] | Empresas, profesionales |
| 4.3 | Tap en empresa → detalle con sucursales | [ ] | [ ] | |
| 4.4 | Tap en sucursal → servicios disponibles | [ ] | [ ] | |
| 4.5 | Seleccionar servicio → ver disponibilidad | [ ] | [ ] | Calendario + slots |
| 4.6 | Seleccionar slot → confirmar reserva | [ ] | [ ] | |
| 4.7 | Reserva exitosa → muestra confirmación | [ ] | [ ] | |

## 5. Perfil (Cliente)

| # | Test | Android | iOS | Notas |
|---|------|---------|-----|-------|
| 5.1 | Tab "Perfil" muestra datos del usuario | [ ] | [ ] | |
| 5.2 | Editar datos y guardar funciona | [ ] | [ ] | Nombre, teléfono |

## 6. Profesional

| # | Test | Android | iOS | Notas |
|---|------|---------|-----|-------|
| 6.1 | Login como profesional → muestra Agenda | [ ] | [ ] | Tabs: Agenda, Clientes, Horarios, Más |
| 6.2 | Agenda muestra turnos del día | [ ] | [ ] | |
| 6.3 | Tap en turno → detalle con acciones | [ ] | [ ] | Confirmar, Asistencia, No-show, Pago |
| 6.4 | Confirmar turno funciona | [ ] | [ ] | |
| 6.5 | Registrar pago funciona | [ ] | [ ] | Alert con selector de método |
| 6.6 | Cancelar turno funciona | [ ] | [ ] | |

## 7. Notificaciones

| # | Test | Android | iOS | Notas |
|---|------|---------|-----|-------|
| 7.1 | Lista de notificaciones carga | [ ] | [ ] | |
| 7.2 | Marcar como leída (tap) funciona | [ ] | [ ] | Dot desaparece |
| 7.3 | "Marcar todas leídas" funciona | [ ] | [ ] | |
| 7.4 | Pull-to-refresh en notificaciones | [ ] | [ ] | |

## 8. UX / Visual

| # | Test | Android | iOS | Notas |
|---|------|---------|-----|-------|
| 8.1 | Safe areas respetadas (notch, barra nav) | [ ] | [ ] | Especialmente iPhone |
| 8.2 | Tabs se ven correctamente en ambas plataformas | [ ] | [ ] | |
| 8.3 | Fonts legibles en tamaño accesible | [ ] | [ ] | |
| 8.4 | Colores primarios (#6C47FF) consistentes | [ ] | [ ] | |
| 8.5 | ScrollView funciona con contenido largo | [ ] | [ ] | |
| 8.6 | No hay overflow horizontal en ninguna pantalla | [ ] | [ ] | |
| 8.7 | App funciona en modo oscuro del SO | [ ] | [ ] | userInterfaceStyle: automatic |

---

## Notas por plataforma

### Android — Puntos de atención
- `KeyboardAvoidingView` con `behavior="height"` puede necesitar ajustes
- `RefreshControl colors` funciona solo en Android (en iOS se ignora, usa tintColor)
- El emulador con perfil Samsung (1080x2400, 421 dpi) es representativo del S21/S23
- En emulador: la IP del backend es `10.0.2.2:8080`; en físico: la IP de la PC en la red

### iOS — Puntos de atención
- Safe areas críticas: notch (iPhone X+), Dynamic Island (iPhone 14 Pro+), home indicator
- `SecureStore` usa Keychain — funciona en Expo Go
- Teclado en iOS empuja el contenido distinto que en Android
- Sin simulador en Windows; solo iPhone físico + Expo Go, o servicio cloud

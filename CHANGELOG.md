# CHANGELOG — VINDA

---

## [Sprint 3 — Auditoría y correcciones] — Febrero 2026

### Correcciones de bugs confirmados en código

#### Backend

**[P0] `ClientStrike.java` — `resetStrikes()` no reseteaba `noShowCount`**
- **Problema:** Al resetear los strikes de un cliente (manual o automáticamente), el contador `noShowCount` quedaba con el valor anterior. Luego de un reset, el cliente podía tener `strikeCount=0` pero `noShowCount=3`, dejando los datos en estado inconsistente.
- **Fix:** Se agrega `noShowCount = 0` dentro del método `resetStrikes()`.
- **Archivo:** `model/entity/ClientStrike.java`

**[P0] `ProfessionalController.java` — flujo de `markNoShow` corrupto**
- **Problema:** El flujo era: `setStatus(NO_SHOW)` → `cancel("No se presentó", false)` → `setStatus(NO_SHOW)`. La llamada a `cancel()` en el medio sobreescribía el status a `CANCELLED` y además seteaba `cancelledAt`, `cancellationReason` y `cancelledWithinPolicy=false` en un turno que no es una cancelación, contaminando el registro.
- **Fix:** Se elimina la llamada a `cancel()`. Se setea directamente `status=NO_SHOW`, `cancelledAt` y `cancellationReason` de forma limpia.
- **Archivo:** `controller/professional/ProfessionalController.java`

**[P0] `AppointmentGenerationServiceImpl.java` — `findAll()` cargaba toda la tabla**
- **Problema:** Dos métodos de detección de conflictos (`detectProfessionalConflicts` en generación de lote y generación individual) llamaban `appointmentRepository.findAll()` y luego filtraban en Java. Con miles de turnos esto causa OutOfMemoryError o timeouts graves.
- **Fix:** Se agregaron dos métodos específicos al repositorio: `findByProfessionalInOtherRoomsAndDateRange()` y `findByProfessionalInOtherRoomsOnDate()` con queries JPQL filtradas por profesional, empresa, sala excluida y rango de fechas. Se reemplazan los `findAll()` por estas queries.
- **Archivos:** `repository/AppointmentRepository.java`, `service/impl/AppointmentGenerationServiceImpl.java`

**[P0] `UnifiedSearchServiceImpl.java` — `findAll()` sin filtro en búsqueda de profesionales**
- **Problema:** `searchProfessionals()` llamaba `professionalProfileRepository.findAll()`, cargando todos los perfiles incluyendo los de cuentas desactivadas.
- **Fix:** Se agrega el método `findAllWithActiveAccount()` al repositorio, que filtra `userAccount.isActive = true`. Se usa en lugar de `findAll()`.
- **Archivos:** `repository/ProfessionalProfileRepository.java`, `service/impl/UnifiedSearchServiceImpl.java`

**[P0] `ProfessionalAbsenceServiceImpl.java` — `findAll()` en cron job**
- **Problema:** `processPendingAbsenceCancellations()` llamaba `absenceRepository.findAll()` y aplicaba 4 filtros en memoria. El cron se vuelve más lento con cada ausencia histórica que se acumula.
- **Fix:** Se agrega `findTimedOutAbsences(cutoff, today)` al repositorio con query JPQL que filtra directamente en DB. Se elimina el bloque `findAll().stream().filter(...)`.
- **Archivos:** `repository/ProfessionalAbsenceRepository.java`, `service/impl/ProfessionalAbsenceServiceImpl.java`

**[P1] `WaitlistServiceImpl.java` — `expiresAt` en notificación sin fecha**
- **Problema:** `buildOfferData()` formateaba `expiresAt` con el patrón `HH:mm`, enviando solo la hora (ej: "14:30") sin la fecha. El cliente recibía una notificación diciendo "la oferta expira a las 14:30" sin saber qué día.
- **Fix:** Se agrega `DATETIME_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm")` y se usa para `expiresAt`.
- **Archivo:** `service/impl/WaitlistServiceImpl.java`

#### Frontend

**[P0] `ScheduleChangeRequestModal.jsx`, `RoomAssignmentNotification.jsx`, `OwnerChangeRequestsPanel.jsx` — toasts silenciosos**
- **Problema:** Los tres archivos importaban `showToast` desde `utils/toast.js`. Sin embargo, `App.jsx` solo inicializa `showToast` de `utils/showToast.js` (con `initShowToast`). El `initToast` de `utils/toast.js` nunca se llama, por lo que `setToasts` queda `null` y todos los toasts de esos tres componentes fallan silenciosamente — el usuario no recibe ningún feedback visual.
- **Fix:** Se corrige el import en los tres archivos: `import { showToast } from '../../utils/toast'` → `import { showToast } from '../../utils/showToast'`.
- **Archivos:** `components/professional/ScheduleChangeRequestModal.jsx`, `components/professional/RoomAssignmentNotification.jsx`, `components/owner/OwnerChangeRequestsPanel.jsx`

---

## [Sprint 3 — Implementación] — Febrero 2026

### Features implementadas (ver ROADMAP para specs completas)

- **#20** Límites de cancelación en días hábiles (`useBusinessDays`, `timezone` en `StrikePolicy`)
- **#21** Máximo de cambios por turno (`changesCount`, `maxChangesBeforeStrike`, strike automático en `RescheduleAppointmentCommand`)
- **#27** No-show conectado a strikes (`PATCH /api/professional/appointments/{id}/no-show`, `noShowCount` en `ClientStrike`, `addNoShowStrike()`)
- **#23** Ausencia profesional (`ProfessionalAbsence`, notificaciones @Async, cron de cancelación automática a 24h, integración con generador de turnos)

---

## [Sprint 2 — Implementación] — Enero-Febrero 2026

### Features implementadas

- **#4** Recordatorios automáticos (`NotificationReminderConfig`, cron, múltiples intervalos)
- **#6** Turno de emergencia (`EmergencyBookingService`, surcharge, `EMERGENCY_PENDING`)
- **#10** Muro de empresa (`CompanyWallUpdate`, posts en perfil público)
- **#15/#16** Waitlist FIFO con timeout de 2h (`Waitlist`, `WaitlistService`, cron de expiración)
- **#28** Feriados con Jollyday + Nager.Date fallback (`CompanyHolidayConfig`)
- Company Settings: página unificada de configuración

---

## [Sprint 1 — Implementación] — Enero 2026

### Features implementadas

- **#1** Servicios con asignación profesional (reemplazó sistema de aptitudes)
- **#2** Favoritos para empresas y profesionales
- **#3** Tarjetas unificadas en búsqueda pública
- **#8** Familiares con workflow de vinculación

---

## [Sprint 0 — Base] — Diciembre 2025

### Base del sistema

- Multi-tenant con aislamiento por `company_id`
- Autenticación JWT con refresh tokens
- Jerarquía Company → Branch → Room → Appointment
- Turnos grupales (M:N via `AppointmentClient`)
- Generación masiva de turnos en lote
- Agenda profesional con horarios y excepciones
- Schedule Sets (plantillas de horarios)
- Asignación de salas a profesionales
- Búsqueda unificada
- Chat por sucursal (WebSocket)
- Sistema de notificaciones
- Sistema de Strikes y política configurable

### Correcciones de arquitectura aplicadas (ver sesión de auditoría anterior)

- **[P0]** `AppointmentRepository` — queries con `a.room.isActive = TRUE` fallaban para turnos sin sala asignada (room NULL). Corregido a `(a.room IS NULL OR a.room.isActive = TRUE)`.
- **[P0]** `AppointmentServiceImpl.joinAppointment` — race condition de double-booking corregida con pessimistic locking (`@Lock(PESSIMISTIC_WRITE)` en `findByIdForUpdate()`).
- **[P0]** `AppointmentValidator.validateNoOverlap` — cargaba todos los turnos históricos del profesional. Corregido con query por rango de fechas + filtro `isActive`.
- **[P0]** `SecurityConfig` — `/api/professionals/appointments/**` era demasiado permisivo. Corregido a solo `/api/professionals/{id}/appointments/available`.
- **[P0]** `Appointment.java` — agregado `@Version` para optimistic locking.
- **[P1]** Frontend — URLs hardcodeadas a `localhost:8080` reemplazadas por `VITE_API_BASE_URL` + creación de `.env.example`.
- **[P1]** `AppointmentServiceImpl.leaveAppointment` — status `CONFIRMED → AVAILABLE` ahora se maneja en Java (no depende de triggers DB que no corren en dev).

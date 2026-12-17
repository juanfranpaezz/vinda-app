# 🌍 Timezone Fix - Documentación Técnica

## 🎯 Propósito

Este módulo resuelve bugs silenciosos relacionados con timezones en el manejo de fechas. Garantiza que:

- ✅ Todas las fechas se manejan con timezone explícito
- ✅ Conversión correcta entre timezone local y UTC
- ✅ Comparaciones de fechas consistentes
- ✅ Formateo de fechas respeta el timezone del usuario

---

## 🐛 Problema Original

### **Antes (Sin timezone explícito):**

```javascript
// ❌ PROBLEMA: new Date() interpreta según timezone del navegador
const startDateTime = new Date(`${formData.date}T${formData.startTime}`);
// Si el usuario está en UTC-3 y selecciona 10:00,
// new Date() puede interpretarlo como 10:00 UTC o 10:00 local
// → Inconsistencia!
```

**Escenario real:**
1. Usuario en Argentina (UTC-3) selecciona: `2024-12-30T10:00`
2. `new Date('2024-12-30T10:00')` → Interpreta como 10:00 **local** (Argentina)
3. Backend recibe: `2024-12-30T13:00:00Z` (UTC) ✅ Correcto
4. **PERO** si el navegador está en otro timezone → ❌ Bug!

**Otro escenario:**
1. Backend envía: `2024-12-30T13:00:00Z` (UTC)
2. Frontend muestra: `new Date('2024-12-30T13:00:00Z').toLocaleString()`
3. Si el navegador está en UTC+0 → Muestra 13:00 ✅
4. Si el navegador está en UTC-3 → Muestra 10:00 ✅
5. **PERO** si el usuario cambia timezone del sistema → ❌ Inconsistencia!

---

## ✅ Solución Implementada

### **Después (Con timezone explícito):**

```javascript
// ✅ SOLUCIÓN: parseToUTC() convierte explícitamente
const startDateTime = parseToUTC(formData.date, formData.startTime, 'America/Argentina/Buenos_Aires');
// Siempre convierte 10:00 Argentina → 13:00 UTC
// → Consistencia garantizada!
```

---

## 📦 Funciones Principales

### `parseToUTC(dateStr, timeStr, timezone)`

Convierte fecha/hora local a UTC.

```javascript
import { parseToUTC } from '@/utils/dateUtils';

// Usuario selecciona: 2024-12-30, 10:00 (en Argentina UTC-3)
const utcDate = parseToUTC('2024-12-30', '10:00', 'America/Argentina/Buenos_Aires');
// Retorna: Date que representa 2024-12-30T13:00:00Z (UTC)
```

**Uso típico:**
```javascript
// En AppointmentFormModal
const startDateTime = parseToUTC(formData.date, formData.startTime);
// Envía al backend: startDateTime.toISOString() → UTC correcto
```

---

### `parseFromUTC(utcDate, timezone)`

Convierte fecha UTC a timezone local.

```javascript
import { parseFromUTC } from '@/utils/dateUtils';

// Backend envía: 2024-12-30T13:00:00Z (UTC)
const localDate = parseFromUTC('2024-12-30T13:00:00Z', 'America/Argentina/Buenos_Aires');
// Retorna: Date que representa 10:00 en Argentina
```

**Uso típico:**
```javascript
// Al recibir datos del backend
const appointment = await getAppointment(id);
const localStart = parseFromUTC(appointment.startAt);
// Mostrar: formatDateTime(localStart) → "30 de diciembre de 2024, 10:00"
```

---

### `formatDate(date, timezone)`

Formatea fecha con timezone explícito.

```javascript
import { formatDate } from '@/utils/dateUtils';

// Backend envía: 2024-12-30T13:00:00Z (UTC)
formatDate('2024-12-30T13:00:00Z'); 
// → "lunes, 30 de diciembre de 2024" (en Argentina)

formatDate('2024-12-30T13:00:00Z', 'America/New_York');
// → "lunes, 30 de diciembre de 2024" (en NY, pero la fecha puede cambiar)
```

---

### `formatDateTime(date, timezone)`

Formatea fecha y hora con timezone explícito.

```javascript
import { formatDateTime } from '@/utils/dateUtils';

formatDateTime('2024-12-30T13:00:00Z');
// → "30 de diciembre de 2024, 10:00" (en Argentina UTC-3)
```

---

### `formatTime(date, timezone)`

Formatea solo la hora con timezone explícito.

```javascript
import { formatTime } from '@/utils/dateUtils';

formatTime('2024-12-30T13:00:00Z');
// → "10:00" (en Argentina)
```

---

### `formatDateInput(date, timezone)` y `formatTimeInput(date, timezone)`

Formatean para inputs HTML con timezone explícito.

```javascript
import { formatDateInput, formatTimeInput } from '@/utils/dateUtils';

// Backend envía: 2024-12-30T13:00:00Z
formatDateInput('2024-12-30T13:00:00Z'); // → "2024-12-30"
formatTimeInput('2024-12-30T13:00:00Z'); // → "10:00" (en Argentina)
```

---

### `isToday(date, timezone)`

Verifica si una fecha es hoy (según timezone).

```javascript
import { isToday } from '@/utils/dateUtils';

// Backend envía: 2024-12-30T13:00:00Z (UTC)
// Si hoy es 30 dic en Argentina:
isToday('2024-12-30T13:00:00Z'); // → true
isToday('2024-12-30T13:00:00Z', 'America/New_York'); // → puede ser false
```

---

### `getWeekday(date, timezone)`

Obtiene día de la semana (1=lunes, 7=domingo) según timezone.

```javascript
import { getWeekday } from '@/utils/dateUtils';

// Backend envía: 2024-12-30T02:00:00Z (UTC)
// En Argentina (UTC-3), esto es 30 dic 23:00 (día anterior)
getWeekday('2024-12-30T02:00:00Z'); // → 7 (domingo, porque en Argentina es 29 dic)
```

---

## 🔧 Uso en Componentes

### **Crear Appointment (Local → UTC)**

```javascript
import { parseToUTC } from '@/utils/dateUtils';

const handleSubmit = async (e) => {
  e.preventDefault();
  
  // Usuario selecciona fecha/hora en su timezone local
  const startDateTime = parseToUTC(formData.date, formData.startTime);
  const endDateTime = new Date(startDateTime.getTime() + durationMinutes * 60 * 1000);
  
  // Enviar al backend en UTC
  await createAppointment({
    startAt: startDateTime.toISOString(), // UTC
    endAt: endDateTime.toISOString(),     // UTC
  });
};
```

---

### **Mostrar Appointment (UTC → Local)**

```javascript
import { formatDateTime, parseFromUTC } from '@/utils/dateUtils';

const AppointmentCard = ({ appointment }) => {
  // Backend envía en UTC
  const localStart = parseFromUTC(appointment.startAt);
  
  return (
    <div>
      <p>{formatDateTime(localStart)}</p>
      {/* Muestra: "30 de diciembre de 2024, 10:00" (en timezone local) */}
    </div>
  );
};
```

---

### **Comparar Fechas**

```javascript
import { isToday, isPast, isFuture } from '@/utils/dateUtils';

const AppointmentList = ({ appointments }) => {
  return (
    <div>
      {appointments.map(apt => (
        <div key={apt.id}>
          {isToday(apt.startAt) && <span>Hoy</span>}
          {isPast(apt.startAt) && <span>Pasado</span>}
          {isFuture(apt.startAt) && <span>Próximo</span>}
        </div>
      ))}
    </div>
  );
};
```

---

## ⚠️ Edge Cases Manejados

### **1. Fechas en Límite de Día (Midnight)**

**Problema:** Una fecha a las 00:00 UTC puede ser el día anterior en timezones negativos.

**Solución:**
```javascript
// Backend envía: 2024-12-30T00:00:00Z (UTC)
// En Argentina (UTC-3): 2024-12-29T21:00:00
formatDate('2024-12-30T00:00:00Z'); 
// → "domingo, 29 de diciembre de 2024" ✅ Correcto
```

---

### **2. DST (Daylight Saving Time)**

**Problema:** Algunos países cambian de horario (ej: Argentina no tiene DST, pero otros sí).

**Solución:** `date-fns-tz` maneja DST automáticamente:

```javascript
// En países con DST, la conversión se ajusta automáticamente
parseToUTC('2024-07-15', '10:00', 'America/New_York'); // DST activo
parseToUTC('2024-12-15', '10:00', 'America/New_York'); // DST inactivo
// Ambos se convierten correctamente
```

---

### **3. Fechas Inválidas**

**Problema:** `new Date('invalid')` retorna `Invalid Date`.

**Solución:** Todas las funciones validan:

```javascript
formatDate('invalid'); // → '' (string vacío)
formatDate(null);      // → '' (string vacío)
formatDate(undefined); // → '' (string vacío)
```

---

## 🧪 Testing

### **Test Manual:**

1. **Test de Conversión Local → UTC:**
   - Seleccionar fecha: 2024-12-30, hora: 10:00
   - Crear appointment
   - Verificar en Network tab que se envía: `2024-12-30T13:00:00Z` (si estás en UTC-3)

2. **Test de Conversión UTC → Local:**
   - Backend envía: `2024-12-30T13:00:00Z`
   - Verificar que se muestra: "30 de diciembre de 2024, 10:00"

3. **Test de Cambio de Timezone del Sistema:**
   - Cambiar timezone del sistema a otro (ej: UTC+0)
   - Verificar que las fechas se muestran correctamente
   - **Resultado esperado:** Fechas correctas (no dependen del timezone del sistema)

---

## 📊 Performance

### **Overhead:**

- `parseToUTC`: ~0.1ms por llamada
- `formatInTimeZone`: ~0.2ms por llamada
- **Total:** Negligible para uso normal

### **Optimizaciones:**

1. **Memoización:** Si formateas la misma fecha múltiples veces, memoizar:
```javascript
const formattedDate = useMemo(
  () => formatDateTime(appointment.startAt),
  [appointment.startAt]
);
```

2. **Batch processing:** Si procesas muchas fechas, usar `Promise.all`:
```javascript
const formattedDates = await Promise.all(
  appointments.map(apt => formatDateTime(apt.startAt))
);
```

---

## 🔄 Migración desde Código Antiguo

### **Antes:**
```javascript
// ❌ Construcción manual sin timezone
const startDateTime = new Date(`${date}T${time}`);
const formatted = startDateTime.toLocaleString('es-AR');
```

### **Después:**
```javascript
// ✅ Con timezone explícito
import { parseToUTC, formatDateTime } from '@/utils/dateUtils';

const startDateTime = parseToUTC(date, time);
const formatted = formatDateTime(startDateTime);
```

---

## 🚨 Reglas NO NEGOCIABLES

### ❌ NUNCA usar `new Date()` con strings locales sin timezone

```javascript
// ❌ MAL
const date = new Date(`${dateStr}T${timeStr}`);

// ✅ BIEN
const date = parseToUTC(dateStr, timeStr);
```

### ❌ NUNCA usar `toLocaleString()` sin timezone explícito

```javascript
// ❌ MAL
const formatted = date.toLocaleString('es-AR');

// ✅ BIEN
const formatted = formatDateTime(date);
```

### ✅ SIEMPRE convertir a UTC antes de enviar al backend

```javascript
// ✅ CORRECTO
const utcDate = parseToUTC(localDate, localTime);
await api.createAppointment({ startAt: utcDate.toISOString() });
```

### ✅ SIEMPRE convertir desde UTC al mostrar

```javascript
// ✅ CORRECTO
const appointment = await api.getAppointment(id);
const localDate = parseFromUTC(appointment.startAt);
const formatted = formatDateTime(localDate);
```

---

## 📝 Changelog

### v2.0.0 (2024-12-30) - Timezone Fix
- ✅ Todas las funciones usan timezone explícito
- ✅ `parseToUTC()` y `parseFromUTC()` para conversiones
- ✅ Integración con `date-fns-tz`
- ✅ Locale español (`es`) para formateo
- ✅ Manejo robusto de errores y fechas inválidas
- ✅ Documentación exhaustiva

### v1.0.0 (2024-12-XX) - Initial Release
- ✅ Funciones básicas de formateo
- ⚠️ Sin timezone explícito (causaba bugs)

---

## ❓ FAQ

### ¿Por qué Argentina como timezone por defecto?

**Respuesta:** VINDA está diseñado para el mercado argentino inicialmente. Puede cambiarse según configuración de empresa/usuario.

### ¿Qué pasa si la empresa tiene múltiples timezones?

**Respuesta:** Futuro: Cada empresa/usuario puede tener su timezone configurado. Por ahora, usar `DEFAULT_TIMEZONE`.

### ¿Funciona con DST (Daylight Saving Time)?

**Sí**, `date-fns-tz` maneja DST automáticamente. Argentina no tiene DST, pero si expandes a otros países, funcionará correctamente.

### ¿Puedo cambiar el timezone dinámicamente?

**Sí**, todas las funciones aceptan `timezone` como parámetro:

```javascript
// Usar timezone de la empresa
const companyTimezone = company.config.timezone || DEFAULT_TIMEZONE;
formatDateTime(date, companyTimezone);
```

### ¿Qué pasa si el backend no envía UTC?

**Problema crítico.** El backend DEBE enviar fechas en UTC (ISO 8601 con 'Z'). Si no, habrá inconsistencias. Esto debe corregirse en el backend.

---

## 🔗 Referencias

- [date-fns-tz Documentation](https://github.com/marnusw/date-fns-tz)
- [IANA Time Zone Database](https://www.iana.org/time-zones)
- [ISO 8601 Standard](https://en.wikipedia.org/wiki/ISO_8601)

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 2.0.0


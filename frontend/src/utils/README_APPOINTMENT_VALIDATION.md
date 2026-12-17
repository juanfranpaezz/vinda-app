# 🔒 Appointment Validation - Documentación Técnica

## 🎯 Propósito

Este módulo previene **double-booking** y conflictos de horarios en el sistema VINDA. Garantiza que:

- ✅ No se creen appointments que se superpongan con otros existentes
- ✅ Los appointments estén dentro de slots disponibles
- ✅ Las fechas sean válidas y coherentes
- ✅ No se creen appointments en el pasado

---

## 📦 Funciones Principales

### `detectTimeOverlap(newStart, newEnd, existingStart, existingEnd)`

**Función pura** que detecta si dos rangos de tiempo se superponen.

```javascript
import { detectTimeOverlap } from '@/utils/appointmentValidation';

const hasOverlap = detectTimeOverlap(
  new Date('2024-12-30T10:00:00'), // Nuevo: 10:00-11:00
  new Date('2024-12-30T11:00:00'),
  new Date('2024-12-30T10:30:00'), // Existente: 10:30-11:30
  new Date('2024-12-30T11:30:00')
); // true (se superponen)
```

**Algoritmo:**
```
Overlap = (newStart < existingEnd) AND (newEnd > existingStart)
```

---

### `validateNoOverlap(newStart, newEnd, existingAppointments, options)`

Valida si un nuevo appointment tiene conflictos con appointments existentes.

```javascript
import { validateNoOverlap } from '@/utils/appointmentValidation';

const result = validateNoOverlap(
  new Date('2024-12-30T10:00:00'),
  new Date('2024-12-30T11:00:00'),
  existingAppointments,
  {
    excludeAppointmentId: 123, // Excluir este ID (útil para edición)
    excludeStatuses: ['CANCELLED'], // Ignorar cancelados
  }
);

if (result.hasConflict) {
  console.error(result.message);
  // "Este horario ya está ocupado. Hay un turno existente el 30 dic a las 10:30 con Juan Pérez..."
  console.log('Conflicto con:', result.conflictingAppointment);
}
```

**Retorna:**
```typescript
{
  hasConflict: boolean;
  conflictingAppointment: Object | null;
  message: string;
}
```

---

### `validateWithinAvailableSlots(startTime, endTime, availableSlots)`

Valida que un appointment esté dentro de los slots disponibles.

```javascript
import { validateWithinAvailableSlots } from '@/utils/appointmentValidation';

const result = validateWithinAvailableSlots(
  new Date('2024-12-30T10:00:00'),
  new Date('2024-12-30T11:00:00'),
  availableSlots // [{ startTime: '09:00', ... }, { startTime: '10:00', ... }]
);

if (!result.isValid) {
  console.error(result.message);
}
```

---

### `validateAppointment(appointmentData, existingAppointments, availableSlots, options)`

**Función principal** que combina todas las validaciones.

```javascript
import { validateAppointment } from '@/utils/appointmentValidation';

const result = validateAppointment(
  {
    startAt: '2024-12-30T10:00:00',
    endAt: '2024-12-30T11:00:00',
  },
  existingAppointments,
  availableSlots,
  {
    excludeStatuses: ['CANCELLED'],
    validateAvailableSlots: true,
    preventPastAppointments: true,
  }
);

if (!result.isValid) {
  result.errors.forEach(error => console.error(error));
  // ["Este horario ya está ocupado...", "El horario seleccionado no está disponible..."]
}
```

**Retorna:**
```typescript
{
  isValid: boolean;
  errors: string[];
  conflictingAppointment: Object | null;
}
```

---

## 🔧 Uso en Componentes

### **AppointmentFormModal.jsx**

```javascript
import { validateAppointment } from '@/utils/appointmentValidation';
import { professionalAPI } from '@/utils/api';

const AppointmentFormModal = ({ professionalId, ... }) => {
  const [existingAppointments, setExistingAppointments] = useState([]);
  
  // Cargar appointments existentes cuando cambia la fecha
  useEffect(() => {
    if (formData.date && professionalId) {
      loadExistingAppointments();
    }
  }, [formData.date, professionalId]);
  
  const loadExistingAppointments = async () => {
    const appointments = await professionalAPI.getAppointments(formData.date);
    setExistingAppointments(Array.isArray(appointments) ? appointments : []);
  };
  
  const handleSubmit = async (e) => {
    e.preventDefault();
    
    // Recargar appointments frescos antes de validar (previene race conditions)
    await loadExistingAppointments();
    
    // Validar
    const validationResult = validateAppointment(
      { startAt: startDateTime, endAt: endDateTime },
      existingAppointments,
      availableSlots,
      { excludeStatuses: ['CANCELLED'] }
    );
    
    if (!validationResult.isValid) {
      showToast(validationResult.errors[0], 'error');
      
      // Si hay conflicto, refrescar slots
      if (validationResult.conflictingAppointment) {
        await loadAvailableSlots();
        setFormData(prev => ({ ...prev, startTime: '' }));
      }
      return;
    }
    
    // ✅ Validación exitosa, proceder con creación
    onSubmit(appointmentData);
  };
};
```

---

## ⚠️ Edge Cases Manejados

### **1. Appointments Cancelados**
Los appointments con estado `CANCELLED` se excluyen automáticamente de la validación:

```javascript
validateNoOverlap(newStart, newEnd, appointments, {
  excludeStatuses: ['CANCELLED'], // Por defecto
});
```

### **2. Edición de Appointments**
Al editar, excluir el appointment actual:

```javascript
validateNoOverlap(newStart, newEnd, appointments, {
  excludeAppointmentId: appointmentBeingEdited.id,
});
```

### **3. Race Conditions**
**Solución:** Recargar appointments frescos justo antes de validar:

```javascript
// ❌ MAL: Usar appointments en memoria (pueden estar desactualizados)
const result = validateAppointment(data, existingAppointments, slots);

// ✅ BIEN: Recargar antes de validar
await loadExistingAppointments(); // Fetch fresco
const result = validateAppointment(data, existingAppointments, slots);
```

### **4. Fechas Inválidas**
Se valida que las fechas sean válidas y que `start < end`:

```javascript
if (isNaN(startTime.getTime()) || isNaN(endTime.getTime())) {
  return { isValid: false, errors: ['Fechas inválidas'] };
}

if (startTime >= endTime) {
  return { isValid: false, errors: ['La fecha de inicio debe ser anterior a la fecha de fin'] };
}
```

---

## 🧪 Testing

### **Test Manual:**

1. **Test de Overlap:**
   - Crear appointment A: 10:00-11:00
   - Intentar crear appointment B: 10:30-11:30
   - **Resultado esperado:** Error "Este horario ya está ocupado..."

2. **Test de Race Condition:**
   - Abrir modal de creación
   - En otra pestaña, crear un appointment en el mismo horario
   - Enviar el formulario en la primera pestaña
   - **Resultado esperado:** Error detectado, slots refrescados

3. **Test de Slot No Disponible:**
   - Seleccionar fecha sin slots disponibles
   - Intentar crear appointment
   - **Resultado esperado:** Error "No hay horarios disponibles..."

---

## 📊 Performance

### **Complejidad:**

- `detectTimeOverlap`: O(1) - Comparación constante
- `validateNoOverlap`: O(n) - Donde n = número de appointments relevantes
- `validateAppointment`: O(n + m) - Donde m = número de slots disponibles

### **Optimizaciones:**

1. **Filtrado temprano:** Excluir cancelados y appointments irrelevantes antes de validar
2. **Validación cortocircuito:** Retornar en cuanto se encuentra el primer conflicto
3. **Carga lazy:** Solo cargar appointments cuando se necesita validar

---

## 🔄 Integración con Backend

**IMPORTANTE:** La validación en frontend es una **capa de UX**, pero el backend debe validar también.

**Flujo recomendado:**
```
1. Frontend valida → Previene errores obvios, mejor UX
2. Usuario envía → Backend valida nuevamente → Última línea de defensa
3. Si backend rechaza → Frontend muestra error del backend
```

**Ejemplo de error del backend:**
```javascript
try {
  await professionalAPI.createAppointment(data);
} catch (error) {
  if (error.message.includes('CONFLICT') || error.message.includes('ocupado')) {
    // Backend también detectó conflicto
    showToast('Este horario ya no está disponible. Por favor, selecciona otro.', 'error');
    await loadAvailableSlots(); // Refrescar
  }
}
```

---

## 🚨 Reglas NO NEGOCIABLES

### ❌ NUNCA confiar solo en validación frontend

```javascript
// ❌ MAL: Asumir que frontend es suficiente
const result = validateAppointment(data, appointments, slots);
if (result.isValid) {
  await createAppointment(data); // Backend puede rechazar
}

// ✅ BIEN: Validar frontend + manejar errores del backend
const result = validateAppointment(data, appointments, slots);
if (!result.isValid) {
  showToast(result.errors[0], 'error');
  return;
}

try {
  await createAppointment(data);
} catch (error) {
  // Backend también valida, manejar su respuesta
  showToast('Error del servidor: ' + error.message, 'error');
}
```

### ✅ SIEMPRE recargar appointments antes de validar

```javascript
// ❌ MAL: Usar appointments en memoria
const result = validateAppointment(data, existingAppointments, slots);

// ✅ BIEN: Recargar frescos
await loadExistingAppointments();
const result = validateAppointment(data, existingAppointments, slots);
```

---

## 📝 Changelog

### v1.0.0 (2024-12-30) - Initial Release
- ✅ `detectTimeOverlap()` - Detección básica de overlaps
- ✅ `validateNoOverlap()` - Validación con appointments existentes
- ✅ `validateWithinAvailableSlots()` - Validación de slots disponibles
- ✅ `validateAppointment()` - Función principal combinada
- ✅ Integración en `AppointmentFormModal`
- ✅ Manejo de race conditions
- ✅ Mensajes de error claros y contextuales

---

## ❓ FAQ

### ¿Por qué validar en frontend si el backend también valida?

**Respuesta:** Mejor UX. El usuario recibe feedback inmediato sin esperar el round-trip al servidor. Pero el backend sigue siendo la fuente de verdad.

### ¿Qué pasa si dos usuarios crean appointments simultáneamente?

**Respuesta:** 
1. Frontend valida con datos locales → Puede pasar
2. Backend valida con datos frescos → Rechaza uno de los dos
3. El usuario rechazado ve error y puede seleccionar otro horario

### ¿Se valida en tiempo real mientras el usuario escribe?

**No**, por ahora la validación es solo al submit. Futuro: validación en tiempo real con debounce.

### ¿Funciona con appointments de múltiples profesionales?

**Sí**, pero necesitas pasar solo los appointments del profesional relevante:

```javascript
const professionalAppointments = allAppointments.filter(
  apt => apt.professionalId === professionalId
);

const result = validateAppointment(data, professionalAppointments, slots);
```

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 1.0.0


# 🚨 Error Types - Documentación Técnica

## 🎯 Propósito

Este módulo proporciona una **jerarquía de errores tipados** para el sistema de appointments. Garantiza que:

- ✅ Errores estructurados con códigos específicos
- ✅ Mensajes contextuales y claros
- ✅ Información adicional (details) para debugging
- ✅ Flags de recuperabilidad para UI
- ✅ Conversión automática de errores de API a errores tipados

---

## 📦 Jerarquía de Errores

```
AppointmentError (base)
├── ValidationError
├── ConflictError
├── AvailabilityError
├── PermissionError
├── MinNoticeViolationError
├── NetworkError
├── AuthenticationError
└── ServerError
```

---

## 🔧 Clases de Error

### **`AppointmentError` (Base)**

Clase base para todos los errores de appointments.

```javascript
import { AppointmentError } from '@/utils/errors/AppointmentErrors';

throw new AppointmentError(
  'Mensaje de error',
  'ERROR_CODE',
  { field: 'value' } // details
);
```

**Propiedades:**
- `message`: Mensaje de error
- `code`: Código único del error
- `details`: Objeto con información adicional
- `isRecoverable`: Boolean (por defecto: `true`)
- `timestamp`: ISO string de cuándo ocurrió

---

### **`ValidationError`**

Error de validación (datos inválidos).

```javascript
import { ValidationError } from '@/utils/errors/AppointmentErrors';

throw new ValidationError(
  'La fecha de inicio debe ser anterior a la fecha de fin',
  'startAt',           // field
  startAt,              // value
  'startAt < endAt'     // constraint
);
```

**Cuándo usar:**
- Campos faltantes
- Formatos incorrectos
- Valores fuera de rango
- Validaciones de negocio

---

### **`ConflictError`**

Error de conflicto (overlap con otro appointment).

```javascript
import { ConflictError } from '@/utils/errors/AppointmentErrors';

throw new ConflictError(
  'Este horario ya está ocupado',
  conflictingAppointment,
  {
    requestedStart: '2024-12-30T10:00:00Z',
    requestedEnd: '2024-12-30T11:00:00Z',
  }
);
```

**Cuándo usar:**
- Double-booking detectado
- Overlap con appointment existente
- Horario ya reservado

---

### **`AvailabilityError`**

Error de disponibilidad (slot no disponible).

```javascript
import { AvailabilityError } from '@/utils/errors/AppointmentErrors';

throw new AvailabilityError(
  'El horario seleccionado no está disponible',
  '2024-12-30T10:00:00Z',  // requestedTime
  'OUTSIDE_BUSINESS_HOURS'  // reason
);
```

**Cuándo usar:**
- Fuera de horarios de trabajo
- Slot no disponible
- Excepción de horario

**Razones comunes:**
- `OUTSIDE_BUSINESS_HOURS`
- `NO_SLOTS_AVAILABLE`
- `SCHEDULE_EXCEPTION`

---

### **`PermissionError`**

Error de permisos (usuario no autorizado).

```javascript
import { PermissionError } from '@/utils/errors/AppointmentErrors';

throw new PermissionError(
  'No tienes permisos para crear appointments en esta empresa',
  'PROFESSIONAL',  // requiredRole
  'CLIENT'         // userRole
);
```

**Cuándo usar:**
- Usuario sin permisos
- Rol incorrecto
- Acción no autorizada

**Nota:** `isRecoverable = false` (requiere cambiar rol)

---

### **`MinNoticeViolationError`**

Error de tiempo mínimo (violación de política).

```javascript
import { MinNoticeViolationError } from '@/utils/errors/AppointmentErrors';

throw new MinNoticeViolationError(
  'No puedes modificar este turno porque quedan menos de 24 horas',
  12,   // hoursRemaining
  24    // limitHours
);
```

**Cuándo usar:**
- Modificar/cancelar muy cerca del inicio
- Violación de `minHoursBeforeChange`
- Política de cancelación

---

### **`NetworkError`**

Error de red (fallo de comunicación).

```javascript
import { NetworkError } from '@/utils/errors/AppointmentErrors';

throw new NetworkError(
  'Error de conexión con el servidor',
  '/api/appointments',  // endpoint
  500                    // status
);
```

**Cuándo usar:**
- Problemas de red
- Backend no responde
- Timeout de conexión

**Nota:** `isRecoverable = true` (puede resolverse reintentando)

---

### **`AuthenticationError`**

Error de autenticación (sesión expirada).

```javascript
import { AuthenticationError } from '@/utils/errors/AppointmentErrors';

throw new AuthenticationError(
  'Tu sesión ha expirado',
  true  // shouldLogout
);
```

**Cuándo usar:**
- Token JWT expirado
- Sesión inválida
- Usuario no autenticado

**Nota:** `isRecoverable = false` (requiere re-autenticación)

---

### **`ServerError`**

Error genérico del servidor (500, etc.).

```javascript
import { ServerError } from '@/utils/errors/AppointmentErrors';

throw new ServerError(
  'Error interno del servidor',
  500,           // status
  originalError  // originalError
);
```

**Cuándo usar:**
- Error 500 del backend
- Error no categorizado
- Fallo interno del servidor

---

## 🔄 Helpers

### **`parseAPIError(error, context)`**

Convierte errores de API a errores tipados.

```javascript
import { parseAPIError } from '@/utils/errors/AppointmentErrors';

try {
  await professionalAPI.createAppointment(data);
} catch (error) {
  const typedError = parseAPIError(error, {
    endpoint: '/api/appointments',
    data: data,
  });
  
  // typedError es ahora un AppointmentError tipado
  if (typedError instanceof ConflictError) {
    // Manejar conflicto específicamente
  }
}
```

**Mapeo automático:**
- `401` → `AuthenticationError`
- `403` → `PermissionError`
- `409` → `ConflictError`
- `400` → `ValidationError`
- `422` → `AvailabilityError`
- `500+` → `ServerError`
- `0` o `fetch failed` → `NetworkError`

---

### **`handleAppointmentError(error, showToast, options)`**

Maneja errores en componentes (muestra toast y retorna info).

```javascript
import { handleAppointmentError } from '@/utils/errors/AppointmentErrors';

try {
  await createAppointment(data);
} catch (error) {
  const handled = handleAppointmentError(error, showToast, {
    logError: true,
    showToastOnError: true,
  });
  
  if (handled.shouldLogout) {
    navigate('/login');
  }
  
  if (!handled.isRecoverable) {
    // Deshabilitar UI o mostrar mensaje permanente
  }
}
```

**Retorna:**
```typescript
{
  error: AppointmentError;
  shouldLogout: boolean;
  isRecoverable: boolean;
  code: string;
  details: object;
}
```

---

## 🔧 Uso en Componentes

### **Crear Appointment con Manejo de Errores**

```javascript
import { handleAppointmentError, ConflictError } from '@/utils/errors/AppointmentErrors';

const handleSubmit = async (e) => {
  e.preventDefault();
  
  try {
    await createAppointment(data);
    showToast('Turno creado exitosamente', 'success');
  } catch (error) {
    const handled = handleAppointmentError(error, showToast);
    
    // Si es conflicto, refrescar slots
    if (handled.error instanceof ConflictError) {
      await loadAvailableSlots();
      setFormData(prev => ({ ...prev, startTime: '' }));
    }
    
    // Si requiere logout, redirigir
    if (handled.shouldLogout) {
      navigate('/login');
    }
  }
};
```

---

### **Validación con Errores Tipados**

```javascript
import { ValidationError, ConflictError } from '@/utils/errors/AppointmentErrors';

const validateAppointment = (data, existingAppointments) => {
  // Validación de campos
  if (!data.startAt || !data.endAt) {
    throw new ValidationError('Faltan campos requeridos', 'startAt');
  }
  
  // Validación de overlaps
  const conflict = findOverlap(data, existingAppointments);
  if (conflict) {
    throw new ConflictError(
      'Este horario ya está ocupado',
      conflict,
      {
        requestedStart: data.startAt,
        requestedEnd: data.endAt,
      }
    );
  }
};
```

---

### **En Context Providers**

```javascript
import { parseAPIError } from '@/utils/errors/AppointmentErrors';

const addAppointment = useCallback(async (appointmentData) => {
  try {
    const newAppointment = await professionalAPI.createAppointment(appointmentData);
    setAppointments(prev => [...prev, newAppointment]);
    return newAppointment;
  } catch (error) {
    // Convertir a error tipado antes de lanzar
    const typedError = parseAPIError(error, {
      endpoint: '/professional/appointments',
      data: appointmentData,
    });
    logger.error('Error al crear turno', typedError);
    throw typedError; // Componentes pueden manejar el error tipado
  }
}, []);
```

---

## 🧪 Testing

### **Test Manual:**

1. **Test de ConflictError:**
   - Crear appointment A: 10:00-11:00
   - Intentar crear appointment B: 10:30-11:30
   - **Resultado esperado:** `ConflictError` con `conflictingAppointment`

2. **Test de ValidationError:**
   - Intentar crear appointment sin fecha
   - **Resultado esperado:** `ValidationError` con `field: 'startAt'`

3. **Test de AuthenticationError:**
   - Esperar a que expire el token
   - Intentar crear appointment
   - **Resultado esperado:** `AuthenticationError` con `shouldLogout: true`

4. **Test de parseAPIError:**
   - Simular error 409 del backend
   - **Resultado esperado:** `ConflictError` automáticamente

---

## 📊 Ventajas

### **Antes (Sin errores tipados):**
```javascript
// ❌ Errores genéricos, difícil de manejar
try {
  await createAppointment(data);
} catch (error) {
  // ¿Qué tipo de error es?
  // ¿Es recuperable?
  // ¿Necesito refrescar datos?
  showToast(error.message, 'error'); // Mensaje genérico
}
```

**Problemas:**
- ❌ Difícil distinguir tipos de error
- ❌ Mensajes genéricos
- ❌ Sin información contextual
- ❌ Manejo inconsistente

### **Después (Con errores tipados):**
```javascript
// ✅ Errores estructurados, fácil de manejar
try {
  await createAppointment(data);
} catch (error) {
  const handled = handleAppointmentError(error, showToast);
  
  if (handled.error instanceof ConflictError) {
    await loadAvailableSlots(); // Acción específica
  }
  
  if (handled.shouldLogout) {
    navigate('/login'); // Acción específica
  }
}
```

**Beneficios:**
- ✅ Fácil distinguir tipos de error
- ✅ Mensajes contextuales
- ✅ Información adicional (details)
- ✅ Manejo consistente
- ✅ Mejor UX (acciones específicas)

---

## 🚨 Reglas NO NEGOCIABLES

### ❌ NUNCA lanzar errores genéricos

```javascript
// ❌ MAL
throw new Error('Error al crear appointment');

// ✅ BIEN
throw new ConflictError('Este horario ya está ocupado', conflictingAppointment);
```

### ✅ SIEMPRE usar `parseAPIError` en contextos

```javascript
// ❌ MAL
catch (error) {
  throw error; // Error genérico
}

// ✅ BIEN
catch (error) {
  const typedError = parseAPIError(error, { endpoint, data });
  throw typedError; // Error tipado
}
```

### ✅ SIEMPRE usar `handleAppointmentError` en componentes

```javascript
// ❌ MAL
catch (error) {
  showToast(error.message, 'error');
}

// ✅ BIEN
catch (error) {
  handleAppointmentError(error, showToast);
}
```

---

## 📝 Changelog

### v1.0.0 (2024-12-30) - Initial Release
- ✅ Jerarquía completa de errores tipados
- ✅ `parseAPIError()` para conversión automática
- ✅ `handleAppointmentError()` para manejo en componentes
- ✅ Integración en componentes críticos
- ✅ Documentación exhaustiva

---

## ❓ FAQ

### ¿Por qué no usar TypeScript?

**Respuesta:** Por ahora, el proyecto usa JavaScript. Los errores tipados proporcionan estructura similar sin TypeScript. Futuro: migrar a TypeScript.

### ¿Qué pasa si el backend cambia los códigos de error?

**Respuesta:** `parseAPIError()` tiene mapeo flexible. Si el backend cambia, actualizar el mapeo en `parseAPIError()`.

### ¿Puedo agregar nuevos tipos de error?

**Sí**, extender `AppointmentError`:

```javascript
export class CustomError extends AppointmentError {
  constructor(message, customData) {
    super(message, 'CUSTOM_ERROR', customData);
    this.name = 'CustomError';
  }
}
```

### ¿Funciona con otros tipos de errores (no appointments)?

**Sí**, la estructura es genérica. Puedes crear `UserErrors`, `CompanyErrors`, etc. siguiendo el mismo patrón.

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 1.0.0


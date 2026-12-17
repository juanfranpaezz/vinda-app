# ⚡ Optimistic Updates - Documentación Técnica

## 🎯 Propósito

Este módulo implementa **optimistic updates** para mejorar la UX percibida. Garantiza que:

- ✅ Cambios se muestran inmediatamente (sin esperar respuesta del backend)
- ✅ Rollback automático si la petición falla
- ✅ Feedback visual claro para items optimistas
- ✅ Sincronización con datos reales del backend

---

## 🚀 Cómo Funciona

### **Flujo Normal (Sin Optimistic Updates):**
```
1. Usuario crea appointment
2. Mostrar loading...
3. Esperar respuesta del backend (500ms-2s)
4. Mostrar appointment
```
**Problema:** Usuario espera 500ms-2s sin feedback visual.

### **Flujo con Optimistic Updates:**
```
1. Usuario crea appointment
2. Mostrar appointment INMEDIATAMENTE (temporal)
3. Enviar petición al backend (en paralelo)
4. Si éxito → Reemplazar temporal con real
5. Si falla → Remover temporal (rollback)
```
**Beneficio:** Usuario ve el cambio inmediatamente, mejor UX percibida.

---

## 📦 Funciones Principales

### `generateTempId()`

Genera un ID temporal único para items optimistas.

```javascript
import { generateTempId } from '@/utils/optimisticUpdates';

const tempId = generateTempId();
// → "temp-1703952000000-abc123"
```

---

### `createOptimisticObject(data, tempId)`

Crea un objeto temporal con flags de optimistic update.

```javascript
import { createOptimisticObject } from '@/utils/optimisticUpdates';

const tempAppointment = createOptimisticObject({
  startAt: '2024-12-30T10:00:00Z',
  endAt: '2024-12-30T11:00:00Z',
  status: 'PENDING',
});
// → {
//     id: 'temp-1703952000000-abc123',
//     startAt: '2024-12-30T10:00:00Z',
//     endAt: '2024-12-30T11:00:00Z',
//     status: 'PENDING',
//     _isOptimistic: true,
//     _tempId: 'temp-1703952000000-abc123',
//     createdAt: '2024-12-30T10:00:00.000Z'
//   }
```

**Flags agregados:**
- `_isOptimistic`: `true` (indica que es temporal)
- `_tempId`: ID temporal único
- `createdAt`: Timestamp de creación

---

### `replaceOptimisticItem(items, realItem, tempId)`

Reemplaza un item temporal con el item real del backend.

```javascript
import { replaceOptimisticItem } from '@/utils/optimisticUpdates';

// Estado inicial
const items = [tempAppointment, otherAppointment];

// Backend retorna appointment real
const realAppointment = await createAppointment(data);

// Reemplazar temporal con real
const updated = replaceOptimisticItem(items, realAppointment, tempAppointment._tempId);
// → [realAppointment, otherAppointment]
```

---

### `removeOptimisticItem(items, tempId)`

Remueve un item temporal del array (rollback).

```javascript
import { removeOptimisticItem } from '@/utils/optimisticUpdates';

// Estado inicial
const items = [tempAppointment, otherAppointment];

// Si falla la petición, hacer rollback
const rolledBack = removeOptimisticItem(items, tempAppointment._tempId);
// → [otherAppointment]
```

---

### `findOptimisticItem(items, tempId)`

Encuentra un item temporal por su ID.

```javascript
import { findOptimisticItem } from '@/utils/optimisticUpdates';

const tempAppointment = findOptimisticItem(items, tempId);
```

---

### `isTempId(id)`

Verifica si un ID es temporal.

```javascript
import { isTempId } from '@/utils/optimisticUpdates';

isTempId('temp-1703952000000-abc123'); // → true
isTempId(123); // → false
```

---

## 🔧 Uso en Contextos

### **ProfessionalContext.addAppointment()**

```javascript
const addAppointment = useCallback(async (appointmentData) => {
  // ✅ 1. Crear appointment temporal
  const tempAppointment = createOptimisticObject({
    ...appointmentData,
    status: 'PENDING',
    ClientName: appointmentData.ClientName || 'Cliente',
  });
  
  // ✅ 2. Agregar inmediatamente al estado (optimistic update)
  setAppointments((prev) => [...prev, tempAppointment]);
  
  try {
    // ✅ 3. Enviar petición al backend
    const newAppointment = await professionalAPI.createAppointment(appointmentData);
    
    // ✅ 4. ÉXITO: Reemplazar temporal con real
    setAppointments((prev) => 
      replaceOptimisticItem(prev, newAppointment, tempAppointment._tempId)
    );
    
    return newAppointment;
  } catch (error) {
    // ✅ 5. ROLLBACK: Remover temporal si falla
    setAppointments((prev) => 
      removeOptimisticItem(prev, tempAppointment._tempId)
    );
    
    throw error; // Re-lanzar para que el componente maneje
  }
}, []);
```

---

### **ClientContext.addAppointment()**

```javascript
const addAppointment = useCallback(async (professionalId, appointmentData) => {
  // ✅ 1. Crear appointment temporal
  const tempAppointment = createOptimisticObject({
    ...appointmentData,
    professionalId,
    status: 'PENDING',
    professionalName: appointmentData.professionalName || 'Profesional',
  });
  
  // ✅ 2. Agregar inmediatamente al estado
  setAppointments((prev) => [...prev, tempAppointment]);
  
  try {
    // ✅ 3. Enviar petición
    const newAppointment = await ClientAPI.requestAppointment(
      professionalId,
      appointmentData
    );
    
    // ✅ 4. ÉXITO: Reemplazar temporal con real
    setAppointments((prev) => 
      replaceOptimisticItem(prev, newAppointment, tempAppointment._tempId)
    );
    
    return newAppointment;
  } catch (error) {
    // ✅ 5. ROLLBACK: Remover temporal si falla
    setAppointments((prev) => 
      removeOptimisticItem(prev, tempAppointment._tempId)
    );
    
    throw error;
  }
}, []);
```

---

## 🎨 Feedback Visual en Componentes

### **Mostrar Items Optimistas con Estilo Diferente**

```javascript
const AppointmentCard = ({ appointment }) => {
  const isOptimistic = appointment._isOptimistic;
  
  return (
    <div 
      className={`appointment-card ${isOptimistic ? 'optimistic' : ''}`}
      style={{
        opacity: isOptimistic ? 0.7 : 1,
        borderStyle: isOptimistic ? 'dashed' : 'solid',
      }}
    >
      {appointment.ClientName}
      {isOptimistic && (
        <span className="optimistic-badge">Guardando...</span>
      )}
    </div>
  );
};
```

**CSS sugerido:**
```css
.appointment-card.optimistic {
  opacity: 0.7;
  border-style: dashed;
  animation: pulse 1.5s ease-in-out infinite;
}

.optimistic-badge {
  font-size: 0.75rem;
  color: #737373;
  font-style: italic;
}

@keyframes pulse {
  0%, 100% { opacity: 0.7; }
  50% { opacity: 0.5; }
}
```

---

## ⚠️ Edge Cases Manejados

### **1. Múltiples Optimistic Updates Simultáneos**

**Problema:** Si el usuario crea múltiples appointments rápidamente, pueden tener el mismo timestamp.

**Solución:** `generateTempId()` incluye timestamp + random, garantizando unicidad.

```javascript
const tempId1 = generateTempId(); // temp-1703952000000-abc123
const tempId2 = generateTempId(); // temp-1703952000001-def456
// Siempre únicos ✅
```

---

### **2. Rollback con Items Duplicados**

**Problema:** Si hay items duplicados, `removeOptimisticItem()` podría remover el incorrecto.

**Solución:** Buscar por `_tempId` específico, no por `id` genérico.

```javascript
// Buscar por _tempId específico
items.filter(item => item._tempId !== tempId);
// ✅ Remueve solo el item con ese _tempId
```

---

### **3. Reemplazo con Item No Encontrado**

**Problema:** Si el item temporal no se encuentra, `replaceOptimisticItem()` no hace nada.

**Solución:** Si no se encuentra, agregar el item real al final.

```javascript
if (index !== -1) {
  updated[index] = realItem; // Reemplazar
} else {
  updated.push(realItem); // Agregar si no se encuentra
}
```

---

### **4. Sincronización con Backend**

**Problema:** Después de un optimistic update exitoso, los datos pueden estar desactualizados.

**Solución:** Recargar datos después del éxito (opcional, pero recomendado).

```javascript
try {
  await addAppointment(data); // Optimistic update
  await loadAppointments(); // Sincronizar con backend
} catch (error) {
  // Rollback ya se hizo automáticamente
}
```

---

## 🧪 Testing

### **Test Manual:**

1. **Test de Optimistic Update Exitoso:**
   - Crear appointment
   - **Resultado esperado:** Appointment aparece inmediatamente
   - Esperar respuesta del backend
   - **Resultado esperado:** Appointment se actualiza con datos reales

2. **Test de Rollback:**
   - Desconectar internet
   - Crear appointment
   - **Resultado esperado:** Appointment aparece inmediatamente
   - Esperar error de red
   - **Resultado esperado:** Appointment desaparece (rollback)

3. **Test de Múltiples Updates:**
   - Crear 3 appointments rápidamente
   - **Resultado esperado:** Todos aparecen inmediatamente
   - Esperar respuestas del backend
   - **Resultado esperado:** Todos se actualizan correctamente

---

## 📊 Ventajas

### **Antes (Sin Optimistic Updates):**
```javascript
// ❌ Usuario espera sin feedback
const handleSubmit = async () => {
  setLoading(true); // Spinner...
  await createAppointment(data); // 500ms-2s de espera
  setLoading(false);
  // Appointment aparece
};
```

**Problemas:**
- ❌ Usuario espera sin feedback visual
- ❌ UX percibida lenta
- ❌ Sensación de "lag"

### **Después (Con Optimistic Updates):**
```javascript
// ✅ Usuario ve cambio inmediatamente
const handleSubmit = async () => {
  await addAppointment(data); // Aparece inmediatamente
  // Si falla, rollback automático
};
```

**Beneficios:**
- ✅ Cambio visible inmediatamente
- ✅ UX percibida rápida
- ✅ Sensación de "instantáneo"
- ✅ Rollback automático si falla

---

## 🚨 Reglas NO NEGOCIABLES

### ❌ NUNCA hacer optimistic updates sin rollback

```javascript
// ❌ MAL: Sin rollback
setAppointments(prev => [...prev, tempAppointment]);
await createAppointment(data); // Si falla, el temporal queda

// ✅ BIEN: Con rollback
setAppointments(prev => [...prev, tempAppointment]);
try {
  await createAppointment(data);
} catch (error) {
  setAppointments(prev => removeOptimisticItem(prev, tempId)); // Rollback
  throw error;
}
```

### ✅ SIEMPRE usar IDs temporales únicos

```javascript
// ❌ MAL: ID no único
const tempId = 'temp-1';

// ✅ BIEN: ID único
const tempId = generateTempId(); // temp-1703952000000-abc123
```

### ✅ SIEMPRE reemplazar temporales con reales

```javascript
// ❌ MAL: Dejar temporal
setAppointments(prev => [...prev, tempAppointment]);
await createAppointment(data); // No reemplaza

// ✅ BIEN: Reemplazar con real
setAppointments(prev => [...prev, tempAppointment]);
const real = await createAppointment(data);
setAppointments(prev => replaceOptimisticItem(prev, real, tempId));
```

---

## 📝 Changelog

### v1.0.0 (2024-12-30) - Initial Release
- ✅ `generateTempId()` - Generación de IDs temporales
- ✅ `createOptimisticObject()` - Creación de objetos temporales
- ✅ `replaceOptimisticItem()` - Reemplazo de temporales con reales
- ✅ `removeOptimisticItem()` - Rollback automático
- ✅ Integración en `ProfessionalContext.addAppointment()`
- ✅ Integración en `ClientContext.addAppointment()`
- ✅ Documentación exhaustiva

---

## ❓ FAQ

### ¿Qué pasa si el backend tarda mucho en responder?

**Respuesta:** El appointment optimista permanece visible hasta que el backend responda. Si tarda mucho, el usuario ve el appointment pero con estilo "optimistic" (opacidad reducida, borde punteado).

### ¿Qué pasa si hay un error de red?

**Respuesta:** El rollback se ejecuta automáticamente y el appointment temporal desaparece. El usuario ve un toast de error.

### ¿Puedo usar optimistic updates para otras operaciones?

**Sí**, el patrón es genérico. Puedes usarlo para:
- Crear/actualizar/eliminar cualquier entidad
- Cualquier operación que mejore con feedback inmediato

### ¿Funciona con operaciones que modifican múltiples items?

**Sí**, pero necesitas manejar cada item individualmente:

```javascript
const tempItems = items.map(item => createOptimisticObject(item));
setItems(tempItems);
try {
  const realItems = await updateItems(data);
  setItems(realItems.map((real, i) => 
    replaceOptimisticItem([tempItems[i]], real, tempItems[i]._tempId)[0]
  ));
} catch (error) {
  setItems(prev => tempItems.reduce((acc, temp) => 
    removeOptimisticItem(acc, temp._tempId), prev
  ));
}
```

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 1.0.0


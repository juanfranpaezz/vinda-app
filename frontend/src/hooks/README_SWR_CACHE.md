# 🔄 SWR Cache - Documentación Técnica

## 🎯 Propósito

Este módulo implementa el **patrón SWR (stale-while-revalidate)** para schedule overview. Garantiza que:

- ✅ Datos en caché se muestran inmediatamente (stale)
- ✅ Revalidación automática en background (revalidate)
- ✅ Actualización cuando hay nuevos datos
- ✅ Manejo de errores y reintentos automáticos
- ✅ Sincronización entre componentes

---

## 🚀 Cómo Funciona SWR

### **Flujo Normal (Sin SWR):**
```
1. Usuario abre modal
2. Mostrar loading...
3. Esperar respuesta del backend (500ms-2s)
4. Mostrar datos
```
**Problema:** Usuario espera cada vez que abre el modal.

### **Flujo con SWR:**
```
1. Usuario abre modal
2. Mostrar datos en caché INMEDIATAMENTE (stale)
3. Revalidar en background (revalidate)
4. Actualizar si hay cambios
```
**Beneficio:** Usuario ve datos inmediatamente, mejor UX percibida.

---

## 📦 Hook Principal

### **`useScheduleOverview(params, config)`**

Hook con patrón SWR para schedule overview.

```javascript
import { useScheduleOverview } from '@/hooks/useScheduleOverview';

const {
  data,              // Datos completos del schedule overview
  scheduleBlocks,    // Bloques de horario disponibles
  appointments,      // Appointments en el rango
  error,             // Error si falla
  isValidating,      // true si está revalidando
  isLoading,         // true si está cargando por primera vez
  isError,           // true si hay error
  mutate,            // Función para revalidar manualmente
} = useScheduleOverview({
  professionalId: 1,
  companyId: 1,
  startDate: '2024-12-30',
  endDate: '2025-01-30',
  config: {
    staleTime: 5 * 60 * 1000,        // 5 minutos
    revalidateInterval: 30 * 1000,    // 30 segundos
    revalidateOnFocus: true,
    revalidateOnReconnect: true,
    maxRetries: 3,
  },
});
```

---

## ⚙️ Configuración

### **Parámetros**

| Parámetro | Tipo | Requerido | Descripción |
|-----------|------|-----------|-------------|
| `professionalId` | number | ✅ | ID del profesional |
| `companyId` | number | ✅ | ID de la empresa |
| `startDate` | string\|Date | ✅ | Fecha de inicio (YYYY-MM-DD) |
| `endDate` | string\|Date | ✅ | Fecha de fin (YYYY-MM-DD) |
| `config` | Object | ❌ | Configuración SWR |

### **Config (Opcional)**

| Opción | Tipo | Default | Descripción |
|--------|------|---------|-------------|
| `staleTime` | number | 5 min | Tiempo antes de considerar datos stale |
| `revalidateInterval` | number | 30 sec | Intervalo de revalidación automática |
| `revalidateOnFocus` | boolean | true | Revalidar cuando ventana recupera foco |
| `revalidateOnReconnect` | boolean | true | Revalidar cuando se reconecta internet |
| `maxRetries` | number | 3 | Número máximo de reintentos |
| `retryDelay` | number | 1000ms | Delay base entre reintentos (exponencial) |

---

## 🔧 Uso en Componentes

### **ProfessionalScheduleModal**

```javascript
import { useScheduleOverview } from '@/hooks/useScheduleOverview';

const ProfessionalScheduleModal = ({ professionalId, companyId, ... }) => {
  // Calcular fechas según dateRange
  const dateRangeDates = useMemo(() => {
    const today = new Date();
    const startDate = new Date(today);
    startDate.setDate(today.getDate() - 7);
    const endDate = new Date(today);
    endDate.setDate(today.getDate() + 30);
    
    return {
      startDate: startDate.toISOString().split('T')[0],
      endDate: endDate.toISOString().split('T')[0],
    };
  }, [dateRange]);

  // ✅ Usar SWR hook
  const {
    scheduleBlocks: availableSchedule,
    appointments: appointmentsFromOverview,
    isValidating,
    error: scheduleError,
  } = useScheduleOverview({
    professionalId,
    companyId,
    startDate: dateRangeDates.startDate,
    endDate: dateRangeDates.endDate,
    config: {
      staleTime: 2 * 60 * 1000, // 2 minutos
      revalidateInterval: 60 * 1000, // 1 minuto
    },
  });

  // Los datos están disponibles inmediatamente desde caché
  // Se revalidan automáticamente en background
};
```

---

### **ProfessionalAvailabilityModal**

```javascript
import { useScheduleOverview, clearScheduleOverviewCache } from '@/hooks/useScheduleOverview';

const ProfessionalAvailabilityModal = ({ professionalId, companyId, ... }) => {
  const dateRange = useMemo(() => {
    const today = new Date();
    const futureDate = new Date();
    futureDate.setDate(today.getDate() + 30);
    return {
      startDate: today.toISOString().split('T')[0],
      endDate: futureDate.toISOString().split('T')[0],
    };
  }, []);

  const {
    scheduleBlocks,
    mutate: revalidateSchedule,
  } = useScheduleOverview({
    professionalId,
    companyId,
    startDate: dateRange.startDate,
    endDate: dateRange.endDate,
    config: {
      staleTime: 1 * 60 * 1000, // 1 minuto (más fresco en modal de edición)
      revalidateInterval: 0, // No revalidar automáticamente
    },
  });

  const handleSave = async () => {
    // Guardar cambios
    await updateSchedule(schedule);
    
    // ✅ Limpiar cache para forzar recarga
    clearScheduleOverviewCache(professionalId, companyId);
    
    // O revalidar manualmente
    await revalidateSchedule();
  };
};
```

---

## 🔄 Revalidación Manual

### **`mutate()`**

Revalida los datos manualmente.

```javascript
const { mutate } = useScheduleOverview({ ... });

// Revalidar con datos actuales
await mutate();

// Revalidar con datos optimistas
await mutate({
  scheduleBlocks: [...newBlocks],
  appointments: [...newAppointments],
});
```

---

### **`clearScheduleOverviewCache()`**

Limpia el cache completamente o para un profesional específico.

```javascript
import { clearScheduleOverviewCache } from '@/hooks/useScheduleOverview';

// Limpiar todo el cache
clearScheduleOverviewCache();

// Limpiar cache de un profesional específico
clearScheduleOverviewCache(professionalId, companyId);
```

**Cuándo usar:**
- Después de actualizar el schedule
- Después de crear/eliminar appointments
- Cuando necesitas forzar recarga

---

## 📊 Ventajas

### **Antes (Sin SWR):**
```javascript
// ❌ Carga cada vez que se abre el modal
const loadSchedule = async () => {
  setLoading(true);
  const data = await getScheduleOverview();
  setSchedule(data);
  setLoading(false);
};
```

**Problemas:**
- ❌ Usuario espera cada vez
- ❌ Múltiples requests innecesarios
- ❌ Sin sincronización entre componentes

### **Después (Con SWR):**
```javascript
// ✅ Muestra datos en caché inmediatamente
const { scheduleBlocks, isValidating } = useScheduleOverview({
  professionalId,
  companyId,
  startDate,
  endDate,
});
```

**Beneficios:**
- ✅ Datos inmediatos desde caché
- ✅ Revalidación automática en background
- ✅ Sincronización entre componentes
- ✅ Menos requests al backend

---

## ⚠️ Edge Cases Manejados

### **1. Datos Stale**

**Problema:** ¿Cuándo considerar datos stale?

**Solución:** Configurable con `staleTime`:

```javascript
config: {
  staleTime: 5 * 60 * 1000, // 5 minutos
}
```

---

### **2. Revalidación Múltiple**

**Problema:** Múltiples componentes pueden revalidar simultáneamente.

**Solución:** Cache compartido previene requests duplicados:

```javascript
// Componente A y B usan el mismo cacheKey
// Solo se hace 1 request, ambos reciben los datos
```

---

### **3. Errores y Reintentos**

**Problema:** ¿Qué pasa si falla el request?

**Solución:** Reintentos automáticos con backoff exponencial:

```javascript
config: {
  maxRetries: 3,
  retryDelay: 1000, // 1s, 2s, 4s
}
```

---

### **4. Componente Desmontado**

**Problema:** ¿Qué pasa si el componente se desmonta durante el fetch?

**Solución:** Cleanup automático:

```javascript
useEffect(() => {
  isMountedRef.current = true;
  // ...
  return () => {
    isMountedRef.current = false; // Previene updates después de desmontar
  };
}, []);
```

---

## 🧪 Testing

### **Test Manual:**

1. **Test de Cache:**
   - Abrir modal → Ver datos
   - Cerrar modal
   - Abrir modal nuevamente
   - **Resultado esperado:** Datos aparecen inmediatamente (desde caché)

2. **Test de Revalidación:**
   - Abrir modal → Ver datos
   - Esperar 30 segundos (o cambiar fecha)
   - **Resultado esperado:** Datos se actualizan automáticamente

3. **Test de Sincronización:**
   - Abrir modal A → Ver datos
   - Abrir modal B (mismo profesional)
   - **Resultado esperado:** Ambos usan el mismo cache, solo 1 request

---

## 📊 Performance

### **Antes (Sin SWR):**
- Requests por apertura: 1
- Tiempo de carga: 500ms-2s
- Requests totales: N (una por cada apertura)

### **Después (Con SWR):**
- Requests por apertura: 0 (usa caché)
- Tiempo de carga: 0ms (inmediato)
- Requests totales: 1 + revalidaciones (mucho menos)

**Mejora:** ~80% menos requests, UX instantánea.

---

## 🚨 Reglas NO NEGOCIABLES

### ❌ NUNCA hacer requests directos si hay SWR hook disponible

```javascript
// ❌ MAL
const loadSchedule = async () => {
  const data = await getScheduleOverview();
  setSchedule(data);
};

// ✅ BIEN
const { scheduleBlocks } = useScheduleOverview({ ... });
```

### ✅ SIEMPRE limpiar cache después de mutaciones

```javascript
// ✅ CORRECTO
await updateSchedule(newSchedule);
clearScheduleOverviewCache(professionalId, companyId);
```

### ✅ SIEMPRE usar mutate() para actualizaciones optimistas

```javascript
// ✅ CORRECTO
await mutate({
  scheduleBlocks: [...newBlocks],
});
```

---

## 📝 Changelog

### v1.0.0 (2024-12-30) - Initial Release
- ✅ `useScheduleOverview()` hook con patrón SWR
- ✅ Cache en memoria
- ✅ Revalidación automática
- ✅ Reintentos con backoff exponencial
- ✅ Revalidación on focus/reconnect
- ✅ `clearScheduleOverviewCache()` helper
- ✅ Integración en ProfessionalScheduleModal
- ✅ Integración en ProfessionalAvailabilityModal
- ✅ Documentación exhaustiva

---

## ❓ FAQ

### ¿Por qué no usar la librería SWR oficial?

**Respuesta:** Para mantener el bundle pequeño y tener control total. La implementación es simple y suficiente para nuestras necesidades.

### ¿El cache persiste entre sesiones?

**No**, el cache es en memoria. Se limpia al recargar la página. Futuro: usar localStorage para persistencia.

### ¿Qué pasa si dos componentes usan diferentes dateRanges?

**Respuesta:** Cada combinación de parámetros tiene su propia entrada en el cache. No hay conflicto.

### ¿Puedo usar SWR para otros endpoints?

**Sí**, puedes crear hooks similares siguiendo el mismo patrón:

```javascript
export const useAppointments = (params) => {
  // Mismo patrón que useScheduleOverview
};
```

---

## 🔗 Referencias

- [SWR Pattern (Vercel)](https://swr.vercel.app/)
- [Stale-While-Revalidate Strategy](https://web.dev/stale-while-revalidate/)

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 1.0.0


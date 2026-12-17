# 🎨 FullCalendar CSS Vars - Documentación Técnica

## 🎯 Propósito

Este módulo inyecta **CSS vars dinámicas** en FullCalendar desde `scheduleConfig`. Garantiza que:

- ✅ Consistencia visual entre timeline y FullCalendar
- ✅ Valores responsive desde `scheduleConfig`
- ✅ Actualización automática cuando cambia el viewport
- ✅ Centralización de estilos en `scheduleConfig`

---

## 🚀 Cómo Funciona

### **Antes (Sin CSS Vars):**
```css
/* ❌ Estilos hardcodeados en Calendar.jsx */
.fc-event {
  background-color: #000000 !important;
  height: 2.5rem !important;
}
```

**Problema:** Valores hardcodeados, no responsive, no consistente con timeline.

---

### **Después (Con CSS Vars):**
```css
/* ✅ CSS vars dinámicas desde scheduleConfig */
:root {
  --fc-rem-per-minute-current: 0.05; /* Responsive */
  --fc-event-bg-confirmed: #000000;
  --fc-slot-min-height: 0.5rem;
}

.fc-event {
  background-color: var(--fc-event-bg-confirmed) !important;
  min-height: var(--fc-slot-min-height) !important;
}
```

**Beneficio:** Valores dinámicos, responsive, consistente con timeline.

---

## 📦 Funciones Principales

### `generateFullCalendarCSSVars(remPerMinute)`

Genera CSS con variables CSS dinámicas.

```javascript
import { generateFullCalendarCSSVars } from '@/utils/fullCalendarCSS';

const css = generateFullCalendarCSSVars(0.05); // Tablet
// Retorna: ":root { --fc-rem-per-minute-current: 0.05; ... }"
```

---

### `injectFullCalendarCSSVars(remPerMinute)`

Inyecta CSS vars en el documento.

```javascript
import { injectFullCalendarCSSVars } from '@/utils/fullCalendarCSS';

const cleanup = injectFullCalendarCSSVars(0.05);
// CSS vars inyectadas en :root

// Cleanup
cleanup();
```

---

### `useFullCalendarCSSVars(remPerMinute)`

Hook React para inyectar CSS vars que se actualizan automáticamente.

```javascript
import { useFullCalendarCSSVars } from '@/utils/fullCalendarCSS';
import { useRemPerMinute } from '@/config/scheduleConfig';

const Calendar = () => {
  const remPerMinute = useRemPerMinute();
  useFullCalendarCSSVars(remPerMinute); // ✅ Se actualiza cuando cambia viewport
  
  return <FullCalendar ... />;
};
```

---

## 🎨 CSS Vars Disponibles

### **Schedule Config Vars**

```css
--fc-slot-height-base: 0.05rem; /* remPerMinute actual */
--fc-slot-min-height: 0.5rem;   /* MIN_SLOT_HEIGHT_REM */
--fc-slot-max-height: 8rem;     /* MAX_SLOT_HEIGHT_REM */
--fc-rem-per-minute-current: 0.05; /* Valor responsive actual */
```

---

### **Color Vars**

```css
/* Eventos */
--fc-event-bg-confirmed: #000000;
--fc-event-bg-pending: #737373;
--fc-event-bg-cancelled: #d4d4d4;
--fc-event-bg-completed: #000000;
--fc-event-bg-available: #e5e5e5;

/* Borders */
--fc-event-border-confirmed: #000000;
--fc-event-border-pending: #737373;
--fc-event-border-cancelled: #d4d4d4;
--fc-event-border-available: #d4d4d4;

/* Text */
--fc-event-text-confirmed: #ffffff;
--fc-event-text-pending: #ffffff;
--fc-event-text-cancelled: #737373;
--fc-event-text-available: #737373;
```

---

### **UI Vars**

```css
/* Grid */
--fc-grid-border: #e5e5e5;
--fc-grid-border-light: #f5f5f5;
--fc-day-today-bg: #fafafa;

/* Buttons */
--fc-button-bg: transparent;
--fc-button-border: #000000;
--fc-button-text: #000000;
--fc-button-hover-bg: #000000;
--fc-button-hover-text: #ffffff;

/* Header */
--fc-header-border: #e5e5e5;
--fc-title-color: #000000;
```

---

## 🔧 Uso en Componentes

### **Calendar.jsx**

```javascript
import { useRemPerMinute } from '@/config/scheduleConfig';
import { injectFullCalendarCSSVars } from '@/utils/fullCalendarCSS';

const Calendar = () => {
  const remPerMinute = useRemPerMinute(); // ✅ Valor responsive
  
  // ✅ Inyectar CSS vars dinámicas
  useEffect(() => {
    const cleanup = injectFullCalendarCSSVars(remPerMinute);
    return cleanup;
  }, [remPerMinute]);
  
  return <FullCalendar ... />;
};
```

---

## 📊 Ventajas

### **Antes (Sin CSS Vars):**
```css
/* ❌ Hardcodeado */
.fc-event {
  background-color: #000000 !important;
  height: 2.5rem !important;
}
```

**Problemas:**
- ❌ Valores hardcodeados
- ❌ No responsive
- ❌ No consistente con timeline
- ❌ Difícil de mantener

---

### **Después (Con CSS Vars):**
```css
/* ✅ Dinámico desde config */
.fc-event {
  background-color: var(--fc-event-bg-confirmed) !important;
  min-height: var(--fc-slot-min-height) !important;
}
```

**Beneficios:**
- ✅ Valores desde `scheduleConfig`
- ✅ Responsive automático
- ✅ Consistente con timeline
- ✅ Fácil de mantener

---

## ⚠️ Edge Cases Manejados

### **1. Actualización Responsive**

**Problema:** ¿Cómo se actualizan las CSS vars cuando cambia el viewport?

**Solución:** `useRemPerMinute()` detecta cambios y `injectFullCalendarCSSVars()` se vuelve a ejecutar:

```javascript
const remPerMinute = useRemPerMinute(); // Cambia cuando viewport cambia

useEffect(() => {
  const cleanup = injectFullCalendarCSSVars(remPerMinute);
  return cleanup; // Limpia y reinyecta con nuevo valor
}, [remPerMinute]);
```

---

### **2. Múltiples Instancias de Calendar**

**Problema:** ¿Qué pasa si hay múltiples componentes Calendar?

**Solución:** CSS vars son globales (`:root`), todas las instancias comparten los mismos valores:

```javascript
// Componente A
useFullCalendarCSSVars(remPerMinute);

// Componente B (mismo valor)
useFullCalendarCSSVars(remPerMinute);

// ✅ Ambos usan las mismas CSS vars
```

---

### **3. Fallback Values**

**Problema:** ¿Qué pasa si una CSS var no está definida?

**Solución:** Todos los `var()` tienen fallbacks:

```css
background-color: var(--fc-event-bg-confirmed, #000000);
/* Si --fc-event-bg-confirmed no existe, usa #000000 */
```

---

## 🧪 Testing

### **Test Manual:**

1. **Test de CSS Vars:**
   - Abrir DevTools → Elements → :root
   - **Resultado esperado:** Ver CSS vars inyectadas (`--fc-rem-per-minute-current`, etc.)

2. **Test de Responsive:**
   - Abrir Calendar
   - Cambiar tamaño de ventana (mobile → desktop)
   - **Resultado esperado:** CSS vars se actualizan automáticamente

3. **Test de Consistencia:**
   - Comparar colores en timeline vs FullCalendar
   - **Resultado esperado:** Mismos colores (consistencia visual)

---

## 📊 Performance

### **Overhead:**

- Inyección de CSS: ~1ms (una vez)
- Actualización responsive: ~1ms (solo cuando cambia viewport)
- **Total:** Negligible

---

## 🚨 Reglas NO NEGOCIABLES

### ❌ NUNCA hardcodear valores que vienen de scheduleConfig

```css
/* ❌ MAL */
.fc-event {
  height: 2.5rem !important; /* Hardcodeado */
}

/* ✅ BIEN */
.fc-event {
  min-height: var(--fc-slot-min-height) !important; /* Desde config */
}
```

### ✅ SIEMPRE usar CSS vars para valores de scheduleConfig

```css
/* ✅ CORRECTO */
.fc-event {
  background-color: var(--fc-event-bg-confirmed);
  min-height: var(--fc-slot-min-height);
}
```

### ✅ SIEMPRE incluir fallbacks en var()

```css
/* ✅ CORRECTO */
background-color: var(--fc-event-bg-confirmed, #000000);
```

---

## 📝 Changelog

### v1.0.0 (2024-12-30) - Initial Release
- ✅ `generateFullCalendarCSSVars()` - Generación de CSS vars
- ✅ `injectFullCalendarCSSVars()` - Inyección en documento
- ✅ `useFullCalendarCSSVars()` - Hook React
- ✅ Integración en Calendar.jsx
- ✅ Valores responsive desde scheduleConfig
- ✅ Documentación exhaustiva

---

## ❓ FAQ

### ¿Por qué no usar CSS-in-JS?

**Respuesta:** CSS vars son más performantes y permiten que FullCalendar (que usa CSS) acceda a los valores. CSS-in-JS requeriría pasar props a FullCalendar.

### ¿Las CSS vars se actualizan en tiempo real?

**Sí**, cuando `remPerMinute` cambia (por resize), las CSS vars se reinyectan automáticamente.

### ¿Puedo usar estas CSS vars en otros componentes?

**Sí**, las CSS vars están en `:root`, disponibles globalmente:

```css
.my-component {
  color: var(--fc-title-color);
}
```

### ¿Qué pasa si cambio valores en scheduleConfig?

**Respuesta:** Las CSS vars se actualizan automáticamente cuando `remPerMinute` cambia. Si cambias valores en `SCHEDULE_DISPLAY_CONFIG`, necesitarás reiniciar la app o forzar reinyección.

---

**Autor:** Equipo VINDA  
**Última actualización:** 2024-12-30  
**Versión:** 1.0.0

